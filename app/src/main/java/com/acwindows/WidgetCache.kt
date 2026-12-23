package com.acwindows

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything needed to re-draw the widget without touching the network. Persisted
 * so the widget renders instantly from cache on every load and only hits the
 * network when the cache is missing or older than [TTL_MS] (10 min).
 */
data class Snapshot(
    val tempF: Double? = null,
    val dewPointF: Double? = null,
    val aqi: Int? = null,
    val scores: List<Double> = emptyList(),
    val times: List<String> = emptyList(),
    /** Per hour, the [Factor] ordinal holding the score down; -1 for none. */
    val worst: List<Int> = emptyList(),
    val isDay: List<Boolean> = emptyList(),
    val precipProb: List<Double> = emptyList(),   // % chance; 0 when no source supplied it
    val precipIn: List<Double> = emptyList(),     // inches that hour; 0 when unknown
    /**
     * Per-hour temperature / dew point in °F for the graph's optional overlay lines.
     * Nullable per hour (and empty for a snapshot cached before these existed), because 0
     * is a real reading here — the graph has to break the line at a gap, not plot it at 0.
     */
    val tempSeries: List<Double?> = emptyList(),
    val dewSeries: List<Double?> = emptyList(),
    /**
     * Per-hour AQI for the forecast panel's air-quality strip. Optional, same reasoning as
     * [tempSeries]/[dewSeries] — empty for a snapshot cached before it existed, and the
     * layers that need it degrade rather than crash.
     */
    val aqiSeries: List<Int?> = emptyList(),
    /** Per-hour thunderstorm chance, %, for the forecast widget's storm treatment. */
    val thunderSeries: List<Double?> = emptyList(),
    /** Per-hour UV index and total cloud cover (%), for the forecast panel's opt-in strips. */
    val uvSeries: List<Double?> = emptyList(),
    val cloudSeries: List<Double?> = emptyList(),
    /** When the readings in this snapshot were fetched. */
    val updatedAtMs: Long = 0L,
    /**
     * Wall-clock time of the FIRST graph bar. The hourly series is a fixed set of absolute
     * clock hours, so without this anchor there is no way to tell where "now" falls once
     * the snapshot ages — bar 0 stops being now the moment a refresh is late, which is how
     * the graph and the text ended up describing different times. 0 = unknown (a snapshot
     * cached by an older build); the widget then falls back to labelling bar 0 "now".
     */
    val firstHourMs: Long = 0L,
) {
    /** How far past the readings' fetch time we are, in ms. */
    fun ageMs(nowMs: Long = System.currentTimeMillis()): Long = nowMs - updatedAtMs
}

/**
 * Where the current moment falls in an hourly series whose first bar starts at
 * [firstHourMs], as a fractional bar index (1.5 = halfway through the second bar).
 * Null when the anchor is unknown, and may fall outside 0..n when the series has aged
 * out — callers decide whether to clamp or to flag it.
 */
fun nowBarPos(firstHourMs: Long, nowMs: Long = System.currentTimeMillis()): Double? =
    if (firstHourMs <= 0L) null else (nowMs - firstHourMs) / 3_600_000.0

object WidgetCache {

    /** Matches the widget's 10-minute auto-refresh tick (see ForecastWidgetProvider). */
    const val TTL_MS = 10 * 60 * 1000L

    private const val PREFS = "ac_windows"
    private const val KEY_PREFIX = "snapshot_"

    /** The single-location key; [Locations] moves it under [keyFor] on first read. */
    const val LEGACY_KEY = "snapshot"

    /** One snapshot per saved location, so each widget draws the place it is bound to. */
    fun keyFor(locationId: String) = KEY_PREFIX + locationId

    /** A double series that may have holes — a missing hour is written as JSON null. */
    private fun nullableArray(xs: List<Double?>): JSONArray =
        JSONArray().apply { xs.forEach { put(it ?: JSONObject.NULL) } }

