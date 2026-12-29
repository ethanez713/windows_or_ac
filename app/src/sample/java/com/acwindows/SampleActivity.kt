package com.acwindows

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.cos

/** Shows one [Scene] of sample data. Each is a state the real app reaches only when something goes wrong or gets long. */
class SampleActivity : ComponentActivity() {
    private var scene by mutableStateOf(Scene.HOME)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        seed()
        scene = sceneOf(intent)
        pinIfAsked(intent)
        setThemedContent { key(scene) { scene.content(::finish) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        scene = sceneOf(intent)
    }

    /** `--ez pin true` asks the launcher to place the widget, to look at it where it lives. */
    private fun pinIfAsked(intent: Intent) {
        if (!intent.getBooleanExtra("pin", false)) return
        AppWidgetManager.getInstance(this).requestPinAppWidget(ComponentName(this, ForecastWidgetProvider::class.java), null, null)
    }

    private fun sceneOf(intent: Intent) = Scene.entries.firstOrNull { it.name == intent.getStringExtra("scene") } ?: Scene.HOME

    /** Places and cached forecasts, so the real Locations, Settings and widget screens have something in them. */
    private fun seed() {
        if (Locations.load(this).size < 2) Locations.save(this, SampleWeather.places)
        SampleWeather.places.forEach { WidgetCache.save(this, it.id, SampleWeather.snapshot()) }
        ForecastWidgetProvider.renderAll(this, refreshing = false)
    }
}

internal enum class Scene(val content: @Composable (onBack: () -> Unit) -> Unit) {
    HOME({ Home() }),
    ONE_PLACE({ Home(places = listOf(SampleWeather.here)) }),
    MANY_PLACES({ Home(places = SampleWeather.places + SampleWeather.portland + longPlace) }),
    LONG_NAME({ Home(selected = longPlace, places = SampleWeather.places.take(2) + longPlace) }),
    FIRST_LOAD({ Home(AppUiState()) }),
    REFRESHING({ Home(loaded(SampleWeather.state(SampleWeather.readings().take(3))).copy(refreshing = true)) }),
    OFFLINE({ Home(loaded().copy(error = "Refresh failed, showing the last data")) }),
    NO_FORECAST({ Home(AppUiState(loading = false, error = "No weather source could be reached")) }),
    KEY_REJECTED({ Home(loaded(SampleWeather.state(failing("tomorrowio", "HTTP 401")))) }),
    SOURCE_DOWN({ Home(loaded(SampleWeather.state(failing("nws", "HTTP 503")))) }),
    NOT_COVERED({ Home(loaded(SampleWeather.state(failing("nws", "HTTP 404")))) }),
    DISAGREE({ Home(loaded(SampleWeather.state(hotStation()))) }),
    ONE_SOURCE({ Home(loaded(SampleWeather.state(SampleWeather.readings().take(1)))) }),
    LOCATION_OFF({ Home(selected = SampleWeather.here, mode = LocationProvider.LocationMode.OFF) }),
    LOCATION_NOT_ALLOWED({ Home(selected = SampleWeather.here, mode = LocationProvider.LocationMode.NOT_ALLOWED) }),
    BELOW_ZERO({ Home(edited { p, h -> p.copy(tempF = p.tempF!! - 85, dewPointF = p.dewPointF!! - 80 + h % 3) }) }),
    FLAT({ Home(edited { p, _ -> p.copy(tempF = 60.0, dewPointF = 58.0) }) }),
    /** Freezing at dawn and scorching by afternoon, so every state of both lines shows at once. */
    SWING({ Home(edited { p, h -> cos(h * Math.PI / 12).let { p.copy(tempF = 63 - 36 * it, dewPointF = 50 - 20 * it) } }) }),
    SPIKE({ Home(edited { p, h -> p.copy(tempF = if (h == 0) 97.0 else 62.0) }) }),
    MISSING_HOURS({ Home(edited { p, h -> if (h in 8..13) p.copy(tempF = null, dewPointF = null, aqi = null, uvIndex = null, precipProb = null, precipIn = null) else p }) }),
    NO_READINGS({ Home(edited { p, _ -> p.copy(tempF = null, dewPointF = null, aqi = null, uvIndex = null, cloudPct = null, precipProb = null, precipIn = null) }) }),
    SOAKING({ Home(edited { p, _ -> p.copy(precipProb = 100.0, precipIn = 0.35, thunderProb = 70.0) }) }),
    SOURCES({ Sources(SampleWeather.state()) }),
    SOURCES_TROUBLE({ Sources(SampleWeather.state(hotStation().map { if (it.source == "tomorrowio") it.copy(ok = false, error = "HTTP 401", tempF = null) else it }.filter { it.source != "airnow" })) }),
    LOCATIONS({ back -> Places(SampleWeather.places + SampleWeather.portland, null, LocationProvider.LocationMode.LIVE, back) }),
    PLACE_NOT_FOUND({ back -> Places(SampleWeather.places, SearchResult.NotFound("Rivertn"), LocationProvider.LocationMode.NOT_ALLOWED, back) }),
    PLACES_FULL({ back -> Places(List(20) { SampleWeather.places[it % 5].copy(id = "p$it", kind = if (it == 0) LocationKind.CURRENT else LocationKind.FIXED) }, null, LocationProvider.LocationMode.OFF, back) }),
    NICKNAME({ back -> Places(SampleWeather.places, null, LocationProvider.LocationMode.LIVE, back); NicknameDialog(SampleWeather.places[2], {}, {}) }),
    KEY_EMPTY({ back -> Settings(back); KeyDialog(SecretsStore.Key.AIRNOW, "", {}, {}) }),
    KEY_SAVED({ back -> Settings(back); KeyDialog(SecretsStore.Key.TOMORROW_IO, "not-a-real-key-123", {}, {}) }),
    SETTINGS({ back -> Settings(back) }),
    WIDGET_SETTINGS({ back -> WidgetSettings(SampleWeather.snapshot(), back) }),
    WIDGET_LOADING({ back -> WidgetSettings(null, back) }),
    WIDGET_EMPTY({ back -> WidgetSettings(Snapshot(), back) }),
}

private val longPlace = SavedLocation(
    "long", LocationKind.FIXED, 10.9, 20.9, "Llanfairpwllgwyngyll and the Outer Shoals, Wyoming", "Grandmother's lake house, upstairs",
)

private fun loaded(state: AppState = SampleWeather.state()) = AppUiState(loading = false, state = state, updatedAtMs = System.currentTimeMillis())

private fun failing(source: String, error: String) =
    SampleWeather.readings().map { if (it.source == source) SourceReading(source, ok = false, error = error) else it }

private fun hotStation() = SampleWeather.readings().map { if (it.source == "nws") it.copy(tempF = 82.6) else it }

/** Today with its hours changed, and scored again. */
private fun edited(change: (ForecastPoint, Int) -> ForecastPoint): AppUiState {
    val today = LocalDate.now().toString()
    val points = SampleWeather.forecast().points.mapIndexed { i, p ->
        if (!p.time.startsWith(today)) return@mapIndexed p
        val q = change(p, i % 24)
        val b = Score.windowScoreBreakdown(Comfort(), q.tempF, q.dewPointF, q.aqi, q.precipProb)
        q.copy(score = b.score, breakdown = b)
    }
    return loaded(SampleWeather.state(forecast = Forecast(points)))
}

@Composable
private fun Home(
    ui: AppUiState = remember { loaded() }, places: List<SavedLocation> = SampleWeather.places, selected: SavedLocation = places.getOrElse(1) { places.first() },
    mode: LocationProvider.LocationMode = LocationProvider.LocationMode.LIVE,
) {
    var at by remember { mutableStateOf(selected) }
    val step = { by: Int -> at = places[(places.indexOf(at) + by).mod(places.size)] }
    HomeScreen(ui, places, at, mode, { id -> at = places.first { it.id == id } }, step, {}, {})
}

@Composable
private fun Sources(state: AppState) = Box(Modifier.fillMaxSize().background(Color(Skin.palette.panel)).padding(top = 60.dp), Alignment.TopStart) {
    val cfg = AppConfig(
        10.0, 20.0, Comfort(), Secrets(tomorrowIo = "sample", pirateWeather = "sample", airNow = "sample".takeIf { state.sources.any { it.source == "airnow" } }),
        AppConfig.KNOWN_SOURCES.associateWith { if (it == "nws" || it == "airnow") 2.0 else 1.0 },
    )
    SourcesContent(state, cfg, TempUnit.F, System.currentTimeMillis(), {}, {}, {})
}

@Composable
private fun Places(items: List<SavedLocation>, result: SearchResult?, mode: LocationProvider.LocationMode, onBack: () -> Unit) {
    var list by remember { mutableStateOf(items) }
    var query by remember { mutableStateOf((result as? SearchResult.NotFound)?.query.orEmpty()) }
    LocationsScreen(
        list, query, result, mode, onBack, { query = it }, {}, { list = it }, {},
        onRename = { loc, name -> list = list.map { if (it.id == loc.id) it.copy(nickname = name.ifBlank { null }) else it } },
        onRemove = { loc -> list = list - loc }, onFixLocation = {},
    )
}

@Composable
private fun Settings(onBack: () -> Unit) {
    val context = LocalContext.current
    val saved = remember { SettingsDraft.load(context) }
    var draft by remember { mutableStateOf(saved) }
    SettingsScreen(draft, draft != saved, atSources = false, { draft = it }, { draft = saved }, onBack)
}

@Composable
private fun WidgetSettings(snapshot: Snapshot?, onBack: () -> Unit) {
    val saved = ForecastWidgetConfig(locationId = "home")
    var cfg by remember { mutableStateOf(saved) }
    WidgetSettingsScreen(cfg, SampleWeather.places, adding = snapshot == null, changed = cfg != saved, snapshot, { cfg = it }, { cfg = saved }, onBack)
}
