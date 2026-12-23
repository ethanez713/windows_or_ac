package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class NowMarkerTest {

    private fun rows(step: Int, count: Int, from: String = "2026-08-02T00:00"): List<ForecastPoint> {
        val start = LocalDateTime.parse(from)
        return List(count) { ForecastPoint(time = start.plusMinutes(it * step.toLong()).toString(), score = 80.0) }
    }

    private val at = LocalDateTime.parse("2026-08-02T14:50:30")

    @Test fun nowIsTheRowThatContainsIt() {
        assertEquals(14, nowIndexOf(rows(60, 24), at))
        assertEquals(3, nowIndexOf(rows(15, 40, from = "2026-08-02T14:00"), at))
    }

    @Test fun anotherDayHasNoNow() {
        assertEquals(-1, nowIndexOf(rows(60, 24, from = "2026-08-01T00:00"), at))
        assertEquals(-1, nowIndexOf(rows(60, 24, from = "2026-08-03T00:00"), at))
        assertNull(nowFractionOf(rows(60, 24, from = "2026-08-03T00:00"), 60, at))
    }

    @Test fun theMarkerMovesWithinItsRowAtEitherResolution() {
        assertEquals((14 + 50 / 60f) / 23, nowFractionOf(rows(60, 24), 60, at)!!, 1e-4f)
        assertEquals((3 + 5 / 15f) / 39, nowFractionOf(rows(15, 40, from = "2026-08-02T14:00"), 15, at)!!, 1e-4f)
    }
}
