package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The severity scale and the scans built on it.
 */
class SeverityTest {

    private val c = Comfort()  // temp 76/78, dew 60/65, aqi 100/150, rain 20/70

    private fun hour(
        h: Int, temp: Double? = 70.0, dew: Double? = 50.0, aqi: Int? = 20,
        rain: Double? = 0.0, thunder: Double? = null,
    ) = ForecastPoint(
        time = "2026-06-15T%02d:00".format(h),
        score = Score.windowScore(c, temp, dew, aqi, rain),
        tempF = temp, dewPointF = dew, aqi = aqi, precipProb = rain, thunderProb = thunder,
    )

    @Test fun idealIsZeroAndCutoffIsOne() {
        assertEquals(0.0, severity(70.0, 76.0, 78.0), 1e-9)
        assertEquals(0.0, severity(76.0, 76.0, 78.0), 1e-9)
        assertEquals(0.5, severity(77.0, 76.0, 78.0), 1e-9)
        assertEquals(1.0, severity(78.0, 76.0, 78.0), 1e-9)
    }

    @Test fun coldFloorRisesAsItGetsColder() {
        assertEquals(0.0, severityLow(55.0, 55.0, 40.0), 1e-9)
        assertEquals(0.5, severityLow(47.5, 55.0, 40.0), 1e-9)
        assertEquals(1.0, severityLow(40.0, 55.0, 40.0), 1e-9)
        assertEquals(2.0, severityLow(25.0, 55.0, 40.0), 1e-9)
    }

    @Test fun severityKeepsRisingPastTheCutoff() {
        // The property the whole scan depends on: past the cutoff the score has already
        // saturated at 0, so only severity can still tell two bad hours apart.
        assertEquals(2.0, severity(80.0, 76.0, 78.0), 1e-9)
        assertEquals(3.0, severity(82.0, 76.0, 78.0), 1e-9)
    }

    @Test fun aMissingReadingIsNotABlocker() {
        assertEquals(0.0, severity(null, 76.0, 78.0), 1e-9)
    }

    @Test fun glyphRankFollowsTheNumbersBesideIt() {
        assertEquals(WxRank.CLOUDY, wxRank(0.0, null, cloudPct = 95.0))
        assertEquals(WxRank.PARTLY, wxRank(0.0, null, cloudPct = 40.0))
        assertEquals(WxRank.CLEAR, wxRank(10.0, null, cloudPct = 5.0))
        assertEquals(WxRank.RAIN, wxRank(20.0, null, cloudPct = 5.0))
        assertEquals(WxRank.THUNDER, wxRank(20.0, 50.0, cloudPct = 100.0))
        // Below the alert threshold a storm chance is not a storm glyph.
        assertEquals(WxRank.RAIN, wxRank(20.0, 49.0, cloudPct = 100.0))
    }

    @Test fun rainChanceStandsInForAMissingCloudReading() {
        assertEquals(WxRank.CLEAR, wxRank(0.0, null, cloudPct = null))
        assertEquals(WxRank.PARTLY, wxRank(4.0, null, cloudPct = null))
        assertEquals(WxRank.CLOUDY, wxRank(8.0, null, cloudPct = null))
    }

    @Test fun aFactorHiddenBehindAWorseOneIsStillReported() {
        val bad = badConditions(c, listOf(hour(15, dew = 70.0, rain = 90.0)), threshold = 50.0)
        assertEquals(setOf(Factor.DEW, Factor.RAIN), bad.map { it.factor }.toSet())
    }

    @Test fun aMildFactorThatCouldNotSinkTheHourIsLeftOut() {
        val bad = badConditions(c, listOf(hour(15, temp = 79.0, rain = 30.0)), threshold = 50.0)
        assertEquals(listOf(Factor.TEMP), bad.map { it.factor })
    }

    @Test fun hoursAtOrAboveThresholdContributeNothing() {
        assertEquals(emptyList<Limiting>(), badConditions(c, listOf(hour(12), hour(13)), threshold = 50.0))
    }

    @Test fun eachFactorReportsItsWorstHour() {
        val bad = badConditions(c, listOf(hour(9, rain = 80.0), hour(14, rain = 95.0)), threshold = 50.0)
        assertEquals("2026-06-15T14:00", bad.single().point.time)
    }

    @Test fun worstFactorComesFirst() {
        val bad = badConditions(c, listOf(hour(15, dew = 70.0, rain = 80.0)), threshold = 50.0)
        assertEquals(listOf(Factor.DEW, Factor.RAIN), bad.map { it.factor })
    }

    @Test fun aFreezingHourOutranksAMildlyHotOne() {
        val bad = badConditions(c, listOf(hour(15, temp = 79.0), hour(6, temp = 20.0)), threshold = 50.0)
        assertEquals("2026-06-15T06:00", bad.single().point.time)
    }

    @Test fun theWorstBlockedHourWinsOverTheFirst() {
        // Both score exactly 0, so only severity can tell them apart.
        val bad = badConditions(c, listOf(hour(9, temp = 79.0), hour(15, temp = 95.0)), threshold = 50.0)
        assertEquals("2026-06-15T15:00", bad.single().point.time)
    }
}