    /** Same idea as [nullableArray] but for an int series (AQI, weather code). */
    private fun nullableIntArray(xs: List<Int?>): JSONArray =
        JSONArray().apply { xs.forEach { put(it ?: JSONObject.NULL) } }

    fun save(context: Context, locationId: String, s: Snapshot) {
        val o = JSONObject()
            .put("tempF", s.tempF ?: JSONObject.NULL)
            .put("dewPointF", s.dewPointF ?: JSONObject.NULL)
            .put("aqi", s.aqi ?: JSONObject.NULL)
            .put("scores", JSONArray(s.scores))
            .put("times", JSONArray(s.times))
            .put("worst", JSONArray(s.worst))
            .put("isDay", JSONArray(s.isDay))
            .put("precipProb", JSONArray(s.precipProb))
            .put("precipIn", JSONArray(s.precipIn))
            .put("tempSeries", nullableArray(s.tempSeries))
            .put("dewSeries", nullableArray(s.dewSeries))
            .put("aqiSeries", nullableIntArray(s.aqiSeries))
            .put("thunderSeries", nullableArray(s.thunderSeries))
            .put("uvSeries", nullableArray(s.uvSeries))
            .put("cloudSeries", nullableArray(s.cloudSeries))
            .put("updatedAtMs", s.updatedAtMs)
            .put("firstHourMs", s.firstHourMs)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(keyFor(locationId), o.toString()).apply()
    }

    fun load(context: Context, locationId: String): Snapshot? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(keyFor(locationId), null)
            ?: return null
        return try {
            val o = JSONObject(raw)
            fun dbl(k: String) = if (o.isNull(k)) null else o.getDouble(k)
            fun strList(k: String) = o.getJSONArray(k).let { a -> (0 until a.length()).map { a.getString(it) } }
            fun dblList(k: String) = o.getJSONArray(k).let { a -> (0 until a.length()).map { a.getDouble(it) } }
            // Optional (added after the first release): a snapshot cached by an older
            // build simply has no rain series, and the graph draws no rain line.
            fun optDblList(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optDouble(it, 0.0) } } ?: emptyList()
            fun optNullableDblList(k: String) = o.optJSONArray(k)?.let { a ->
                (0 until a.length()).map { if (a.isNull(it)) null else a.optDouble(it).takeIf { v -> !v.isNaN() } }
            } ?: emptyList()
            // Same pattern for an optional nullable-int series (AQI, weather code).
            fun optNullableIntList(k: String) = o.optJSONArray(k)?.let { a ->
                (0 until a.length()).map { if (a.isNull(it)) null else a.optInt(it) }
            } ?: emptyList()
            fun intList(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getInt(it) } } ?: emptyList()
            fun boolList(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getBoolean(it) } } ?: emptyList()
            Snapshot(
                tempF = dbl("tempF"),
                dewPointF = dbl("dewPointF"),
                aqi = if (o.isNull("aqi")) null else o.getInt("aqi"),
                scores = dblList("scores"),
                times = strList("times"),
                worst = intList("worst"),
                isDay = boolList("isDay"),
                precipProb = optDblList("precipProb"),
                precipIn = optDblList("precipIn"),
                tempSeries = optNullableDblList("tempSeries"),
                dewSeries = optNullableDblList("dewSeries"),
                aqiSeries = optNullableIntList("aqiSeries"),
                thunderSeries = optNullableDblList("thunderSeries"),
                uvSeries = optNullableDblList("uvSeries"),
                cloudSeries = optNullableDblList("cloudSeries"),
                updatedAtMs = o.getLong("updatedAtMs"),
                firstHourMs = o.optLong("firstHourMs", 0L),
            )
        } catch (e: Exception) {
            null
        }
    }

    fun clear(context: Context, locationId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(keyFor(locationId)).apply()
    }

    /** Drop every location's snapshot so the next render refetches (e.g. after a settings change). */
    fun clearAll(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val e = p.edit()
        p.all.keys.filter { it.startsWith(KEY_PREFIX) }.forEach { e.remove(it) }
        e.apply()
    }
}
