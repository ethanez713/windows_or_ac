package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Test

/** A row is not always an hour wide: point counts and closing labels have to follow the step. */
class ResolutionTest {

    private val c = Comfort()

    /** ISO time for row [index] of a series stepping by [stepMinutes], starting at midnight. */
    private fun rowTime(index: Int, stepMinutes: Int): String {
        val totalMin = index * stepMinutes
        val hh = (totalMin / 60).toString().padStart(2, '0')
        val mm = (totalMin % 60).toString().padStart(2, '0')
        return "2026-06-15T$hh:$mm"
    }

    @Test fun buildAtFifteenMinuteResolutionIsOnePointPerRow() {
        val rows = (0 until 10).map { ForecastRow(rowTime(it, 15), tempF = 70.0) }
        val fc = ForecastBuilder.build(rows, emptyList(), c, stepMinutes = 15)
        assertEquals(15, fc.stepMinutes)
        assertEquals(rows.size, fc.points.size)
    }

    @Test fun aQuarterHourRowIsLabelledWithItsMinutes() {
        assertEquals("2:45 PM", ForecastBuilder.fmtRowStart("2026-08-07T14:45", 15))
        assertEquals("2 PM", ForecastBuilder.fmtRowStart("2026-08-07T14:00", 60))
    }

    @Test fun fmtRowEndAddsTheStepNotAFixedHour() {
        assertEquals("6:15 AM", ForecastBuilder.fmtRowEnd("2026-08-07T06:00", 15))
        assertEquals("7:00 AM", ForecastBuilder.fmtRowEnd("2026-08-07T06:45", 15))
        assertEquals("12:00 AM", ForecastBuilder.fmtRowEnd("2026-08-07T23:45", 15))   // wraps past midnight
        assertEquals("7 AM", ForecastBuilder.fmtRowEnd("2026-08-07T06:00", 60))
    }
}
