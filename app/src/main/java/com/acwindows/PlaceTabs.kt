package com.acwindows

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * The places, along the bottom. They share the width when they fit. When they overflow the
 * row rotates: the list repeats endlessly in both directions, a fling settles with the nearest
 * tab centred, and that tab becomes the selection. Selection is committed on settle rather
 * than per scrolled pixel, so a fling across several places starts one fetch, not one each.
 */
@Composable
internal fun PlaceTabs(
    locations: List<SavedLocation>,
    selectedId: String,
    locationMode: LocationProvider.LocationMode,
    onSelect: (String) -> Unit,
) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().background(Color(Skin.palette.panel)).topRule().navigationBarsPadding().padding(vertical = 3.dp),
    ) {
        val widest = tabWidths(locations)
        val each = (maxWidth - EDGE * 2 - TAB_GAP * (locations.size - 1)) / locations.size
        if (widest.all { it <= each }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = EDGE), horizontalArrangement = Arrangement.spacedBy(TAB_GAP)) {
                locations.forEach { loc ->
                    PlaceTab(loc, loc.id == selectedId, locationMode, Modifier.weight(1f)) { onSelect(loc.id) }
                }
            }
        } else {
            RotatingTabs(locations, selectedId, locationMode, onSelect)
        }
    }
}

@Composable
private fun RotatingTabs(
    locations: List<SavedLocation>,
    selectedId: String,
    locationMode: LocationProvider.LocationMode,
    onSelect: (String) -> Unit,
) {
    val n = locations.size
    val base = n * (LAPS / 2)   // a lap boundary far from both ends, so either direction has room
    val selectedIdx = locations.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = base + selectedIdx)
    val scope = rememberCoroutineScope()
    val currentLocations by rememberUpdatedState(locations)
    val currentSelected by rememberUpdatedState(selectedId)
    val select by rememberUpdatedState(onSelect)

    // Bring the selection to the centre whenever it changes from outside (a swipe on the
    // forecast, a reload after the Locations screen): jump on first layout, glide after.
    // Picks the copy nearest what is already on screen, so a swipe past the end wraps.
    val placed = remember { mutableStateOf(false) }
    LaunchedEffect(selectedId, n) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
        if (centredIndex(state)?.mod(n) != selectedIdx) {
            centre(state, nearestCopy(state, n, selectedIdx), animate = placed.value)
        }
        placed.value = true
    }

    // Settle → centre the nearest tab exactly and select it.
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }
            .distinctUntilChanged()
            .drop(1)
            .filter { !it }
            .collect {
                val v = centredIndex(state) ?: return@collect
                centre(state, v, animate = true)
                val loc = currentLocations[v.mod(currentLocations.size)]
                if (loc.id != currentSelected) select(loc.id)
            }
    }

    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TAB_GAP),
    ) {
        items(count = n * LAPS, key = { it }) { v ->
            val loc = locations[v % n]
            // A tap only scrolls; the settle that follows makes the selection, as a fling's does.
            PlaceTab(loc, loc.id == selectedId, locationMode) {
                scope.launch { centre(state, v, animate = true) }
            }
        }
    }
}

/** The virtual index of [idx]'s copy closest to the item currently centred. */
private fun nearestCopy(state: LazyListState, n: Int, idx: Int): Int {
    val from = centredIndex(state) ?: state.firstVisibleItemIndex
    val lap = from - from.mod(n)
    return listOf(lap - n + idx, lap + idx, lap + n + idx).minBy { abs(it - from) }
}

private fun centredIndex(state: LazyListState): Int? {
    val info = state.layoutInfo
    val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - mid) }?.index
}

private suspend fun centre(state: LazyListState, index: Int, animate: Boolean) {
    fun delta(): Float? {
        val info = state.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return null
        val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2
        return (item.offset + item.size / 2 - mid).toFloat()
    }
    if (delta() == null) {
        state.scrollToItem(index)
        withFrameNanos { }   // let the jump lay out before measuring where the item landed
    }
    val d = delta() ?: return
    if (abs(d) < 1f) return
    if (animate) state.animateScrollBy(d, tween(DUR_MS, easing = EASE_SNAP)) else state.scrollBy(d)
}

@Composable
private fun PlaceTab(
    loc: SavedLocation,
    selected: Boolean,
    locationMode: LocationProvider.LocationMode,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = Skin.palette
    val ink = Color(if (selected) p.onAccent else p.ink)
    Box(
        modifier.heightIn(min = 40.dp).semantics { this.selected = selected }.clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.then(if (modifier == Modifier) Modifier.widthIn(max = TAB_MAX_W) else Modifier.fillMaxWidth()).heightIn(min = 34.dp)
                .clip(ControlShape).background(Color(if (selected) p.accent else p.alt)).padding(horizontal = TAB_PAD),
            horizontalArrangement = Arrangement.spacedBy(TAB_ICON_GAP, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loc.isCurrent) Glyph(locationMode.iconRes, locationMode.label, TAB_ICON, if (selected) ink else Color(p.muted))
            Body(loc.label, color = ink, weight = FontWeight.SemiBold, size = TAB_TEXT, maxLines = 1)
        }
    }
}

/** Each tab's natural width, to decide whether they can all share the bar. */
@Composable
private fun tabWidths(locations: List<SavedLocation>): List<Dp> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = LocalTextStyle.current.merge(TextStyle(fontSize = TAB_TEXT, fontWeight = FontWeight.SemiBold))
    return remember(locations, density, style) {
        locations.map { loc ->
            val text = with(density) { measurer.measure(loc.label, style).size.width.toDp() }
            text + 1.dp + TAB_PAD * 2 + if (loc.isCurrent) TAB_ICON + TAB_ICON_GAP else 0.dp
        }
    }
}

private val TAB_TEXT = 13.sp
private val TAB_PAD = 10.dp
private val TAB_GAP = 6.dp
private val TAB_MAX_W = 180.dp
private val TAB_ICON = 13.dp
private val TAB_ICON_GAP = 4.dp
private val EDGE = 10.dp

/** Copies of the list laid end to end; far more than any fling can cross. */
private const val LAPS = 1000

private const val DUR_MS = 200
private val EASE_SNAP = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1f)
