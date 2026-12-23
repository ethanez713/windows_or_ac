package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConsensusTest {

    private fun src(name: String, tempF: Double? = null, aqi: Int? = null, ok: Boolean = true) =
        SourceReading(name, tempF = tempF, aqi = aqi, ok = ok, error = if (ok) null else "HTTP 500")

    private fun merge(vararg r: SourceReading, weights: Map<String, Double> = emptyMap()) =
        consensusOf(r.toList(), weights, attempted = r.size)

    @Test fun oneOutlierCannotMoveTheMedian() {
        assertEquals(70.0, merge(src("a", 70.0), src("b", 69.0), src("c", 104.0)).tempF!!, 0.0)
    }

    @Test fun weightsFavourATrustedSourceAndZeroDropsOne() {
        val three = arrayOf(src("a", 60.0), src("b", 70.0), src("c", 80.0))
        assertEquals(80.0, merge(*three, weights = mapOf("c" to 5.0)).tempF!!, 0.0)
        assertEquals(60.0, merge(*three, weights = mapOf("b" to 0.0, "c" to 0.0)).tempF!!, 0.0)
    }

    @Test fun failedSourcesAreListedButDoNotVote() {
        val c = merge(src("a", 70.0), src("b", 71.0), src("c", ok = false))
        assertEquals(listOf("a", "b"), c.sourcesOk)
        assertEquals(listOf("c: HTTP 500"), c.sourcesFailed)
        assertEquals(3, c.sourcesAttempted)
    }

    @Test fun confidenceFollowsTheSpread() {
        assertEquals(Confidence.HIGH, merge(src("a", 70.0), src("b", 77.0)).confidence)
        assertEquals(Confidence.CONFLICT, merge(src("a", 70.0), src("b", 79.0)).confidence)
        assertEquals(Confidence.DEGRADED, merge(src("a", 70.0)).confidence)
        assertEquals(Confidence.NONE, merge(src("a", ok = false)).confidence)
        assertNull(merge(src("a", ok = false)).tempF)
    }

    @Test fun anEvenSplitAveragesInsteadOfTakingTheLowerSource() {
        assertEquals(110, merge(src("open-meteo", aqi = 60), src("airnow", aqi = 160)).aqi)
        assertEquals(71.0, merge(src("a", 60.0), src("b", 70.0), src("c", 72.0), src("d", 90.0)).tempF!!, 0.0)
    }

    @Test fun anAirQualityMonitorDoesNotVouchForTheTemperature() {
        assertEquals(Confidence.DEGRADED, merge(src("a", 70.0), src("airnow", aqi = 40)).confidence)
        assertEquals(Confidence.NONE, merge(src("airnow", aqi = 40)).confidence)
    }
}
