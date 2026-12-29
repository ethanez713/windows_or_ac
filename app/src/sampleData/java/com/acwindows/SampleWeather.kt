package com.acwindows

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** Invented weather for invented places: README pictures, the picker preview and the sample build. */
internal object SampleWeather {
    private class Shape(
        val low: Double, val high: Double, val dewLow: Double, val dewHigh: Double, val aqiLow: Int, val aqiHigh: Int,
        val cloud: Double, val uv: Double, val rain: (Int) -> Double = { 3.0 }, val storm: Boolean = false, val codes: Pair<Int, Int> = 0 to 0,
    )

    private fun shower(from: Int, to: Int, peak: Double): (Int) -> Double = { h ->
        if (h in from..to) peak - abs(h - (from + to) / 2.0) * 6 else 6.0
    }

    private val shapes = listOf(
        Shape(58.0, 83.0, 52.0, 57.0, 34, 52, 10.0, 8.0, { if (it > 21) 18.0 else 4.0 }),
        Shape(61.0, 86.0, 56.0, 62.0, 38, 58, 15.0, 8.4),
        Shape(64.0, 84.0, 60.0, 67.0, 36, 49, 60.0, 5.0, shower(14, 20, 82.0), storm = true, codes = 2 to 95),
        Shape(59.0, 75.0, 50.0, 56.0, 22, 36, 30.0, 7.6, codes = 2 to 0),
        Shape(57.0, 72.0, 47.0, 51.0, 18, 30, 12.0, 8.5),
        Shape(57.0, 78.0, 49.0, 54.0, 24, 41, 20.0, 8.3),
        Shape(62.0, 81.0, 57.0, 61.0, 30, 47, 45.0, 6.8, shower(16, 21, 48.0), codes = 2 to 61),
        Shape(66.0, 79.0, 62.0, 68.0, 24, 33, 88.0, 2.4, shower(3, 15, 92.0), codes = 61 to 3),
        Shape(63.0, 80.0, 57.0, 60.0, 21, 35, 50.0, 6.0, shower(4, 8, 40.0), codes = 3 to 0),
        Shape(60.0, 82.0, 53.0, 58.0, 28, 55, 18.0, 8.2),
        Shape(65.0, 88.0, 58.0, 64.0, 44, 122, 8.0, 8.8),
        Shape(68.0, 94.0, 62.0, 69.0, 52, 164, 35.0, 8.4, shower(17, 22, 74.0), storm = true, codes = 2 to 95),
        Shape(38.0, 52.0, 30.0, 36.0, 20, 34, 25.0, 4.0, codes = 2 to 0),
        Shape(27.0, 36.0, 20.0, 28.0, 17, 29, 80.0, 2.0, shower(8, 14, 66.0), codes = 73 to 3),
    )

    private fun point(time: LocalDateTime, s: Shape, stepMinutes: Int): ForecastPoint {
        val h = time.hour + time.minute / 60.0
        val swell = (sin((h - 9) / 24 * 2 * PI) + 1) / 2
        val climb = when {
            h < 5 -> 0.18 - h * 0.036
            h < 15 -> (1 - cos((h - 5) / 10 * PI)) / 2
            else -> 1 - (h - 15) / 9 * 0.72
        }
        val temp = s.low + (s.high - s.low) * climb
        val dew = s.dewLow + (s.dewHigh - s.dewLow) * (0.5 + 0.5 * sin((h - 4) / 24 * 2 * PI))
        val aqi = (s.aqiLow + (s.aqiHigh - s.aqiLow) * swell).roundToInt()
        val rain = s.rain(time.hour)
        val breakdown = Score.windowScoreBreakdown(Comfort(), temp, dew, aqi, rain)
        return ForecastPoint(
            time = time.toString().take(16), score = breakdown.score, tempF = temp, dewPointF = dew, aqi = aqi,
            precipProb = rain, precipIn = if (rain > 30) rain / 400 * stepMinutes / 60 else 0.0,
            thunderProb = if (s.storm && rain > 70) 65.0 else 0.0,
            weatherCode = if (time.hour < 15) s.codes.first else s.codes.second,
            isDay = h in 5.6..20.6, uvIndex = max(0.0, sin((h - 6) / 14 * PI)) * s.uv,
            cloudPct = s.cloud + time.hour % 5 * 3, breakdown = breakdown,
        )
    }

