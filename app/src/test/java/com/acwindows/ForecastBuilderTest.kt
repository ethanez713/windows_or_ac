package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The forecast builder's specification. Pure logic — plain JVM JUnit.
 */
class ForecastBuilderTest {

    private val c = Comfort()

    private fun h(time: String, temp: Double, pop: Double? = 0.0, inches: Double? = null) =
        ForecastRow(time, tempF = temp, dewPointF = 50.0, aqi = 20, precipProb = pop, precipIn = inches)

    // A warm afternoon cooling into a comfortable evening.
    private val warmThenCool = listOf(
        h("2026-06-15T16:00", 80.0), h("2026-06-15T17:00", 78.0),
        h("2026-06-15T18:00", 75.0), h("2026-06-15T19:00", 72.0),
        h("2026-06-15T20:00", 70.0), h("2026-06-15T21:00", 69.0),
    )

    @Test fun scoresTrackTemperature() {
        val fc = ForecastBuilder.build(warmThenCool, emptyList(), c)
        assertEquals(6, fc.points.size)
        assertEquals(0.0, fc.points.first().score, 0.001)    // 80°F, can't cool
        assertEquals(100.0, fc.points.last().score, 0.001)   // 69°F, dry, clean
    }

    @Test fun emptyForecast() {
        val fc = ForecastBuilder.build(emptyList(), emptyList(), c)
        assertTrue(fc.points.isEmpty())
    }

    // The real disagreement this exists for: Open-Meteo said 32% / 0.00" for an hour NWS
    // called 72% and met.no put 0.7 mm in.
    private val nine = "2026-06-15T09:00"
    private val oneWetHour = listOf(h(nine, 70.0, pop = 32.0, inches = 0.0))
    private fun rain(time: String = nine, pop: Double? = null, inches: Double? = null) =
        listOf(ForecastRow(time, precipProb = pop, precipIn = inches))

    private fun merged(vararg feeds: List<ForecastRow>) =
        ForecastBuilder.build(oneWetHour, feeds.toList(), c).points.single()

    @Test fun twoSourcesAverage() {
        assertEquals(52.0, merged(rain(pop = 72.0)).precipProb!!, 0.001)
        assertEquals(0.0138, merged(rain(inches = 0.0276)).precipIn!!, 0.0001)
    }

    @Test fun threeSourcesTakeTheMedian() {
        assertEquals(50.0, merged(rain(pop = 72.0), rain(pop = 50.0)).precipProb!!, 0.001)
    }

    @Test fun aSourceMissingTheHourOrTheFieldDoesNotVote() {
        assertEquals(32.0, merged(rain("2026-06-15T10:00", pop = 72.0)).precipProb!!, 0.001)
        // met.no supplies an amount but no chance outside the Nordics.
        assertEquals(52.0, merged(rain(pop = 72.0), rain(inches = 0.0276)).precipProb!!, 0.001)
    }

    @Test fun rainStaysNullWhenNoSourceHasIt() {
        val fc = ForecastBuilder.build(listOf(h(nine, 70.0, pop = null)), emptyList(), c)
        assertNull(fc.points[0].precipProb)
    }

    @Test fun consensusChanceDrivesTheScore() {
        assertTrue(merged(rain(pop = 72.0)).score < merged().score)
    }

    @Test fun thunderTakesTheLoudestSourceThenTheWeatherCode() {
        val storm = listOf(h(nine, 70.0).copy(weatherCode = 95))
        fun chance(vararg votes: Double) =
            ForecastBuilder.build(storm, votes.map { listOf(ForecastRow(nine, thunderProb = it)) }, c).points[0].thunderProb
        assertEquals(60.0, chance()!!, 0.0)
        assertEquals(35.0, chance(10.0, 35.0)!!, 0.0)
    }

    @Test fun fmtHourFormats() {
        assertEquals("9 PM", ForecastBuilder.fmtHour("2026-06-15T21:00"))
        assertEquals("12 AM", ForecastBuilder.fmtHour("2026-06-15T00:00"))
        assertEquals("8 AM", ForecastBuilder.fmtHour("2026-06-15T08:00"))
        assertEquals("12 PM", ForecastBuilder.fmtHour("2026-06-15T12:00"))
    }
}
