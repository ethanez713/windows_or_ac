package com.acwindows

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.math.abs
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var textScale by mutableFloatStateOf(1f)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AcWindowsTheme(textScale) { AppRoot() } }
    }

    override fun onStart() {
        super.onStart()
        textScale = AppConfig.load(this).appTextScalePct / 100f
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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

    // Current location without permission would silently forecast the last saved fix, so
    // ask — once per launch, and only when Current is what's on screen.
    var askedPermission by rememberSaveable { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { if (LocationProvider.hasPermission(context)) vm.refresh(force = true) }
    LaunchedEffect(selected.isCurrent) {
        if (selected.isCurrent && !askedPermission && !LocationProvider.hasPermission(context)) {
            askedPermission = true
            askPermission.launch(LocationProvider.permissions)
        }
    }

    val ptr = rememberPullToRefreshState()
    if (ptr.isRefreshing) LaunchedEffect(Unit) { vm.refresh() }
    LaunchedEffect(ui.refreshing) { if (!ui.refreshing && ptr.isRefreshing) ptr.endRefresh() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("AC / Windows", fontFamily = Heading, fontSize = 20.sp) },
                actions = { SettingsButton() },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (locations.size >= 2) LocationCarousel(locations, selectedId, locationMode, vm::select)
        },
    ) { padding ->
        Box(
            Modifier.padding(padding).fillMaxSize().nestedScroll(ptr.nestedScrollConnection)
                .locationSwipe(enabled = locations.size >= 2, onSwipe = vm::selectAdjacent),
        ) {
            val s = ui.state
            when {
                // Genuine failure with nothing to show → error + retry.
                s == null && !ui.loading -> CenterBox {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(ui.error ?: "No data", color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = vm::refresh) { Text("Retry") }
                    }
                }
                // Still loading the first data → skeleton chips, not a spinner or empty message.
                s == null -> SkeletonForecast()
                else -> ForecastScreen(s, selected, locationMode, ui.updatedAtMs, ui.refreshing, ui.error)
            }
            PullToRefreshContainer(ptr, Modifier.align(Alignment.TopCenter))
        }
    }
}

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

@Composable
private fun SettingsButton() {
    val context = LocalContext.current
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable {
            context.startActivity(Intent(context, ConfigActivity::class.java))
        },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings")
    }
}

@Composable
internal fun CenterBox(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
