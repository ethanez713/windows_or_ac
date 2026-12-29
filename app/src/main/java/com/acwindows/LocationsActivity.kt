package com.acwindows

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch

/**
 * The saved places: add one by search, remove it, nickname it, and drag the list into the
 * order the tabs show. Every change is saved as it is made.
 */
class LocationsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setThemedContent { LocationsRoot(onBack = ::finish) }
    }
}

/** What the last search came to. */
internal sealed interface SearchResult {
    class LookingUp(val query: String) : SearchResult
    class NotFound(val query: String) : SearchResult
    class Added(val place: String) : SearchResult
}

@Composable
private fun LocationsRoot(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf(Locations.load(context)) }
    var query by rememberSaveable { mutableStateOf("") }
    var result by remember { mutableStateOf<SearchResult?>(null) }
    var mode by remember { mutableStateOf(LocationProvider.mode(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { mode = LocationProvider.mode(context) }
    val fixLocation = rememberLocationFixer {
        mode = LocationProvider.mode(context)
        scope.launch {
            val fix = LocationProvider.currentLocation(context) ?: return@launch
            val lat = AppConfig.round4(fix.latitude)
            val lon = AppConfig.round4(fix.longitude)
            Locations.updateCurrentFix(context, lat, lon, LocationProvider.placeName(context, lat, lon))
            items = Locations.load(context)
        }
    }

    LocationsScreen(
        items, query, result, mode, onBack,
        onQuery = { query = it },
        onAdd = {
            val q = query.trim()
            if (q.isNotEmpty() && result !is SearchResult.LookingUp && items.size < Locations.MAX) {
                result = SearchResult.LookingUp(q)
                scope.launch {
                    val hit = LocationProvider.resolve(context, q)
                    result = when {
                        hit == null -> SearchResult.NotFound(q)
                        Locations.add(context, hit.lat, hit.lon, hit.label) == null -> null
                        else -> { query = ""; SearchResult.Added(hit.label) }
                    }
                    items = Locations.load(context)
                }
            }
        },
        onReorder = { items = it },
        onDrop = { Locations.save(context, items) },
        onRename = { loc, name -> Locations.rename(context, loc.id, name); items = Locations.load(context) },
        onRemove = { loc ->
            val shown = ForecastWidgetProvider.boundLocations(context).any { it.id == loc.id }
            Locations.remove(context, loc.id)
            items = Locations.load(context)
            // Its widgets fall back to the phone's own place, which they now need fetched and drawn.
            if (shown) ForecastWidgetProvider.refreshNow(context)
        },
        onFixLocation = fixLocation,
    )
}

@Composable
internal fun LocationsScreen(
    items: List<SavedLocation>, query: String, result: SearchResult?, mode: LocationProvider.LocationMode, onBack: () -> Unit,
    onQuery: (String) -> Unit, onAdd: () -> Unit, onReorder: (List<SavedLocation>) -> Unit, onDrop: () -> Unit,
    onRename: (SavedLocation, String) -> Unit, onRemove: (SavedLocation) -> Unit, onFixLocation: () -> Unit,
) {
    var renaming by remember { mutableStateOf<SavedLocation?>(null) }
    val full = items.size >= Locations.MAX
    val busy = result is SearchResult.LookingUp
    Column(Modifier.fillMaxSize().background(Color(Skin.palette.bg)).statusBarsPadding().imePadding()) {
        ScreenHeader("Locations", onBack) { Caption("${items.size} of ${Locations.MAX}", Modifier.padding(horizontal = 14.dp)) }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 10.dp, end = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(
                    query, onQuery, "Add a place", Modifier.weight(1f),
                    hint = if (full) "${Locations.MAX} is the most it holds" else "City, ZIP, or lat, lon",
                    keyboard = KeyboardOptions(imeAction = ImeAction.Search), actions = KeyboardActions(onSearch = { onAdd() }),
                    leading = R.drawable.ic_search, enabled = !full,
                )
                PrimaryButton("Add", height = 42.dp, enabled = !busy && !full && query.isNotBlank(), onClick = onAdd)
            }
            when (result) {
                is SearchResult.LookingUp -> Caption("looking up “${result.query}”", Modifier.padding(horizontal = 4.dp))
                is SearchResult.Added -> Caption("added ${result.place}", Modifier.padding(horizontal = 4.dp))
                is SearchResult.NotFound -> Notice(
                    R.drawable.ic_not_found, Color(Skin.palette.red), "“${result.query}” not found", "City and state, ZIP, or lat, lon",
                )
                null -> Unit
            }
            Card {
                ReorderableLocations(items, onReorder, onDrop) { loc, handle ->
                    LocationRow(loc, handle, mode, onFixLocation, onRename = { renaming = loc }, onRemove = { onRemove(loc) })
                }
            }
        }
    }
    renaming?.let { loc -> NicknameDialog(loc, onDismiss = { renaming = null }) { onRename(loc, it); renaming = null } }
}

/**
 * A plain [Column] whose rows can be dragged into a new order — the list is capped at
 * [Locations.MAX], so there is nothing for a lazy list to save. A row lifts on long-press
 * anywhere, or at once from its handle; it follows the finger and trades places with a
 * neighbour once it has covered half that neighbour's height. [onReorder] fires on every
 * swap so the list re-lays out under the finger; [onDrop] once, when the finger lifts.
 */
