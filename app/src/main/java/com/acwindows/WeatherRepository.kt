package com.acwindows

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/** Fetches every source in parallel and assembles what the widget and the app draw from them. */
object WeatherRepository {

    /** Don't render until at least this many sources have answered (ok or failed). */
    private const val MIN_SOURCES = 3

    /**
     * Once [MIN_SOURCES] have answered, wait at most this long for the stragglers
     * before drawing with whatever's in. Until 3 have answered we keep waiting
     * (bounded only by each fetch's own HTTP timeout).
     */
    private const val SOURCE_SOFT_DEADLINE_MS = 5_000L

    private const val APP_FORECAST_DAYS = 14

    /** The app's "now → end of day" view never needs more than a day of 15-minute rows. */
    private const val NEAR_TERM_HOURS = 24

    /**
     * The widget's fetch: current readings plus the hourly forecast. [onUpdate] gets a fresh
     * result on every arrival once [MIN_SOURCES] sources have answered.
     */
    suspend fun fetchProgressive(
        cfg: AppConfig, cache: ResponseCache, onUpdate: suspend (WeatherResult) -> Unit,
    ): WeatherResult = coroutineScope {
        val hours = cfg.widgetForecastHours
        val sources = WeatherSources(cfg, cache)
        val readingTasks = sources.readings().map { async(Dispatchers.IO) { it() } }
        val primary = async(Dispatchers.IO) { sources.openMeteoHours(hours) }
        val rain = rainFeeds(sources, hours, "&forecast_hours=$hours").map { async(Dispatchers.IO) { it() } }
        driveProgressive(
            readingTasks, rain + primary,
            assemble = { readings, feeds ->
                WeatherResult(
                    consensusOf(readings, cfg.sourceWeights, readingTasks.size),
                    ForecastBuilder.build(rowsOf(feeds, primary), rain.map { rowsOf(feeds, it) }, cfg.comfort),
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
    ): AppState = coroutineScope {
        val sources = WeatherSources(cfg, cache)
        val readingTasks = sources.readings().map { async(Dispatchers.IO) { it() } }
        val primary = async(Dispatchers.IO) { sources.openMeteoDays(APP_FORECAST_DAYS) }
        val rain = rainFeeds(sources, APP_FORECAST_DAYS * 24, "&forecast_days=$APP_FORECAST_DAYS")
            .map { async(Dispatchers.IO) { it() } }
        val nearTerm = async(Dispatchers.IO) { sources.openMeteoQuarterHours(NEAR_TERM_HOURS) }
        driveProgressive(
            readingTasks, rain + primary + nearTerm,
            assemble = { readings, feeds ->
                val quarterHours = rowsOf(feeds, nearTerm)
                AppState(
                    consensusOf(readings, cfg.sourceWeights, readingTasks.size),
                    ForecastBuilder.build(rowsOf(feeds, primary), rain.map { rowsOf(feeds, it) }, cfg.comfort),
                    readings.toList(),
                    nearTerm = if (quarterHours.isEmpty()) null else
                        ForecastBuilder.build(quarterHours, emptyList(), cfg.comfort, stepMinutes = 15),
                )
            },
            onUpdate = onUpdate,
        )
    }

    /** The feeds that vote on rain beside Open-Meteo's own. Each covers as much of the span as it has. */
    private fun rainFeeds(sources: WeatherSources, hours: Int, range: String): List<() -> List<ForecastRow>> =
        listOfNotNull(
            { sources.nwsRain(hours) }, { sources.metnoRain(hours) }, { sources.ecmwfRain(range) },
            sources.tomorrowIoRain(),
        )

    @Suppress("UNCHECKED_CAST")
    private fun rowsOf(feeds: Map<Deferred<*>, Any?>, key: Deferred<*>): List<ForecastRow> =
        feeds[key] as? List<ForecastRow> ?: emptyList()

    /**
     * The shared progressive engine. Awaits [readingTasks] and [feeds] as they finish,
     * accumulating each into [readings] / a per-feed value map, and calls [onUpdate]
     * with a freshly [assemble]d result on every arrival once [MIN_SOURCES] sources
     * have answered. Caps the wait at [SOURCE_SOFT_DEADLINE_MS] (measured from start)
     * once that floor is met, then cancels any stragglers and returns the final result.
     */
    private suspend fun <R> driveProgressive(
        readingTasks: List<Deferred<SourceReading>>,
        feeds: List<Deferred<*>>,
        assemble: (readings: List<SourceReading>, feeds: Map<Deferred<*>, Any?>) -> R,
        onUpdate: suspend (R) -> Unit,
    ): R {
        val readings = ArrayList<SourceReading>(readingTasks.size)
        val feedValues = HashMap<Deferred<*>, Any?>()
        val readingSet = readingTasks.toHashSet()
        val pending = HashSet<Deferred<*>>(readingTasks.size + feeds.size).apply {
            addAll(readingTasks); addAll(feeds)
        }
        val startNs = System.nanoTime()
        fun elapsedMs() = (System.nanoTime() - startNs) / 1_000_000

        while (pending.isNotEmpty()) {
            val haveEnough = readings.size >= MIN_SOURCES
            if (haveEnough && elapsedMs() >= SOURCE_SOFT_DEADLINE_MS) break
            // Wait indefinitely for the 3rd answer; once we have it, only for the deadline remainder.
            val waitMs = if (haveEnough) SOURCE_SOFT_DEADLINE_MS - elapsedMs() else null
            val done = awaitNext(pending, waitMs) { d, v ->
                if (d in readingSet) readings.add(v as SourceReading) else feedValues[d] = v
            } ?: break   // deadline hit while waiting on stragglers
            pending.remove(done)
            if (readings.size >= MIN_SOURCES) onUpdate(assemble(readings, feedValues))
        }
        pending.forEach { it.cancel() }
        return assemble(readings, feedValues)
    }

    /**
     * Suspends until the next deferred in [pending] completes, hands its (deferred,
     * value) to [capture], and returns that deferred. With [waitMs] non-null it gives
     * up after that many ms (returning null); null means wait without a timeout.
     */
    private suspend fun awaitNext(
        pending: Set<Deferred<*>>,
        waitMs: Long?,
        capture: (Deferred<*>, Any?) -> Unit,
    ): Deferred<*>? {
        suspend fun pick(): Deferred<*> = select {
            pending.forEach { d -> d.onAwait { v -> capture(d, v); d } }
        }
        return when {
            waitMs == null -> pick()
            waitMs <= 0L -> null
            else -> withTimeoutOrNull(waitMs) { pick() }
        }
    }
}
