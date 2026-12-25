package com.acwindows

import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

class HttpStatusException(val code: Int) : RuntimeException("HTTP $code")

/**
 * The provider requests for one location, each a blocking HTTP GET through [cache]. A failed
 * reading comes back with ok=false and a failed feed as an empty list, so one dead source
 * can't take down the others.
 *
 * Keyless: Open-Meteo (model; supplies AQI and the forecast that drives the score), NWS (US
 * measured observations) and MET Norway (an independent global model). Optional, each tried
 * only when the user has pasted its key (see [SecretsStore]): Tomorrow.io, Pirate Weather and
 * EPA AirNow.
 */
class WeatherSources(private val cfg: AppConfig, private val cache: ResponseCache) {

    private val zone = cfg.zone()

    /**
     * Unix times because Open-Meteo labels local ones with a single UTC offset for the whole
     * response, which puts every row past a clock change an hour out. The zone still decides
     * where a day starts.
     */
    private val openMeteoTime = "&timeformat=unixtime&timezone=${encode(zone.id)}"

    /** One fetch per configured source, to run in parallel. */
    fun readings(): List<() -> SourceReading> = listOfNotNull(
        ::openMeteo, ::nws, ::metno,
        cfg.secrets.tomorrowIo?.let { key -> { tomorrowIo(key) } },
        cfg.secrets.pirateWeather?.let { key -> { pirateWeather(key) } },
        cfg.secrets.airNow?.let { key -> { airNow(key) } },
    )

    private fun openMeteo() = reading("open-meteo") {
        val forecast = getJson(
            openMeteoUrl(
                "&current=temperature_2m,relative_humidity_2m,dew_point_2m,wind_speed_10m" +
                    "&temperature_unit=fahrenheit&wind_speed_unit=mph",
            ),
        )
        ProviderJson.openMeteoReading(forecast, runCatching { getJson(airQualityUrl("&current=us_aqi")) }.getOrNull())
    }

    private fun nws() = reading("nws") {
        val stationsUrl = nwsPoint().getString("observationStations")
        val stations = getJson(stationsUrl, ResponseCache.PLACE_MS).getJSONArray("features")
        if (stations.length() == 0) throw NoDataException("no stations near this location")
        val id = stations.getJSONObject(0).getJSONObject("properties").getString("stationIdentifier")
        ProviderJson.nwsReading(getJson("https://api.weather.gov/stations/$id/observations/latest"), Instant.now())
    }

    private fun metno() = reading("metno") { ProviderJson.metnoReading(getJson(metnoUrl())) }

    private fun tomorrowIo(key: String) = reading("tomorrowio") {
        ProviderJson.tomorrowIoReading(
            getJson(tomorrowIoUrl("realtime", "&units=imperial", key), ResponseCache.TOMORROW_REALTIME_MS),
        )
    }

    private fun pirateWeather(key: String) = reading("pirateweather") {
        ProviderJson.pirateWeatherReading(
            getJson(
                "https://api.pirateweather.net/forecast/${encode(key)}/${cfg.lat},${cfg.lon}" +
                    "?units=us&exclude=minutely,hourly,daily,alerts",
            ),
        )
    }

    private fun airNow(key: String) = reading("airnow") {
        ProviderJson.airNowReading(
            get(
                "https://www.airnowapi.org/aq/observation/current/ziplatlong/?format=application/json" +
                    "&latitude=${cfg.lat}&longitude=${cfg.lon}&API_KEY=${encode(key)}",
            ),
        )
    }

    /** The next [hours] hours, from now. */
    fun openMeteoHours(hours: Int) = openMeteoHourly("&forecast_hours=$hours", "&forecast_hours=$hours")

    /** Whole calendar days. AQI is only forecast ~5 days out; the hours past it stay null. */
    fun openMeteoDays(days: Int) = openMeteoHourly("&forecast_days=$days", "&forecast_days=${minOf(days, 5)}")

    private fun openMeteoHourly(range: String, aqiRange: String) = feed("open-meteo hourly") {
        val block = getJson(openMeteoUrl("&hourly=$OPEN_METEO_FIELDS$range$OPEN_METEO_UNITS")).getJSONObject("hourly")
        ProviderJson.openMeteoRows(block, aqiByHour(aqiRange), zone)
    }

    /**
     * 15-minute rows for the next [hours] hours, starting at the current quarter-hour. Unlike
     * the hourly feed, `precipIn` is the amount in that 15-minute step, not an hourly rate.
     *
     * AQI asks for two hours of slack: its rows start at the top of the current hour, so an
     * exact request runs out before the last quarter-hours and leaves them unscored for air.
     */
    fun openMeteoQuarterHours(hours: Int) = feed("open-meteo 15-minute") {
        val range = "&forecast_minutely_15=${hours * 4}"
        val block = getJson(openMeteoUrl("&minutely_15=$OPEN_METEO_FIELDS$range$OPEN_METEO_UNITS"))
            .getJSONObject("minutely_15")
        ProviderJson.openMeteoRows(block, aqiByHour("&forecast_hours=${hours + 2}"), zone)
    }

