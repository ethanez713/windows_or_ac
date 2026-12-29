package com.acwindows

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the home screen has to say above the days, besides the forecast itself. */
internal sealed interface HomeNotice {
    class LocationBlocked(val mode: LocationProvider.LocationMode, val showing: String) : HomeNotice
    class SourceDown(val count: String, val source: String, val problem: String, val others: Int, val needsKey: Boolean) : HomeNotice
    class SourcesDisagree(val source: String, val offBy: String, val detail: String) : HomeNotice
}

internal fun homeNotices(
    state: AppState?, place: SavedLocation, mode: LocationProvider.LocationMode, unit: TempUnit,
): List<HomeNotice> = buildList {
    if (place.isCurrent && mode != LocationProvider.LocationMode.LIVE) add(HomeNotice.LocationBlocked(mode, place.placeLabel))
    val c = state?.consensus ?: return@buildList
    val working = c.sourcesOk.size
    state.sources.filter { !it.ok }.forEach { r ->
        val (trouble, words) = troubleOf(r)
        if (trouble != Trouble.NOT_COVERED && working > 0) {
            add(HomeNotice.SourceDown("$working of ${c.sourcesAttempted}", sourceInfo(r.source).name, words, working, trouble == Trouble.KEY))
        }
    }
    if (c.confidence == Confidence.CONFLICT) outlier(state.sources, c.tempF)?.let { (r, off) ->
        val name = sourceInfo(r.source).short
        val degrees = "${unit.deltaFromF(abs(off)).roundToInt()}° ${if (off > 0) "above" else "below"}"
        add(HomeNotice.SourcesDisagree(name, degrees, "${unit.tenth(c.tempF!!)} median, ${unit.tenth(r.tempF!!)} $name"))
    }
}

@Composable
internal fun NoticeRow(notice: HomeNotice, onSources: () -> Unit, onKeys: () -> Unit, onLocation: () -> Unit) {
    val p = Skin.palette
    when (notice) {
        is HomeNotice.LocationBlocked -> Notice(
            R.drawable.ic_location_off, Color(p.aqi), notice.mode.label, "showing ${notice.showing}",
            if (notice.mode == LocationProvider.LocationMode.OFF) "Turn on" else "Allow", onLocation,
        )
        is HomeNotice.SourceDown -> Notice(
            R.drawable.ic_warning, Color(p.aqi), "${notice.count}, ${notice.source}: ${notice.problem}",
            if (notice.others == 1) "one other still used" else "other ${notice.others} still used",
            if (notice.needsKey) "Key" else "Sources", if (notice.needsKey) onKeys else onSources,
        )
        is HomeNotice.SourcesDisagree -> Notice(
            R.drawable.ic_disagree, Color(p.hot), "${notice.source} reads ${notice.offBy} the median", notice.detail, "Sources", onSources,
        )
    }
}

/**
 * The way to a working location, whichever is missing: the permission, or the phone's switch.
 * Android stops showing its prompt after two refusals and answers at once instead, and then
 * the app's own settings page is the only way left.
 */
@Composable
internal fun rememberLocationFixer(onAllowed: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val allowed by rememberUpdatedState(onAllowed)
    var askedAt by remember { mutableLongStateOf(0L) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        when {
            LocationProvider.hasPermission(context) -> allowed()
            SystemClock.elapsedRealtime() - askedAt < NO_PROMPT_MS -> context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        }
    }
    return {
        if (LocationProvider.hasPermission(context)) {
            runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
        } else {
            askedAt = SystemClock.elapsedRealtime()
            ask.launch(LocationProvider.permissions)
        }
    }
}

/** Quicker than any person could read and refuse the prompt. */
private const val NO_PROMPT_MS = 400L