    fun forecast(from: LocalDate = LocalDate.now(), days: Int = 14): Forecast = Forecast(
        (0 until days).flatMap { d -> (0..23).map { point(from.plusDays(d.toLong()).atTime(it, 0), shapes[d % shapes.size], 60) } },
    )

    private fun nearTerm(now: LocalDateTime): Forecast {
        val first = now.withMinute(now.minute / 15 * 15).withSecond(0).withNano(0)
        return Forecast(
            (0 until 96).map { first.plusMinutes(it * 15L) }.map { point(it, shapes[if (it.toLocalDate() == now.toLocalDate()) 0 else 1], 15) }, 15,
        )
    }

    fun readings(nowMs: Long = System.currentTimeMillis()): List<SourceReading> {
        fun ago(minutes: Int) = nowMs - minutes * 60_000L
        return listOf(
            SourceReading("open-meteo", 74.1, 55.8, 53.0, 6.0, 38, ago(2)),
            SourceReading("nws", 72.9, 55.0, 54.0, 5.0, null, ago(17)),
            SourceReading("metno", 73.6, 56.1, 55.0, 7.0, null, ago(2)),
            SourceReading("tomorrowio", 74.8, 56.7, 54.0, 6.0, 41, ago(2)),
            SourceReading("pirateweather", 73.2, 55.4, 53.0, 6.0, null, ago(3)),
            SourceReading("airnow", aqi = 37),
        )
    }

    fun state(readings: List<SourceReading> = readings(), forecast: Forecast = forecast(), now: LocalDateTime = LocalDateTime.now()) =
        AppState(consensusOf(readings, emptyMap(), 6), forecast, readings, nearTerm(now))

    fun snapshot(now: LocalDateTime = LocalDateTime.now()): Snapshot {
        val start = now.withMinute(0).withSecond(0).withNano(0)
        val points = forecast(now.toLocalDate(), 6).points.filter { it.time >= start.toString().take(16) }
        val firstMs = start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return Snapshot(
            tempF = points.first().tempF, dewPointF = points.first().dewPointF, aqi = points.first().aqi,
            scores = points.map { it.score }, times = points.map { it.time },
            isDay = points.map { it.isDay == true }, precipProb = points.map { it.precipProb ?: 0.0 }, precipIn = points.map { it.precipIn ?: 0.0 },
            tempSeries = points.map { it.tempF }, dewSeries = points.map { it.dewPointF }, aqiSeries = points.map { it.aqi },
            thunderSeries = points.map { it.thunderProb }, uvSeries = points.map { it.uvIndex }, cloudSeries = points.map { it.cloudPct },
            updatedAtMs = now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), firstHourMs = firstMs,
        )
    }

    val here = SavedLocation(Locations.CURRENT_ID, LocationKind.CURRENT, 10.0, 20.0, "Riverton")
    val places = listOf(
        here,
        SavedLocation("home", LocationKind.FIXED, 10.1, 20.1, "Riverton, MD", "Home"),
        SavedLocation("lake", LocationKind.FIXED, 10.2, 20.2, "Deep Creek, MD", "Lake"),
        SavedLocation("office", LocationKind.FIXED, 10.3, 20.3, "Fairview, VA", "Office"),
        SavedLocation("parents", LocationKind.FIXED, 10.4, 20.4, "Glenwood, OH", "Parents"),
    )
    val portland = SavedLocation("portland", LocationKind.FIXED, 10.5, 20.5, "Portland, ME")

    /** An evening, so today has a past and a present. */
    val evening: LocalTime = LocalTime.of(19, 10)
}
