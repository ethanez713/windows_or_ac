package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Test

/** A row is not always an hour wide: point counts and closing labels have to follow the step. */
class ResolutionTest {

    private val c = Comfort()

    /** One Open-Meteo-shaped row (same shape ForecastBuilderTest uses for hourly rows). */
    private fun row(time: String, temp: Double, dew: Double = 50.0, aqi: Int = 20, pop: Double = 0.0) =
        mapOf<String, Any?>(
            "time" to time, "tempF" to temp, "dewPointF" to dew,
            "aqi" to aqi, "precipProb" to pop,
        )

    /** ISO time for row [index] of a series stepping by [stepMinutes], starting at midnight. */
    private fun rowTime(index: Int, stepMinutes: Int): String {
        val totalMin = index * stepMinutes
        val hh = (totalMin / 60).toString().padStart(2, '0')
        val mm = (totalMin % 60).toString().padStart(2, '0')
        return "2026-06-15T$hh:$mm"
    }

    @Test fun buildAtFifteenMinuteResolutionIsOnePointPerRow() {
        val rows = (0 until 10).map { row(rowTime(it, 15), 70.0) }
        val fc = ForecastBuilder.build(rows, emptyList(), c, stepMinutes = 15)
        assertEquals(15, fc.stepMinutes)
        assertEquals(rows.size, fc.points.size)
    }

    @Test fun fmtRowEndAddsTheStepNotAFixedHour() {
        assertEquals("6:15 AM", ForecastBuilder.fmtRowEnd("2026-08-07T06:00", 15))
        assertEquals("7:00 AM", ForecastBuilder.fmtRowEnd("2026-08-07T06:45", 15))
        assertEquals("12:00 AM", ForecastBuilder.fmtRowEnd("2026-08-07T23:45", 15))   // wraps past midnight
        assertEquals("7 AM", ForecastBuilder.fmtRowEnd("2026-08-07T06:00", 60))
    }
}
