package com.acwindows

import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setThemedContent { AppRoot() }
    }
}

@Composable
fun AppRoot(vm: AppViewModel = viewModel()) {
    val ui by vm.ui.collectAsState()
    val locations by vm.locations.collectAsState()
    val selectedId by vm.selectedId.collectAsState()
    val context = LocalContext.current
    val selected = locations.firstOrNull { it.id == selectedId } ?: locations.first()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }

    // Re-read per fetch and resume: the permission or the system location switch can change
    // while the app sits open.
    val locationMode = remember(ui.updatedAtMs, locations) { LocationProvider.mode(context) }
    val fixLocation = rememberLocationFixer { vm.refresh(force = true) }

    // Current location without permission would silently forecast the last saved fix, so
    // ask — once per launch, and only when Current is what's on screen.
    var askedPermission by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(selected.isCurrent) {
        if (selected.isCurrent && !askedPermission && !LocationProvider.hasPermission(context)) {
            askedPermission = true
            fixLocation()
        }
    }
    HomeScreen(ui, locations, selected, locationMode, vm::select, vm::selectAdjacent, vm::refresh, fixLocation)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    ui: AppUiState,
    locations: List<SavedLocation>,
    selected: SavedLocation,
    locationMode: LocationProvider.LocationMode,
    onSelect: (String) -> Unit,
    onStep: (Int) -> Unit,
    onRefresh: () -> Unit,
    onFixLocation: () -> Unit,
) {
    val context = LocalContext.current
    // Keyed on the locations too: a fetch for the Current location can move its coordinates
    // and place label, and coming back from Settings reloads the list.
    val cfg = remember(selected, ui.updatedAtMs, locations) { AppConfig.load(context, selected) }
    val unit = remember(ui.updatedAtMs, locations) { TempUnit.load(context) }
    val online = remember(ui.error) { isOnline(context) }
    var showSources by rememberSaveable { mutableStateOf(false) }
    val openSettings = { context.startActivity(Intent(context, ConfigActivity::class.java)) }
    val openKeys = { context.startActivity(Intent(context, ConfigActivity::class.java).putExtra(ConfigActivity.AT_SOURCES, true)) }

    val pull = rememberPullToRefreshState()
    if (pull.isRefreshing) LaunchedEffect(Unit) { onRefresh() }
    LaunchedEffect(ui.refreshing) { if (!ui.refreshing && pull.isRefreshing) pull.endRefresh() }

    Column(Modifier.fillMaxSize().background(Color(Skin.palette.bg)).statusBarsPadding()) {
        HomeHeader(
            ui, selected, locationMode, cfg.clock, online,
            onPlace = { context.startActivity(Intent(context, LocationsActivity::class.java)) },
            onSources = { showSources = true }, onRefresh = onRefresh, onSettings = openSettings,
        )
        Box(
            Modifier.weight(1f).clipToBounds().nestedScroll(pull.nestedScrollConnection)
                .then(if (locations.size < 2) Modifier.navigationBarsPadding() else Modifier)
                .locationSwipe(enabled = locations.size >= 2, onSwipe = onStep),
        ) {
            val state = ui.state
            val notices = @Composable {
                homeNotices(state, selected, locationMode, unit).forEach {
                    NoticeRow(it, onSources = { showSources = true }, onKeys = openKeys, onLocation = onFixLocation)
                }
            }
            when {
                state != null && state.forecast.points.isNotEmpty() -> ForecastWeeks(state, cfg, unit, ui.updatedAtMs, notices)
                ui.loading || ui.refreshing -> SkeletonWeeks(cfg.clock)
                else -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Notice(
                        R.drawable.ic_no_forecast, Color(Skin.palette.red), "No forecast for ${selected.placeLabel}",
                        if (!online) "the phone is offline" else ui.error?.replaceFirstChar(Char::lowercase) ?: "no hourly forecast came back",
                        "Try again", onRefresh,
                    )
                    notices()
                }
            }
            PullToRefreshContainer(
                pull, Modifier.align(Alignment.TopCenter), containerColor = Color(Skin.palette.alt), contentColor = Color(Skin.palette.accent),
            )
        }
        if (locations.size >= 2) PlaceTabs(locations, selected.id, locationMode, onSelect)
    }
    val state = ui.state
    if (showSources && state != null) {
        SourcesSheet(state, cfg, unit, ui.updatedAtMs, onKeys = { showSources = false; openKeys() }, onRefresh = onRefresh) { showSources = false }
    }
}

private fun isOnline(context: android.content.Context): Boolean = runCatching {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}.getOrDefault(true)

/**
 * Swipe the forecast sideways to step through locations: left for the next, right for the
 * previous. A chart's scrub consumes its horizontal drag before this sees it, so scrubbing
 * never switches location; anywhere else a horizontal drag past [SWIPE_DISTANCE] does.
 *
 * The content tracks the finger nearly 1:1 and fades as it goes. A committed swipe throws it
 * the rest of the way off-screen, switches, and brings the next location in from the opposite
 * side; a short one springs back.
 */
@Composable
private fun Modifier.locationSwipe(enabled: Boolean, onSwipe: (Int) -> Unit): Modifier {
    if (!enabled) return this
    val scope = rememberCoroutineScope()
    val shift = remember { Animatable(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    val threshold = with(LocalDensity.current) { SWIPE_DISTANCE.toPx() }
    val currentOnSwipe by rememberUpdatedState(onSwipe)
    // pointerInput sits outside the layer so the drag is measured in untranslated space.
    return pointerInput(Unit) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f; width = size.width.toFloat().coerceAtLeast(1f) },
            onDragEnd = {
                val step = when {
                    total <= -threshold -> 1
                    total >= threshold -> -1
                    else -> 0
                }
                scope.launch {
                    if (step == 0) {
                        shift.animateTo(0f, tween(SWIPE_MS))
                        return@launch
                    }
                    shift.animateTo(-step * width, tween(SWIPE_MS))
                    currentOnSwipe(step)
                    shift.snapTo(step * width * SWIPE_ENTER_FROM)
                    shift.animateTo(0f, tween(SWIPE_MS * 3 / 2))
                }
            },
            onDragCancel = { scope.launch { shift.animateTo(0f, tween(SWIPE_MS)) } },
        ) { change, dx ->
            change.consume()
            total += dx
            scope.launch { shift.snapTo(total * SWIPE_TRAIL) }
        }
    }.graphicsLayer {
        translationX = shift.value
        // Gone by the time it has travelled [SWIPE_FADE_BY] of the width.
        alpha = (1f - abs(shift.value) / (width * SWIPE_FADE_BY)).coerceIn(0f, 1f)
    }
}

private val SWIPE_DISTANCE = 72.dp
private const val SWIPE_TRAIL = 0.9f
private const val SWIPE_FADE_BY = 0.6f
private const val SWIPE_ENTER_FROM = 0.35f
private const val SWIPE_MS = 160
