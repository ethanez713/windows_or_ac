package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DaySummaryTest {

    private fun hour(h: Int, tempF: Double?, code: Int? = null) =
        ForecastPoint(time = "2026-08-02T%02d:00".format(h), score = 80.0, tempF = tempF, weatherCode = code)

    @Test fun theHighConvertsToCelsiusUnrounded() {
        val high = summarize(listOf(hour(9, 60.0), hour(15, 72.4))).highF!!   // 22.4 °C, but 72 °F is 22.2
        assertEquals(72.4, high, 0.0)
    }

    @Test fun theGlyphsComeFromTheHoursNearestNineAndNine() {
        val s = summarize(listOf(hour(2, 50.0, 71), hour(10, 60.0, 0), hour(20, 55.0, 95)))
        assertEquals(0, s.morningCode)
        assertEquals(95, s.nightCode)
    }

    @Test fun aDayWithoutReadingsHasNoExtremes() {
        assertNull(summarize(listOf(hour(9, null))).highF)
    }
}
