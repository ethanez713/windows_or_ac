package com.acwindows

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.ln
import kotlin.math.roundToInt

/** Turns each provider's JSON into [SourceReading]s and [ForecastRow]s. No I/O. */
internal object ProviderJson {

    private const val MM_PER_INCH = 25.4
    private const val MPH_PER_KMH = 0.621371
    private const val MPH_PER_MPS = 2.236936

    // ---- Open-Meteo

    fun openMeteoReading(forecast: JSONObject, airQuality: JSONObject?): SourceReading {
        val cur = forecast.getJSONObject("current")
        return SourceReading(
            source = "open-meteo",
            tempF = cur.dbl("temperature_2m"),
            humidityPct = cur.dbl("relative_humidity_2m"),
            dewPointF = cur.dbl("dew_point_2m"),
            windMph = cur.dbl("wind_speed_10m"),
            aqi = airQuality?.optJSONObject("current")?.dbl("us_aqi")?.roundToInt(),
            readAtMs = unixMs(cur),
        )
    }

    /**
     * An `hourly` or `minutely_15` block, one row per step. AQI comes from a separate endpoint
     * that is only ever hourly, so every row takes the value of the hour containing it.
     */
    fun openMeteoRows(block: JSONObject, aqiByHour: Map<String, Int>, zone: ZoneId): List<ForecastRow> {
        val times = block.getJSONArray("time")
        fun column(name: String): (Int) -> Double? = block.optJSONArray(name).let { a -> { i -> a?.dbl(i) } }
        val temp = column("temperature_2m")
        val dew = column("dew_point_2m")
        val pop = column("precipitation_probability")
        val precip = column("precipitation")
        val code = column("weather_code")
        val isDay = column("is_day")
        val cloud = column("cloud_cover")
        val uv = column("uv_index")
        return (0 until times.length()).map { i ->
            val start = Instant.ofEpochSecond(times.getLong(i))
            ForecastRow(
                time = start.atZone(zone).format(LOCAL_MINUTE),
                tempF = temp(i), dewPointF = dew(i), aqi = aqiByHour[hourKey(start, zone)],
                precipProb = pop(i), precipIn = precip(i), weatherCode = code(i)?.roundToInt(),
                isDay = isDay(i)?.let { it >= 0.5 }, uvIndex = uv(i), cloudPct = cloud(i),
            )
        }
    }

    /** `us_aqi` by [hourKey]. */
    fun openMeteoAqiByHour(airQuality: JSONObject, zone: ZoneId): Map<String, Int> {
        val hourly = airQuality.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val aqi = hourly.getJSONArray("us_aqi")
        return (0 until times.length()).mapNotNull { i ->
            aqi.dbl(i)?.let { hourKey(Instant.ofEpochSecond(times.getLong(i)), zone) to it.roundToInt() }
        }.toMap()
    }

    // ---- US National Weather Service

    /** Stations report hourly and publish late, so "latest" is often two hours old; past three it is a dead station. */
    private val NWS_MAX_AGE = Duration.ofHours(3)

    fun nwsReading(observation: JSONObject, now: Instant): SourceReading {
        val p = observation.getJSONObject("properties")
        val age = runCatching { Duration.between(OffsetDateTime.parse(p.optString("timestamp")).toInstant(), now) }.getOrNull()
        if (age != null && age > NWS_MAX_AGE) throw NoDataException("latest observation is ${age.toHours()} h old")
        return SourceReading(
            source = "nws",
            tempF = cToF(p.quantity("temperature")),
            dewPointF = cToF(p.quantity("dewpoint")),
            humidityPct = p.quantity("relativeHumidity"),
            windMph = p.quantity("windSpeed")?.let { it * MPH_PER_KMH },
            readAtMs = isoMs(p.optString("timestamp")),
        )
    }

    fun nwsRows(forecast: JSONObject, hours: Int, zone: ZoneId): List<ForecastRow> =
        forecast.getJSONObject("properties").getJSONArray("periods").objects().take(hours).mapNotNull { p ->
            // startTime carries the LOCATION's offset; dropping it would label the row in
            // the location's clock instead of the phone's.
            val time = offsetHourKey(p.optString("startTime"), zone) ?: return@mapNotNull null
            ForecastRow(time, precipProb = p.quantity("probabilityOfPrecipitation"))
        }

    // ---- MET Norway

    fun metnoReading(forecast: JSONObject): SourceReading {
        val series = forecast.getJSONObject("properties").getJSONArray("timeseries")
        if (series.length() == 0) throw NoDataException("empty timeseries")
        val now = series.getJSONObject(0).getJSONObject("data").getJSONObject("instant").getJSONObject("details")
        val tempC = now.dbl("air_temperature")
        val rh = now.dbl("relative_humidity")
        return SourceReading(
            source = "metno",
            tempF = cToF(tempC),
            humidityPct = rh,
            dewPointF = cToF(dewPointC(tempC, rh)),
            windMph = now.dbl("wind_speed")?.let { it * MPH_PER_MPS },
            readAtMs = isoMs(series.getJSONObject(0).optString("time")),
        )
    }

    /**
     * Rain AMOUNT only: `probability_of_precipitation` is a Nordic-area field and comes back
     * null everywhere else. Past the ~2.5-day hourly horizon a row carries only a
     * `next_6_hours` block; those are skipped rather than smeared across six hours it never
     * forecast.
     */
    fun metnoRows(forecast: JSONObject, hours: Int, zone: ZoneId): List<ForecastRow> =
        forecast.getJSONObject("properties").getJSONArray("timeseries").objects().take(hours).mapNotNull { e ->
            val mm = e.optJSONObject("data")?.optJSONObject("next_1_hours")
                ?.optJSONObject("details")?.dbl("precipitation_amount") ?: return@mapNotNull null
            val time = utcHourKey(e.optString("time"), zone) ?: return@mapNotNull null
            ForecastRow(time, precipIn = mm / MM_PER_INCH)
        }

