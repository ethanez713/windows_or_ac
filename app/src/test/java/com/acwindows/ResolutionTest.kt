package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Test

/** A row is not always an hour wide: point counts have to follow the step. */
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
}
