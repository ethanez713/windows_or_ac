package com.acwindows

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.delay

/**
 * One widget's settings under a live preview, drawn by [ForecastPanel] itself.
 *
 * Also the widget's `android:configure` activity, so it runs once as part of adding one:
 * RESULT_OK is set up front and Save commits and finishes, but leaving by Back commits too,
 * so no route out of here loses the widget.
 */
class ForecastWidgetSettingsActivity : ComponentActivity() {

    /** Outlives a rotation. */
    internal class Staged : ViewModel() {
        var saved by mutableStateOf<ForecastWidgetConfig?>(null)
        var draft by mutableStateOf<ForecastWidgetConfig?>(null)
    }

    private val staged: Staged by viewModels()
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (staged.saved == null) {
            // A removed place reads as the phone's own, so the menu opens on what the widget shows.
            val now = ForecastWidgetConfig.load(this, widgetId).copy(locationId = ForecastWidgetProvider.locationOf(this, widgetId).id)
            staged.saved = now
            staged.draft = now
        }
        // The add flow allocates the id before placing the widget, so the provider doesn't
        // list it yet, which is what tells the two entry points apart.
        val adding = widgetId !in ForecastWidgetProvider.widgetIds(this)
        setThemedContent {
            val draft = staged.draft ?: return@setThemedContent
            WidgetSettingsScreen(
                draft, Locations.load(this), adding, changed = draft != staged.saved, snapshot = rememberSnapshot(draft.locationId),
                onChange = { staged.draft = it }, onDiscard = { staged.draft = staged.saved }, onDone = ::finish,
            )
        }
    }

    override fun onPause() {
        super.onPause()
        if (isFinishing) commit()
    }

    private fun commit() {
        val draft = staged.draft ?: return
        val before = staged.saved ?: return
        if (draft != before) {
            ForecastWidgetConfig.save(this, widgetId, draft)
            if (draft.hours > before.hours) ForecastWidgetProvider.enqueueRefresh(this)
            staged.saved = draft
        }
        ForecastWidgetProvider.renderAll(this, refreshing = false)
    }
}

/**
 * The cached forecast for a place, fetching it when there is none: a fresh install, a place no
 * widget shows, or a widget added before the app has ever run.
 */
@Composable
private fun rememberSnapshot(locationId: String): Snapshot? {
    val context = LocalContext.current
    return produceState(WidgetCache.load(context, locationId), locationId) {
        value = WidgetCache.load(context, locationId)
        if (value != null) return@produceState
        ForecastWidgetProvider.enqueueRefresh(context, locationId)
        repeat(PREVIEW_POLLS) {
            delay(PREVIEW_POLL_MS)
            value = WidgetCache.load(context, locationId)
            if (value != null) return@produceState
        }
    }.value
}

private const val PREVIEW_POLL_MS = 1500L
private const val PREVIEW_POLLS = 20

@Composable
internal fun WidgetSettingsScreen(
    cfg: ForecastWidgetConfig, places: List<SavedLocation>, adding: Boolean, changed: Boolean, snapshot: Snapshot?,
    onChange: (ForecastWidgetConfig) -> Unit, onDiscard: () -> Unit, onDone: () -> Unit,
) {
    val p = Skin.palette
    val place = places.firstOrNull { it.id == cfg.locationId } ?: places.first { it.isCurrent }
    Column(Modifier.fillMaxSize().background(Color(p.bg)).statusBarsPadding()) {
        ScreenHeader("Widget, ${place.label}", onDone) {
            PrimaryButton(if (adding) "Add widget" else "Save", Modifier.padding(end = 10.dp), 34.dp, onClick = onDone)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 10.dp, end = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Preview(cfg, place, snapshot)
            Card {
                PlaceMenu(place, places) { onChange(cfg.copy(locationId = it.id)) }
                SettingRow("Hours ahead") {
                    ValueSlider(cfg.hours, ForecastWidgetConfig.MIN_HOURS..ForecastWidgetConfig.MAX_HOURS, "Hours ahead", "${cfg.hours} h") {
                        onChange(cfg.copy(hours = it))
                    }
                }
                SettingRow("Theme") { Segments(ThemeChoice.entries, cfg.theme, "Theme", { it.label }) { onChange(cfg.copy(theme = it)) } }
                SettingRow("Text size") {
                    ValueSlider(
                        cfg.textScalePct, ForecastWidgetConfig.MIN_TEXT_SCALE..ForecastWidgetConfig.MAX_TEXT_SCALE, "Text size",
                        "${cfg.textScalePct}%", step = 5,
                    ) { onChange(cfg.copy(textScalePct = it)) }
                }
                SettingRow("Opacity") {
                    ValueSlider(cfg.opacityPct, 0..100, "Opacity", "${cfg.opacityPct}%", step = 5) { onChange(cfg.copy(opacityPct = it)) }
                }
            }
            Card {
                SeriesToggles(cfg, onChange)
                ToggleRow("Hide rain below ${plain(AppConfig.load(LocalContext.current).comfort.rainProbIdeal)}%", cfg.hideUnlikelyRain) {
                    onChange(cfg.copy(hideUnlikelyRain = it))
                }
                SettingRow("Tap") {
                    Segments(listOf(true, false), cfg.tapOpensApp, "Tap", { if (it) "Open app" else "Refresh" }) { onChange(cfg.copy(tapOpensApp = it)) }
                }
            }
            if (changed) TextAction("Discard changes", Modifier.fillMaxWidth(), onClick = onDiscard)
        }
    }
}

