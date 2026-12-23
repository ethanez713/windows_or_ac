package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bars are fixed clock hours, so which one is "now" depends on the current time, not on
 * the array index: an aging snapshot must not keep calling its first bar "now".
 */
class SnapshotTimeTest {

    private val hour = 3_600_000L

    @Test fun nowSitsInTheFirstBarRightAfterAFetch() {
        val now = 1_700_000_000_000L
        // Fetched 10 minutes into the current clock hour.
        val pos = nowBarPos(firstHourMs = now - 10 * 60_000L, nowMs = now)!!
        assertEquals(0.167, pos, 0.01)
    }

    @Test fun nowAdvancesThroughTheBarsAsTheSnapshotAges() {
        val first = 1_700_000_000_000L
        // Three and a half hours later the present is well inside the fourth bar — the
        // whole point: the graph must not still be calling bar 0 "now".
        assertEquals(3.5, nowBarPos(first, first + 3 * hour + hour / 2)!!, 0.001)
    }

    @Test fun nowFallsOffTheEndOnceTheSeriesIsOutrun() {
        val first = 1_700_000_000_000L
        val pos = nowBarPos(first, first + 20 * hour)!!
        // 12 bars of forecast, 20 hours elapsed → the marker is outside and reads "stale".
        assertTrue("expected the present past the last bar, was $pos", pos > 12)
    }

    @Test fun nowIsNegativeWhenTheSeriesStartsInTheFuture() {
        val first = 1_700_000_000_000L
        assertTrue(nowBarPos(first, first - 2 * hour)!! < 0)
    }

    @Test fun noAnchorMeansNoMarker() {
        // Snapshots cached by a build that predates the anchor: the graph falls back to
        // labelling bar 0 "now" rather than drawing a marker in the wrong place.
        assertNull(nowBarPos(0L))
    }
}