    /** Air quality is optional: without it the AQI factor simply doesn't limit the score. */
    private fun aqiByHour(range: String): Map<String, Int> = try {
        ProviderJson.openMeteoAqiByHour(getJson(airQualityUrl("&hourly=us_aqi$range")), zone)
    } catch (e: Exception) {
        logFailure("open-meteo air quality", e)
        emptyMap()
    }

    /**
     * A second Open-Meteo call pinned to ECMWF, as an extra rain vote. Open-Meteo derives
     * precipitation_probability from the GFS ensemble for every US model it serves, so naming
     * ECMWF is the only way to get a second opinion out of this API.
     */
    fun ecmwfRain(range: String) = feed("ecmwf rain") {
        val block = getJson(
            openMeteoUrl(
                "&hourly=precipitation_probability,precipitation$range&models=ecmwf_ifs025&precipitation_unit=inch",
            ),
        ).getJSONObject("hourly")
        ProviderJson.openMeteoRows(block, emptyMap(), zone)
    }

    fun nwsRain(hours: Int) = feed("nws hourly") {
        ProviderJson.nwsRows(getJson(nwsPoint().getString("forecastHourly")), hours, zone)
    }

    fun metnoRain(hours: Int) = feed("metno hourly") { ProviderJson.metnoRows(getJson(metnoUrl()), hours, zone) }

    /** Null without a key. */
    fun tomorrowIoRain(): (() -> List<ForecastRow>)? = cfg.secrets.tomorrowIo?.let { key ->
        {
            feed("tomorrowio hourly") {
                val url = tomorrowIoUrl("forecast", "&timesteps=1h&units=imperial", key)
                ProviderJson.tomorrowIoRows(getJson(url, ResponseCache.TOMORROW_HOURLY_MS), zone)
            }
        }
    }

    private fun openMeteoUrl(query: String) =
        "https://api.open-meteo.com/v1/forecast?latitude=${cfg.lat}&longitude=${cfg.lon}" +
            "$query$openMeteoTime"

    private fun airQualityUrl(query: String) =
        "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=${cfg.lat}&longitude=${cfg.lon}" +
            "$query$openMeteoTime"

    private fun metnoUrl() =
        "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=${cfg.lat}&lon=${cfg.lon}"

    private fun tomorrowIoUrl(endpoint: String, query: String, key: String) =
        "https://api.tomorrow.io/v4/weather/$endpoint?location=${cfg.lat},${cfg.lon}$query&apikey=${encode(key)}"

    private fun nwsPoint(): JSONObject =
        getJson("https://api.weather.gov/points/${cfg.lat},${cfg.lon}", ResponseCache.PLACE_MS)
            .getJSONObject("properties")

    private fun reading(source: String, fetch: () -> SourceReading): SourceReading = try {
        fetch()
    } catch (e: Exception) {
        SourceReading(source = source, ok = false, error = e.message)
    }

    private fun feed(name: String, fetch: () -> List<ForecastRow>): List<ForecastRow> = try {
        fetch()
    } catch (e: Exception) {
        logFailure(name, e)
        emptyList()
    }

    /** The class, not the message: some request URLs carry an API key. */
    private fun logFailure(what: String, e: Exception) =
        Log.w(TAG, "$what failed: ${if (e is HttpStatusException) e.message else e.javaClass.simpleName}")

    private fun getJson(url: String, maxAgeMs: Long = ResponseCache.FRESH_MS) = JSONObject(get(url, maxAgeMs))

    private fun get(url: String, maxAgeMs: Long = ResponseCache.FRESH_MS): String =
        cache.get(url, maxAgeMs) { httpGet(url) }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
        }
        try {
            if (conn.responseCode !in 200..299) throw HttpStatusException(conn.responseCode)
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private companion object {
        const val TAG = "AcWindows"

        /** weather.gov and met.no ask for a contact here, so they can write before they block. */
        const val USER_AGENT = "ac-windows/0.1 (https://github.com/ethanez713/windows_or_ac)"
        const val TIMEOUT_MS = 15_000
        const val OPEN_METEO_FIELDS = "temperature_2m,dew_point_2m,precipitation_probability,precipitation," +
            "weather_code,cloud_cover,uv_index,is_day"
        const val OPEN_METEO_UNITS = "&temperature_unit=fahrenheit&precipitation_unit=inch"

        fun encode(s: String): String = URLEncoder.encode(s, "UTF-8")
    }
}
