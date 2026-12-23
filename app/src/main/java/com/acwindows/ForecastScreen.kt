package com.acwindows

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Placeholder chips shown until the first forecast lands, laid out on [DayCard]'s own gutters
 * and row heights so the real cards fill them instead of moving the list. The first card is
 * drawn expanded, because today's opens by default.
 *
 * The scaffold is in dp, so it does not follow the app text-size setting.
 */
@Composable
internal fun SkeletonForecast() {
    val chip = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Column(
        Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Sources banner — same surface, padding and single 13sp line as SourceStatusHeader.
        Surface(Modifier.fillMaxWidth(), color = Skin.chrome.card, shape = RoundedCornerShape(10.dp)) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonTextChip(chip, width = 170.dp, fontSize = 13.sp, chipHeight = 14.dp)
            }
        }
        repeat(5) { i ->
            val dateW = 64.dp
            val summaryW = 104.dp
            val barPad = 6.dp
            ElevatedCard(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.elevatedCardColors(containerColor = Skin.chrome.card),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    // The open-window flag strip: most days carry at least one flag.
                    Row(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.width(dateW))
                        Box(Modifier.weight(1f).padding(horizontal = barPad).height(17.dp)) {
                            SkeletonChip(chip, Modifier.align(Alignment.TopStart).width(58.dp).height(15.dp))
                            SkeletonChip(chip, Modifier.align(Alignment.TopEnd).width(58.dp).height(15.dp))
                        }
                        Spacer(Modifier.width(summaryW))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(dateW)) {
                            SkeletonTextChip(chip, width = 64.dp, fontSize = 15.sp, chipHeight = 16.dp)
                        }
                        SkeletonChip(
                            chip,
                            Modifier.weight(1f).padding(horizontal = barPad).height(34.dp),   // sparkline
                        )
                        Column(Modifier.width(summaryW), horizontalAlignment = Alignment.End) {
                            SkeletonTextChip(chip, width = 64.dp, fontSize = 18.sp, chipHeight = 16.dp)
                            Spacer(Modifier.height(3.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                SkeletonChip(chip, Modifier.size(20.dp))
                                SkeletonChip(chip, Modifier.size(20.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    // The notes row: the Today chip's 22dp is the tallest thing in it.
                    Box(Modifier.fillMaxWidth().height(22.dp), contentAlignment = Alignment.CenterEnd) {
                        SkeletonChip(chip, Modifier.width(150.dp).height(14.dp))
                    }

                    if (i == 0) {
                        Spacer(Modifier.height(21.dp))
                        SkeletonTextChip(chip, width = 240.dp, fontSize = 11.sp, chipHeight = 12.dp)   // readings
                        Spacer(Modifier.height(8.dp))
                        SkeletonChip(chip, Modifier.fillMaxWidth().height(104.dp))   // temperature and dew point
                        Spacer(Modifier.height(4.dp))
                        SkeletonChip(chip, Modifier.fillMaxWidth().height(27.dp))    // AQI, UV and cloud strips
                        Spacer(Modifier.height(4.dp))
                        SkeletonChip(chip, Modifier.fillMaxWidth().height(64.dp))    // rain
                        Spacer(Modifier.height(14.dp))                               // time axis
                    }
                }
            }
        }
    }
}

/**
 * A chip standing in for a line of text. The invisible glyph behind it reserves the line box
 * the real Text occupies, which comes from the theme's line height and not from [fontSize].
 */
@Composable
private fun SkeletonTextChip(color: Color, width: Dp, fontSize: TextUnit, chipHeight: Dp) {
    Box(contentAlignment = Alignment.Center) {
        Text("0", fontSize = fontSize, color = Color.Transparent)
        SkeletonChip(color, Modifier.width(width).height(chipHeight))
    }
}

@Composable
private fun SkeletonChip(color: Color, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(color))
}

internal data class DayForecast(val date: String, val points: List<ForecastPoint>, val stepMinutes: Int = 60)

private val DayViewModeSaver = Saver<DayViewMode, String>(
    save = { it.name },
    restore = { DayViewMode.valueOf(it) },
)

/**
 * Today from the current moment on: the 15-minute rows when there are any, otherwise the
 * hours of [todayHourly] still ahead, otherwise all of it, so the card always has something
 * to draw.
 */
private fun nowSeriesFor(state: AppState, todayHourly: DayForecast): DayForecast {
    val date = todayHourly.date
    val now = java.time.LocalDateTime.now()
    val nowQuarterIso = now.withMinute((now.minute / 15) * 15).withSecond(0).withNano(0)
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
    state.nearTerm?.let { nt ->
        val pts = nt.points.filter { it.time.take(10) == date && it.time.take(16) >= nowQuarterIso }
        if (pts.isNotEmpty()) return DayForecast(date, pts, nt.stepMinutes)
    }
    val nowHourIso = now.withMinute(0).withSecond(0).withNano(0)
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
    val hourlyPts = todayHourly.points.filter { it.time.take(16) >= nowHourIso }
    return if (hourlyPts.isNotEmpty()) DayForecast(date, hourlyPts, 60) else todayHourly
}