    // ---- Tomorrow.io

    fun tomorrowIoReading(realtime: JSONObject): SourceReading {
        val v = realtime.getJSONObject("data").getJSONObject("values")
        return SourceReading(
            source = "tomorrowio",
            tempF = v.dbl("temperature"),
            dewPointF = v.dbl("dewPoint"),
            humidityPct = v.dbl("humidity"),
            windMph = v.dbl("windSpeed"),
            aqi = v.dbl("epaIndex")?.roundToInt(),
            readAtMs = isoMs(realtime.getJSONObject("data").optString("time")),
        )
    }

    /**
     * Rain and thunder, the only per-hour thunderstorm probability among the sources. It
     * forecasts for a POINT, so under scattered convection it reads well below NWS's areal
     * chance; "will rain reach this house" is the question that decides the windows, so it
     * votes like any other source.
     *
     * The amount comes from `rainIntensity` (in/hr over a 1-hour step): `rainAccumulation`
     * reports 0 for hours whose own intensity is the highest of the day.
     */
    fun tomorrowIoRows(forecast: JSONObject, zone: ZoneId): List<ForecastRow> =
        forecast.getJSONObject("timelines").getJSONArray("hourly").objects().mapNotNull { row ->
            val time = utcHourKey(row.optString("time"), zone) ?: return@mapNotNull null
            val v = row.optJSONObject("values") ?: return@mapNotNull null
            ForecastRow(
                time,
                precipProb = v.dbl("precipitationProbability"),
                precipIn = v.dbl("rainIntensity"),
                thunderProb = v.dbl("thunderstormProbability"),
            )
        }

    // ---- Pirate Weather

    fun pirateWeatherReading(forecast: JSONObject): SourceReading {
        val cur = forecast.getJSONObject("currently")
        return SourceReading(
            source = "pirateweather",
            tempF = cur.dbl("temperature"),
            dewPointF = cur.dbl("dewPoint"),
            humidityPct = cur.dbl("humidity")?.let { it * 100 },   // API returns 0–1
            windMph = cur.dbl("windSpeed"),
            readAtMs = unixMs(cur),
        )
    }

    // ---- AirNow

    /**
     * One record per pollutant; the overall AQI is the worst of them. With no monitor in range
     * the body is a `WebServiceError` object instead of an array.
     */
    fun airNowReading(body: String): SourceReading {
        val observations = JSONTokener(body).nextValue() as? JSONArray ?: throw NoDataException("no monitor in range")
        val worst = observations.objects().mapNotNull { it.dbl("nowcastAQI")?.roundToInt() }.filter { it >= 0 }.maxOrNull()
            ?: throw NoDataException("no AQI in range")
        return SourceReading(source = "airnow", aqi = worst)
    }

    // ---- times

    private val LOCAL_MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

    /**
     * The key the hourly feeds are joined on: the hour containing [instant], as wall-clock
     * time in [zone]. Truncated to the hour because Open-Meteo labels its rows on whole
     * local hours even in a half-hour-offset zone (+5:30 gives "02:00", not "02:30"), so an
     * exact conversion of another source's UTC hour would land between its rows.
     */
    private fun hourKey(instant: Instant, zone: ZoneId): String =
        instant.atZone(zone).truncatedTo(ChronoUnit.HOURS).format(LOCAL_MINUTE)

    /** [hourKey] of a UTC timestamp ("2026-08-02T14:00:00Z"), or null if unparseable. */
    fun utcHourKey(utcIso: String, zone: ZoneId): String? =
        runCatching { hourKey(Instant.parse(utcIso), zone) }.getOrNull()

    /** [hourKey] of a timestamp carrying its own offset ("2026-08-02T14:00:00-04:00"), as NWS sends. */
    fun offsetHourKey(iso: String, zone: ZoneId): String? =
        runCatching { hourKey(OffsetDateTime.parse(iso).toInstant(), zone) }.getOrNull()

    private fun unixMs(o: JSONObject): Long? = o.optLong("time").takeIf { it > 0 }?.let { it * 1000 }

    private fun isoMs(iso: String): Long? = runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()

    // ---- values

    private fun JSONObject.dbl(key: String): Double? =
        if (isNull(key)) null else optDouble(key).takeUnless { it.isNaN() }

    private fun JSONArray.dbl(i: Int): Double? =
        if (isNull(i)) null else optDouble(i).takeUnless { it.isNaN() }

    /** NWS wraps every number as {"unitCode": …, "value": …}. */
    private fun JSONObject.quantity(key: String): Double? = optJSONObject(key)?.dbl("value")

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

    private fun cToF(c: Double?): Double? = c?.let { it * 9 / 5 + 32 }

    /** Magnus-formula dew point (°C) from temperature (°C) + RH (%). */
    private fun dewPointC(tempC: Double?, rh: Double?): Double? {
        if (tempC == null || rh == null || rh <= 0) return null
        val a = 17.625
        val b = 243.04
        val gamma = ln(rh / 100.0) + a * tempC / (b + tempC)
        return b * gamma / (a - gamma)
    }
}

/** The provider answered, but with nothing usable for this place. */
class NoDataException(message: String) : RuntimeException(message)