@Composable
private fun Preview(cfg: ForecastWidgetConfig, place: SavedLocation, snapshot: Snapshot?) {
    val context = LocalContext.current
    val dark = cfg.theme.isDark(context)
    val palette = Tokens.of(dark)
    Box(Modifier.fillMaxWidth().clip(CardShape).background(Color(Skin.palette.wallpaper)).padding(12.dp)) {
        val card = Modifier.fillMaxWidth().height(166.dp).clip(RoundedCornerShape(ForecastPanel.CORNER_DP.dp))
            .background(Color(palette.panel).copy(alpha = cfg.opacityPct / 100f))
        if (snapshot == null || snapshot.scores.isEmpty()) {
            Box(card, contentAlignment = Alignment.Center) {
                Data(if (snapshot == null) "fetching the forecast" else "no hourly forecast yet", color = Color(palette.muted))
            }
        } else {
            BoxWithConstraints(card) {
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val drawn: Bitmap = remember(cfg, place, snapshot, dark, width, height) {
                    ForecastPanel.render(
                        context, snapshot, AppConfig.load(context, place), place.label, cfg, TempUnit.load(context), Clock.load(context),
                        width, height, context.resources.displayMetrics.density, dark,
                    )
                }
                Image(drawn.asImageBitmap(), "Preview of the widget", Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun PlaceMenu(place: SavedLocation, places: List<SavedLocation>, onPick: (SavedLocation) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val p = Skin.palette
    Box {
        SettingRow("Place", Modifier.clickable(role = Role.DropdownList) { open = true }, rule = false) {
            Body(place.label, Modifier.widthIn(max = 220.dp), weight = FontWeight.SemiBold, maxLines = 1)
            Glyph(R.drawable.ic_expand, null, 15.dp, Color(p.faint))
        }
        DropdownMenu(open, { open = false }, Modifier.background(Color(p.alt))) {
            places.forEach { option ->
                DropdownMenuItem(
                    text = { Body(option.label, weight = if (option.id == place.id) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1) },
                    trailingIcon = if (option.id == place.id) ({ Glyph(R.drawable.ic_check, "Selected", 15.dp, Color(p.accent)) }) else null,
                    onClick = { open = false; onPick(option) },
                )
            }
        }
    }
}

@Composable
private fun SeriesToggles(cfg: ForecastWidgetConfig, onChange: (ForecastWidgetConfig) -> Unit) {
    class Series(val name: String, val on: Boolean, val hue: Int, val set: (Boolean) -> ForecastWidgetConfig)
    val p = Skin.palette
    val all = listOf(
        Series("Temperature", cfg.showTemp, p.temp) { cfg.copy(showTemp = it) },
        Series("Dew point", cfg.showDew, p.dew) { cfg.copy(showDew = it) },
        Series("Rain", cfg.showRain, p.rain) { cfg.copy(showRain = it) },
        Series("Air quality", cfg.showAqi, p.aqi) { cfg.copy(showAqi = it) },
        Series("Score", cfg.showScore, p.accent) { cfg.copy(showScore = it) },
        Series("UV", cfg.showUv, p.uv) { cfg.copy(showUv = it) },
        Series("Cloud cover", cfg.showCloud, p.cloud) { cfg.copy(showCloud = it) },
        Series("Night shading", cfg.showDayNight, p.faint) { cfg.copy(showDayNight = it) },
    )
    all.chunked(2).forEachIndexed { row, pair ->
        Row {
            pair.forEach { s ->
                ToggleRow(s.name, s.on, Modifier.weight(1f), Color(s.hue), rule = row > 0) { onChange(s.set(it)) }
            }
        }
    }
}