@Composable
internal fun ForecastScreen(
    state: AppState,
    location: SavedLocation,
    locationMode: LocationProvider.LocationMode,
    updatedAtMs: Long,
    refreshing: Boolean,
    refreshError: String?,
) {
    val context = LocalContext.current
    // Keyed on the refresh time too: for the Current location a fetch can move the
    // coordinates and the place label, and the header has to follow.
    val cfg = remember(location, updatedAtMs) { AppConfig.load(context, location) }
    val unit = remember(updatedAtMs) { TempUnit.load(context) }
    val comfort = cfg.comfort
    val threshold = comfort.openScoreMin
    val days = remember(state) {
        state.forecast.points.groupBy { it.time.take(10) }
            .map { (d, pts) -> DayForecast(d, pts, state.forecast.stepMinutes) }
            .sortedBy { it.date }
    }
    // Open spans computed across the WHOLE forecast (not per-day), so a window that
    // crosses midnight is one continuous span — its boundary flags land on the real
    // start/end day, never split at midnight.
    val spans = remember(state, threshold) { openSpansTimes(state.forecast.points, threshold) }
    // Computed synchronously so the first frame with data already draws today open. A pick can
    // be null (the user collapsed the open card), so a separate flag records that they chose.
    val todayDate = remember(updatedAtMs) { LocalDate.now().toString() }
    val defaultExpanded = remember(days) {
        if (days.isEmpty()) null else (days.firstOrNull { it.date == todayDate } ?: days.first()).date
    }
    var userPick by rememberSaveable { mutableStateOf<String?>(null) }
    var userPicked by rememberSaveable { mutableStateOf(false) }
    val expanded = if (userPicked) userPick else defaultExpanded
    var showSources by rememberSaveable { mutableStateOf(false) }

    var viewMode by rememberSaveable(stateSaver = DayViewModeSaver) { mutableStateOf(cfg.dayViewMode) }
    val onToggleView: () -> Unit = {
        viewMode = if (viewMode == DayViewMode.NOW) DayViewMode.TODAY else DayViewMode.NOW
        AppConfig.saveDayViewMode(context, viewMode)
    }
    val todayHourly = remember(days, todayDate) { days.firstOrNull { it.date == todayDate } }
    val nowDay = remember(state, viewMode, todayHourly) {
        if (viewMode == DayViewMode.NOW && todayHourly != null) nowSeriesFor(state, todayHourly) else null
    }
    val displayDays = remember(days, nowDay) {
        if (nowDay == null) days else days.map { if (it.date == nowDay.date) nowDay else it }
    }
    // Over that series, not the hourly one: a flag has to name a row that exists in it.
    val nowSpans = remember(nowDay, threshold) { nowDay?.let { openSpansTimes(it.points, threshold) } ?: emptyList() }

    if (days.isEmpty()) {
        // A fetch in flight may have current conditions but no hourly forecast yet — show
        // skeletons rather than flashing "No forecast available" before the data lands.
        if (refreshing) SkeletonForecast() else CenterBox { Text("No forecast available") }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        item {
            SourceStatusHeader(
                state, updatedAtMs, location.placeLabel,
                pin = locationMode.takeIf { location.isCurrent },
                onLocationClick = { context.startActivity(Intent(context, LocationsActivity::class.java)) },
                onClick = { showSources = true },
            )
        }
        refreshError?.let { message ->
            item { Text(message, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
        }
        items(displayDays, key = { it.date }) { day ->
            val isToday = day.date == todayDate
            DayCard(
                day = day,
                comfort = comfort,
                threshold = threshold,
                globalSpans = if (isToday && viewMode == DayViewMode.NOW) nowSpans else spans,
                expanded = expanded == day.date,
                unit = unit,
                isToday = isToday,
                viewMode = viewMode,
                onToggleView = onToggleView,
                onToggle = { userPicked = true; userPick = if (expanded == day.date) null else day.date },
            )
        }
    }
    if (showSources) SourceDetailDialog(state.sources, state.consensus, unit) { showSources = false }
}

/** Contiguous open-worthy runs across the whole forecast: (startIso, lastOpenIso). */
private fun openSpansTimes(points: List<ForecastPoint>, thr: Double): List<Pair<String, String>> {
    val spans = mutableListOf<Pair<String, String>>()
    var i = 0
    while (i < points.size) {
        if (points[i].score >= thr) {
            var j = i
            while (j < points.size && points[j].score >= thr) j++
            spans.add(points[i].time to points[j - 1].time)
            i = j
        } else {
            i++
        }
    }
    return spans
}
