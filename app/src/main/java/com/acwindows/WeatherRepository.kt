package com.acwindows

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val APP_FORECAST_DAYS = 14

/** The app's "now → end of day" view never needs more than a day of 15-minute rows. */
private const val NEAR_TERM_HOURS = 24

private typealias Feed = () -> List<ForecastRow>

/** Fetches every source in parallel and assembles what the widget and the app draw from them. */
object WeatherRepository {

    /**
     * The widget's fetch: current readings plus the hourly forecast. [onUpdate] gets a fresh
     * result as sources arrive; the return value is the last one.
     */
    suspend fun fetchProgressive(
        cfg: AppConfig, cache: ResponseCache, onUpdate: suspend (WeatherResult) -> Unit,
    ): WeatherResult {
        val hours = cfg.widgetForecastHours
        val sources = WeatherSources(cfg, cache)
        val readings = sources.readings()
        val primary: Feed = { sources.openMeteoHours(hours) }
        val rain = rainFeeds(sources, hours, "&forecast_hours=$hours")
        return collectProgressively(
            readings, rain + primary,
            assemble = { answered, rows ->
                WeatherResult(
                    consensusOf(answered, cfg.sourceWeights, readings.size),
                    ForecastBuilder.build(rows[primary].orEmpty(), rain.mapNotNull { rows[it] }, cfg.comfort),
                )
            },
            onUpdate = onUpdate,
        )
    }

    /**
     * The app's fetch: current readings, a multi-day hourly forecast, and the 15-minute series
     * for today's "now" view. Same progressive policy as [fetchProgressive].
     */
    suspend fun fetchAppStateProgressive(
        cfg: AppConfig, cache: ResponseCache, onUpdate: suspend (AppState) -> Unit,
    ): AppState {
        val sources = WeatherSources(cfg, cache)
        val readings = sources.readings()
        val primary: Feed = { sources.openMeteoDays(APP_FORECAST_DAYS) }
        val nearTerm: Feed = { sources.openMeteoQuarterHours(NEAR_TERM_HOURS) }
        val rain = rainFeeds(sources, APP_FORECAST_DAYS * 24, "&forecast_days=$APP_FORECAST_DAYS")
        return collectProgressively(
            readings, rain + primary + nearTerm,
            assemble = { answered, rows ->
                AppState(
                    consensusOf(answered, cfg.sourceWeights, readings.size),
                    ForecastBuilder.build(rows[primary].orEmpty(), rain.mapNotNull { rows[it] }, cfg.comfort),
                    answered,
                    nearTerm = rows[nearTerm]?.takeIf { it.isNotEmpty() }
                        ?.let { ForecastBuilder.build(it, emptyList(), cfg.comfort, stepMinutes = 15) },
                )
            },
            onUpdate = onUpdate,
        )
    }

    /** The feeds that vote on rain beside Open-Meteo's own. Each covers as much of the span as it has. */
    private fun rainFeeds(sources: WeatherSources, hours: Int, range: String): List<Feed> = listOfNotNull(
        { sources.nwsRain(hours) }, { sources.metnoRain(hours) }, { sources.ecmwfRain(range) },
        sources.tomorrowIoRain(),
    )
}

/** Don't draw until at least this many sources have answered, ok or failed. */
private const val MIN_SOURCES = 3

/** How long the rest may take once [MIN_SOURCES] have answered. */
private const val STRAGGLER_GRACE_MS = 5_000L

/**
 * Runs every fetch at once and calls [onUpdate] with a fresh result on each arrival, from the
 * [MIN_SOURCES]th reading on. Whatever is still missing [graceMs] after that is left out of
 * the returned result.
 *
 * The fetches block on network I/O and so can't be cancelled. They run in a scope of their
 * own, because a child coroutine would hold the caller until its HTTP timeout; a straggler
 * instead finishes in the background, where its body still lands in the response cache.
 */
internal suspend fun <R> collectProgressively(
    readings: List<() -> SourceReading>,
    feeds: List<() -> List<ForecastRow>>,
    graceMs: Long = STRAGGLER_GRACE_MS,
    assemble: (List<SourceReading>, Map<() -> List<ForecastRow>, List<ForecastRow>>) -> R,
    onUpdate: suspend (R) -> Unit,
): R {
    val answered = mutableListOf<SourceReading>()
    val rows = mutableMapOf<() -> List<ForecastRow>, List<ForecastRow>>()
    fun result() = assemble(answered.toList(), rows.toMap())

    // Each fetch delivers its own bookkeeping step, so only this coroutine touches the results.
    val arrivals = Channel<() -> Unit>(Channel.UNLIMITED)
    val fetches = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
        readings.forEach { fetch -> fetches.launch { fetch().let { arrivals.send { answered += it } } } }
        feeds.forEach { fetch -> fetches.launch { fetch().let { arrivals.send { rows[fetch] = it } } } }

        var pending = readings.size + feeds.size
        while (pending > 0 && answered.size < MIN_SOURCES) {
            arrivals.receive()()
            pending--
        }
        withTimeoutOrNull(graceMs) {
            onUpdate(result())
            while (pending > 0) {
                arrivals.receive()()
                pending--
                onUpdate(result())
            }
        }
        return result()
    } finally {
        fetches.cancel()
    }
}
