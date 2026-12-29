package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DayTextTest {
    private fun day(open: Set<Int>, hours: IntRange = 0..23, tempF: Double = 65.0) = DayForecast(
        "2026-06-10",
        hours.map { ForecastPoint("2026-06-10T%02d:00".format(it), if (it in open) 90.0 else 10.0, tempF = tempF) },
    )

    private fun long(d: DayForecast, clock: Clock = Clock.H24) = spansLong(d, openSpans(d, 60.0), clock)

    @Test fun spansReadInEitherClock() {
        val spans = openSpans(day((0..11).toSet() + (19..23)), 60.0)
        assertEquals("0–12 19–24", spansShort(spans, Clock.H24))
        assertEquals("12a–12p 7p–12a", spansShort(spans, Clock.H12))
        assertEquals("open 0 to 12, 19 to 24", long(day((0..11).toSet() + (19..23))))
    }

    @Test fun aSingleOpenHourCounts() = assertEquals("7–8", spansShort(openSpans(day(setOf(7)), 60.0), Clock.H24))

    @Test fun wholeDaysSaySo() {
        assertEquals("open all day", long(day((0..23).toSet())))
        assertEquals("closed all day", long(day(emptySet())))
        assertEquals("closed", spansShort(emptyList(), Clock.H24))
        assertEquals("open rest of day", long(day((0..23).toSet(), hours = 15..23)))
        assertEquals("closed rest of day", long(day(emptySet(), hours = 15..23)))
    }

    @Test fun quarterHoursKeepTheirMinutes() {
        val rows = listOf("19:15", "19:30").map { ForecastPoint("2026-06-10T$it", 80.0) }
        assertEquals("19:15–19:45", spansShort(openSpans(DayForecast("2026-06-10", rows, 15), 60.0), Clock.H24))
        assertEquals("7:15p–7:45p", spansShort(openSpans(DayForecast("2026-06-10", rows, 15), 60.0), Clock.H12))
    }

    @Test fun aMissingHourSplitsASpan() {
        val d = day((0..23).toSet()).let { it.copy(points = it.points.filterNot { p -> p.time.contains("T10") }) }
        assertEquals("0–10 11–24", spansShort(openSpans(d, 60.0), Clock.H24))
    }

    @Test fun fullTimes() {
        assertEquals(listOf("0:00", "12:05", "19:10"), listOf(0, 725, 1150).map(Clock.H24::full))
        assertEquals(listOf("12:00 AM", "12:05 PM", "7:10 PM"), listOf(0, 725, 1150).map(Clock.H12::full))
    }

    @Test fun reasonsCarryTheColdSide() {
        val r = reasons(day(emptySet(), tempF = 20.0), Comfort(), TempUnit.F).single()
        assertEquals("temp 20°", r.text)
        assertEquals(true, r.cold)
    }

    @Test fun humidityFromDewPoint() {
        assertEquals(100, humidityPct(60.0, 60.0))
        assertEquals(50, humidityPct(75.0, 55.1))
        assertNull(humidityPct(null, 55.0))
    }
}
