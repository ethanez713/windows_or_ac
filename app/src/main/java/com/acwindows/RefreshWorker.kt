package com.acwindows

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Fetches the forecast for each location a placed widget shows, caches it under that location
 * and redraws the widgets showing it. Enqueued by [ForecastWidgetProvider] on add, on tap, on
 * cache expiry, and on the 10-minute auto-refresh tick.
 *
 * Every run — however it was triggered — re-arms the next tick, so the auto-refresh
 * chain heals itself and the clock always restarts from the last actual refresh.
 *
 * Refreshes are strictly single-file (see [running]). Overlapping runs publish
 * progressive frames into the same cache key, so a slower run's thin early frame could land
 * *after* a faster run's complete one.
 */
class RefreshWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    /**
     * Always finishes successfully, even when the fetch came back empty — the failure is
     * logged and the widget says so, but WorkManager is told the run is over.
     *
     * [Result.retry] is actively harmful here. A retrying unique work stays ENQUEUED for
     * the whole of its backoff (30s, doubling towards hours), and every refresh trigger
     * goes through [ForecastWidgetProvider.enqueueRefresh], which uses KEEP — so while that
     * backoff ran, each 10-minute tick was silently dropped instead of retrying. One
     * transient DNS failure could therefore strand a widget with no cached snapshot on
     * "fetching weather…" for hours. The tick is the retry mechanism (re-armed at the top
     * of [refresh] on every run); reaching a terminal state is what lets the next one in.
     */
    override suspend fun doWork(): Result = try {
        running.withLock { refresh() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "refresh failed; next tick will retry", e)
        ForecastWidgetProvider.refreshDone(applicationContext)
        Result.success()
    }

    private suspend fun refresh(): Result {
        val context = applicationContext
        ForecastWidgetProvider.scheduleTick(context)
        val requested = inputData.getString(KEY_LOCATION)?.let { Locations.byId(context, it) }
        val targets = (ForecastWidgetProvider.boundLocations(context) + listOfNotNull(requested))
            .distinctBy { it.id }
        // One location at a time: each already fans out to every source in parallel, and a
        // failure in one must not cost the others their refresh.
        targets.forEach { loc ->
            try {
                refreshLocation(context, loc)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "refresh failed for one location; next tick will retry", e)
                ForecastWidgetProvider.renderAll(context, refreshing = false, locationId = loc.id)
            }
        }
        return Result.success()   // see [doWork] — never retry(), the tick drives retries
    }

    private suspend fun refreshLocation(context: Context, loc: SavedLocation) {
        // loadResolved (not load): for the Current location this is where the phone's fix is
        // picked up, so the widget follows you without any separate location plumbing.
        val cfg = AppConfig.loadResolved(context, loc)
        // Render progressively: paint as soon as 3+ sources answer, then redraw on every
        // later source/forecast arrival (each call updates the widget's "N/X sources" count).
        val hours = ForecastWidgetProvider.hoursToFetch(context, loc.id)
        val result = WeatherRepository.fetchProgressive(cfg, ResponseCache(context), hours) { partial ->
            publish(context, cfg, partial, final = false)
        }
        // A final paint covers the case where no progressive frame ever published (e.g. the
        // soft deadline passed with exactly 3 sources and they all failed). publish() applies
        // the same empty-data guard, so a dead refresh never clobbers the last good snapshot.
        if (!publish(context, cfg, result, final = true)) {
            Log.w(TAG, "refresh returned no data; keeping last cached snapshot; failed=${result.consensus.sourcesFailed}")
            ForecastWidgetProvider.renderAll(context, refreshing = false, locationId = cfg.locationId)
        }
    }

    companion object {
        private const val TAG = "AcWindows"

        /** Input: a location to fetch even though no placed widget shows it yet. */
        const val KEY_LOCATION = "locationId"

        /**
         * Serialises refreshes across the whole process. WorkManager will happily run the
         * one-time chain and the 15-minute periodic backstop at the same time, and both
         * write the same snapshot — so uniqueness at the enqueue site isn't enough on its own.
         */
        private val running = Mutex()

        /**
         * Build a snapshot from a (partial or final) result, cache it, and redraw every
         * widget. Returns false — drawing nothing — when the result carries no usable data
         * (no sources AND no forecast), so the last good snapshot stays on screen.
         *
         * [final] keeps the spinner up across the progressive frames and drops it only on
         * the last one, so "updating…" means the refresh is genuinely still going.
         */
        private fun publish(
            context: Context, cfg: AppConfig, result: WeatherResult, final: Boolean,
        ): Boolean {
            val con = result.consensus
            val fc = result.forecast
            if (con.confidence == Confidence.NONE && fc.points.isEmpty()) return false

            // The hourly feeds are slower than the reading sources, so early frames — and a run
            // whose feeds miss the deadline — arrive with no forecast. The cached series stays
            // instead: it carries its own wall-clock anchor, so "now" is still drawn in the
            // right place, however old the bars are.
            val series = if (fc.points.isEmpty()) WidgetCache.load(context, cfg.locationId) ?: Snapshot()
                else seriesOf(fc, cfg.zone())
            val snapshot = series.copy(
                tempF = con.tempF, dewPointF = con.dewPointF, aqi = con.aqi,
                updatedAtMs = System.currentTimeMillis(),
            )
            WidgetCache.save(context, cfg.locationId, snapshot)
            Log.i(
                TAG,
                "fetch ok=${con.sourcesOk}/${con.sourcesAttempted} failed=${con.sourcesFailed} " +
                    "confidence=${con.confidence} now=${con.tempF} hours=${snapshot.scores.size}",
            )
            ForecastWidgetProvider.renderAll(context, refreshing = !final, locationId = cfg.locationId)
            return true
        }

        private fun seriesOf(fc: Forecast, zone: ZoneId) = Snapshot(
            scores = fc.points.map { it.score },
            times = fc.points.map { it.time },
            worst = fc.points.map { it.breakdown?.limiting()?.ordinal ?: -1 },
            isDay = fc.points.map { it.isDay ?: true },
            precipProb = fc.points.map { it.precipProb ?: 0.0 },
            precipIn = fc.points.map { it.precipIn ?: 0.0 },
            tempSeries = fc.points.map { it.tempF },
            dewSeries = fc.points.map { it.dewPointF },
            aqiSeries = fc.points.map { it.aqi },
            thunderSeries = fc.points.map { it.thunderProb },
            uvSeries = fc.points.map { it.uvIndex },
            cloudSeries = fc.points.map { it.cloudPct },
            firstHourMs = epochMs(fc.points.first().time, zone) ?: 0L,
        )

        /**
         * An hourly row's local time ("2026-08-02T14:00") as an instant. The rows come back
         * in whatever zone the config asked the provider for, which is not necessarily the
         * phone's — so the config's zone, not the default one, is what makes them absolute.
         */
        private fun epochMs(iso: String, zone: ZoneId): Long? = runCatching {
            LocalDateTime.parse(iso.take(16)).atZone(zone).toInstant().toEpochMilli()
        }.getOrNull()
    }
}
