package com.acwindows

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

/** Each provider's response shape and units, down to the °F / mph / inches the app works in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProviderJsonTest {

    private val newYork = ZoneId.of("America/New_York")

    @Test fun openMeteoReadingWithAndWithoutAirQuality() {
        val forecast = JSONObject(
            """{"current":{"temperature_2m":71.2,"relative_humidity_2m":48,"dew_point_2m":50.5,"wind_speed_10m":6.1}}""",
        )
        val r = ProviderJson.openMeteoReading(forecast, JSONObject("""{"current":{"us_aqi":41.6}}"""))
        assertEquals(71.2, r.tempF!!, 0.0)
        assertEquals(50.5, r.dewPointF!!, 0.0)
        assertEquals(42, r.aqi)
        assertNull(ProviderJson.openMeteoReading(forecast, null).aqi)
    }

    @Test fun nwsConvertsCelsiusAndKmhAndKeepsMissingValuesNull() {
        val r = ProviderJson.nwsReading(
            JSONObject(
                """{"properties":{"temperature":{"value":20},"dewpoint":{"value":null},
                    "relativeHumidity":{"value":55},"windSpeed":{"value":10}}}""",
            ),
            Instant.now(),
        )
        assertEquals(68.0, r.tempF!!, 0.001)
        assertNull(r.dewPointF)
        assertEquals(6.21, r.windMph!!, 0.01)
    }

    @Test fun nwsRowsCarryTheRainChanceOnThePhonesClock() {
        val rows = ProviderJson.nwsRows(
            JSONObject(
                """{"properties":{"periods":[
                    {"startTime":"2026-08-02T14:00:00-07:00","probabilityOfPrecipitation":{"value":72}},
                    {"startTime":"garbage","probabilityOfPrecipitation":{"value":10}},
                    {"startTime":"2026-08-02T16:00:00-07:00","probabilityOfPrecipitation":{"value":null}}]}}""",
            ),
            hours = 48, newYork,
        )
        assertEquals(listOf("2026-08-02T17:00", "2026-08-02T19:00"), rows.map { it.time })
        assertEquals(listOf(72.0, null), rows.map { it.precipProb })
    }

    @Test fun metnoDerivesDewPointAndSkipsSixHourBlocks() {
        val json = JSONObject(
            """{"properties":{"timeseries":[
                {"time":"2026-08-02T18:00:00Z","data":{
                    "instant":{"details":{"air_temperature":25,"relative_humidity":50,"wind_speed":2}},
                    "next_1_hours":{"details":{"precipitation_amount":2.54}}}},
                {"time":"2026-08-05T00:00:00Z","data":{
                    "instant":{"details":{"air_temperature":20}},
                    "next_6_hours":{"details":{"precipitation_amount":9}}}}]}}""",
        )
        val r = ProviderJson.metnoReading(json)
        assertEquals(77.0, r.tempF!!, 0.001)
        assertEquals(56.9, r.dewPointF!!, 0.1)   // 13.9 °C
        assertEquals(4.47, r.windMph!!, 0.01)
        val row = ProviderJson.metnoRows(json, hours = 48, newYork).single()
        assertEquals("2026-08-02T14:00", row.time)
        assertEquals(0.1, row.precipIn!!, 0.0001)
    }

    @Test fun metnoWithNoHoursIsAFailedSource() {
        assertThrows(NoDataException::class.java) {
            ProviderJson.metnoReading(JSONObject("""{"properties":{"timeseries":[]}}"""))
        }
    }

    @Test fun tomorrowIoRowsVoteOnRainAndThunder() {
        val row = ProviderJson.tomorrowIoRows(
            JSONObject(
                """{"timelines":{"hourly":[{"time":"2026-08-02T18:00:00Z","values":
                    {"precipitationProbability":40,"rainIntensity":0.12,"thunderstormProbability":65}}]}}""",
            ),
            newYork,
        ).single()
        assertEquals(ForecastRow("2026-08-02T14:00", precipProb = 40.0, precipIn = 0.12, thunderProb = 65.0), row)
    }

    @Test fun pirateWeatherHumidityIsAFraction() {
        val r = ProviderJson.pirateWeatherReading(JSONObject("""{"currently":{"temperature":70,"humidity":0.45}}"""))
        assertEquals(45.0, r.humidityPct!!, 0.001)
    }

    @Test fun airNowTakesTheWorstPollutantAndFailsWithNone() {
        val body = """[{"parameterName":"PM2.5","nowcastAQI":40},{"parameterName":"OZONE","nowcastAQI":112},
            {"parameterName":"PM10","nowcastAQI":null}]"""
        assertEquals(112, ProviderJson.airNowReading(body).aqi)
        assertThrows(NoDataException::class.java) { ProviderJson.airNowReading("""[{"nowcastAQI":-1}]""") }
        assertThrows(NoDataException::class.java) {
            ProviderJson.airNowReading("""{"WebServiceError":[{"Message":"No observations within 50 miles"}]}""")
        }
    }

    private fun epoch(iso: String) = Instant.parse(iso).epochSecond

    @Test fun openMeteoRowsJoinAqiByHourAndLeaveMissingColumnsNull() {
        val two = epoch("2026-08-02T18:00:00Z")
        val three = epoch("2026-08-02T19:00:00Z")
        val aqi = ProviderJson.openMeteoAqiByHour(
            JSONObject("""{"hourly":{"time":[$two,$three],"us_aqi":[55,null]}}"""), newYork,
        )
        val rows = ProviderJson.openMeteoRows(
            JSONObject(
                """{"time":[$two,${two + 45 * 60},$three],
                    "temperature_2m":[80,79,null],"is_day":[1,1,0],"weather_code":[3,3,95]}""",
            ),
            aqi, newYork,
        )
        assertEquals(listOf("2026-08-02T14:00", "2026-08-02T14:45", "2026-08-02T15:00"), rows.map { it.time })
        assertEquals(listOf(55, 55, null), rows.map { it.aqi })
        assertEquals(listOf(80.0, 79.0, null), rows.map { it.tempF })
        assertEquals(listOf(true, true, false), rows.map { it.isDay })
        assertNull(rows[0].precipProb)
    }

    @Test fun openMeteoRowsStayOnTheWallClockAcrossAClockChange() {
        val times = listOf("2026-10-31T16:00:00Z", "2026-11-01T17:00:00Z").map(::epoch)
        val rows = ProviderJson.openMeteoRows(JSONObject("""{"time":$times}"""), emptyMap(), newYork)
        assertEquals(listOf("2026-10-31T12:00", "2026-11-01T12:00"), rows.map { it.time })
    }

    @Test fun aStationThatStoppedReportingIsAFailedSource() {
        val obs = JSONObject(
            """{"properties":{"timestamp":"2026-08-02T12:00:00+00:00","temperature":{"value":20}}}""",
        )
        assertEquals(68.0, ProviderJson.nwsReading(obs, Instant.parse("2026-08-02T14:30:00Z")).tempF!!, 0.001)
        assertThrows(NoDataException::class.java) {
            ProviderJson.nwsReading(obs, Instant.parse("2026-08-02T17:00:00Z"))
        }
    }
}