@Composable
private fun ReorderableLocations(
    items: List<SavedLocation>,
    onReorder: (List<SavedLocation>) -> Unit,
    onDrop: () -> Unit,
    row: @Composable (SavedLocation, Modifier) -> Unit,
) {
    // The gesture coroutines outlive recompositions, so they read the list through these.
    val latest by rememberUpdatedState(items)
    val reorder by rememberUpdatedState(onReorder)
    var draggingId by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val lift = Color(Skin.palette.alt)
    val heights = remember { mutableStateMapOf<String, Int>() }

    fun drag(dy: Float) {
        val id = draggingId ?: return
        offset += dy
        val list = latest
        val i = list.indexOfFirst { it.id == id }
        val next = list.getOrNull(i + 1)
        val prev = list.getOrNull(i - 1)
        if (next != null && offset > (heights[next.id] ?: 0) / 2f) {
            reorder(Locations.moved(list, i, i + 1))
            offset -= (heights[next.id] ?: 0)
        } else if (prev != null && offset < -(heights[prev.id] ?: 0) / 2f) {
            reorder(Locations.moved(list, i, i - 1))
            offset += (heights[prev.id] ?: 0)
        }
    }

    fun end() {
        draggingId = null
        offset = 0f
        onDrop()
    }

    Column {
        items.forEachIndexed { i, loc ->
            key(loc.id) {
                val lifted = draggingId == loc.id
                val start: (Any) -> Unit = { draggingId = loc.id; offset = 0f }
                Row(
                    Modifier
                        .onSizeChanged { heights[loc.id] = it.height }
                        .zIndex(if (lifted) 1f else 0f)
                        .graphicsLayer { translationY = if (lifted) offset else 0f }
                        .then(if (i > 0) Modifier.topRule() else Modifier)
                        .background(if (lifted) lift else Color.Transparent)
                        .semantics(mergeDescendants = true) {
                            customActions = listOfNotNull(
                                moveAction("Move up", items, i, i - 1, reorder, onDrop), moveAction("Move down", items, i, i + 1, reorder, onDrop),
                            )
                        }
                        .pointerInput(loc.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = start,
                                onDrag = { change, amount -> change.consume(); drag(amount.y) },
                                onDragEnd = ::end,
                                onDragCancel = ::end,
                            )
                        },
                ) {
                    row(
                        loc,
                        Modifier.pointerInput(loc.id) {
                            detectDragGestures(
                                onDragStart = start,
                                onDrag = { change, amount -> change.consume(); drag(amount.y) },
                                onDragEnd = ::end,
                                onDragCancel = ::end,
                            )
                        },
                    )
                }
            }
        }
    }
}

private fun moveAction(
    name: String, items: List<SavedLocation>, from: Int, to: Int, reorder: (List<SavedLocation>) -> Unit, done: () -> Unit,
): CustomAccessibilityAction? =
    if (to !in items.indices) null else CustomAccessibilityAction(name) { reorder(Locations.moved(items, from, to)); done(); true }

@Composable
private fun LocationRow(
    loc: SavedLocation, handle: Modifier, mode: LocationProvider.LocationMode, onFixLocation: () -> Unit, onRename: () -> Unit, onRemove: () -> Unit,
) {
    val p = Skin.palette
    val blocked = loc.isCurrent && mode != LocationProvider.LocationMode.LIVE
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(handle.width(40.dp).heightIn(min = 46.dp), contentAlignment = Alignment.Center) {
            Glyph(R.drawable.ic_grip, "Drag to reorder", 17.dp, Color(p.faint))
        }
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (loc.isCurrent) Glyph(mode.iconRes, null, 13.dp, Color(if (blocked) p.aqi else p.accent))
                Body(loc.label, weight = FontWeight.SemiBold, maxLines = 1)
            }
            Caption(
                when {
                    blocked -> "${mode.label}, showing ${loc.placeLabel}"
                    loc.isCurrent -> "${mode.label}, ${loc.placeLabel}"
                    loc.nickname != null -> "${loc.placeLabel}, at ${loc.lat}, ${loc.lon}"
                    else -> "${loc.lat}, ${loc.lon}"
                },
                maxLines = 2,
            )
        }
        if (blocked) TextAction(if (mode == LocationProvider.LocationMode.OFF) "Turn on" else "Allow", onClick = onFixLocation)
        IconAction(R.drawable.ic_edit, "Nickname for ${loc.label}", onClick = onRename)
        if (loc.isCurrent) Box(Modifier.size(40.dp)) else IconAction(R.drawable.ic_close, "Remove ${loc.label}", onClick = onRemove)
    }
}

@Composable
internal fun NicknameDialog(loc: SavedLocation, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(loc.nickname.orEmpty()) }
    CardDialog("Nickname for ${if (loc.isCurrent) "Here" else loc.placeLabel}", onDismiss) {
        Field(
            text, { text = it.take(Locations.NICKNAME_MAX) }, "Nickname", Modifier.fillMaxWidth(), hint = "Home, Lake, Office",
            keyboard = KeyboardOptions(imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { onSave(text) }), focusFirst = true,
        ) { Caption("${text.length}/${Locations.NICKNAME_MAX}", Modifier.padding(end = 10.dp)) }
        Caption("blank goes back to ${if (loc.isCurrent) "Here" else loc.placeLabel}", maxLines = 2)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Spring()
            SecondaryButton("Cancel", height = 36.dp, onClick = onDismiss)
            PrimaryButton("Save", height = 36.dp) { onSave(text) }
        }
    }
}
