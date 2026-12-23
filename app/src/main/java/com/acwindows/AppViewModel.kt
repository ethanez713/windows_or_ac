package com.acwindows

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the screen shows for one location. [state] outlives a failed refresh, with [error] beside it. */
data class AppUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val state: AppState? = null,
    val error: String? = null,
    val updatedAtMs: Long = 0L,
)

internal fun AppUiState.fetchStarted() = copy(loading = state == null, refreshing = true, error = null)

internal fun AppUiState.fetchFailed() = copy(
    loading = false, refreshing = false,
    error = if (state == null) "No weather source could be reached" else "Refresh failed, showing the last data",
)

/**
 * Takes in a partial or [final] result. The hourly feeds are slower than the readings, so
 * what is already on screen stays until its replacement arrives.
 */
internal fun AppUiState.fetched(new: AppState, final: Boolean, nowMs: Long): AppUiState {
    val hasForecast = new.forecast.points.isNotEmpty()
    if (!hasForecast && new.consensus.confidence == Confidence.NONE) return if (final) fetchFailed() else this
    val merged = when {
        state == null -> new
        !hasForecast -> new.copy(forecast = state.forecast, nearTerm = state.nearTerm)
        !final && new.nearTerm == null -> new.copy(nearTerm = state.nearTerm)
        else -> new
    }
    return copy(loading = false, refreshing = !final, state = merged, updatedAtMs = nowMs, error = null)
}

/**
 * Fetches [AppState] off the main thread, one slot per saved location, so switching back to a
 * place already fetched this session is instant.
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val _locations = MutableStateFlow(Locations.load(app))
    val locations: StateFlow<List<SavedLocation>> = _locations.asStateFlow()

    private val _selectedId = MutableStateFlow(Locations.selected(app).id)
    val selectedId: StateFlow<String> = _selectedId.asStateFlow()

    private val slots = MutableStateFlow<Map<String, AppUiState>>(emptyMap())
    val ui: StateFlow<AppUiState> = combine(slots, _selectedId) { m, id -> m[id] ?: AppUiState() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppUiState())

    /** Everything a fetched forecast was scored and merged with. */
    private data class Settings(val comfort: Comfort, val weights: Map<String, Double>, val keys: Secrets, val unit: TempUnit)

    private val fetchedWith = mutableMapOf<String, Settings>()

    /** Locations whose in-flight fetch is already out of date and must run again when it lands. */
    private val rerun = mutableSetOf<String>()

    init { refresh() }

    fun select(id: String) {
        if (id == _selectedId.value) return
        Locations.select(getApplication(), id)
        _selectedId.value = id
        refreshIfOutdated()
    }

    /** Step through the list in carousel order, wrapping at both ends. */
    fun selectAdjacent(step: Int) {
        val list = _locations.value
        if (list.size < 2) return
        val i = list.indexOfFirst { it.id == _selectedId.value }.coerceAtLeast(0)
        select(list[(i + step).mod(list.size)].id)
    }

    /** Another screen may have edited the locations or the settings, and the data may have aged. */
    fun onResume() {
        val app = getApplication<Application>()
        val list = Locations.load(app)
        val ids = list.map { it.id }.toSet()
        _locations.value = list
        slots.update { m -> m.filterKeys { it in ids } }
        _selectedId.value = Locations.selected(app).id
        refreshIfOutdated()
    }

    private fun refreshIfOutdated() {
        val id = _selectedId.value
        val slot = slots.value[id]
        val settingsChanged = fetchedWith[id].let { it != null && it != currentSettings() }
        val stale = slot?.state == null || System.currentTimeMillis() - slot.updatedAtMs > WidgetCache.TTL_MS
        if (settingsChanged || stale) refresh(force = settingsChanged)
    }

    private fun currentSettings(): Settings {
        val app = getApplication<Application>()
        val cfg = AppConfig.load(app)
        return Settings(cfg.comfort, cfg.sourceWeights, cfg.secrets, TempUnit.load(app))
    }

    private fun slot(id: String, f: (AppUiState) -> AppUiState) =
        slots.update { m -> m + (id to f(m[id] ?: AppUiState())) }

    /** [force]: a fetch already running is stale (e.g. location permission just landed). */
    fun refresh(force: Boolean = false) {
        val id = _selectedId.value
        if (slots.value[id]?.refreshing == true) {
            if (force) rerun += id
            return
        }
        slot(id) { it.fetchStarted() }
        fetchedWith[id] = currentSettings()
        viewModelScope.launch {
            try {
                fetch(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                slot(id) { it.fetchFailed() }
            }
            if (rerun.remove(id) && id == _selectedId.value) refresh()
        }
    }

    private suspend fun fetch(id: String) {
        val app = getApplication<Application>()
        // loadResolved re-reads the fix for the Current location, so the app and the widget
        // agree on where "here" is.
        val cfg = AppConfig.loadResolved(app, Locations.byId(app, id))
        if (id == Locations.CURRENT_ID) _locations.value = Locations.load(app)
        val result = WeatherRepository.fetchAppStateProgressive(cfg, ResponseCache(app)) { partial ->
            slot(id) { it.fetched(partial, final = false, System.currentTimeMillis()) }
        }
        slot(id) { it.fetched(result, final = true, System.currentTimeMillis()) }
    }
}
