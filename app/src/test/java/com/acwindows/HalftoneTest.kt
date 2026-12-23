package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HalftoneTest {

    private fun radii(cover: List<Double?>): List<Pair<Float, Float>> = buildList {
        CloudRamp.halftone(0f, 0f, 100f, 10f, spacing = 2f, coverPct = cover) { x, _, radius -> add(x to radius) }
    }

    @Test fun clearSkyDrawsNothing() {
        assertTrue(radii(listOf(0.0, 0.0)).isEmpty())
        assertTrue(radii(emptyList()).isEmpty())
    }

    @Test fun dotsGrowWithTheCoverBetweenHours() {
        val dots = radii(listOf(20.0, 80.0))
        assertTrue(dots.filter { it.first < 10 }.maxOf { it.second } < dots.filter { it.first > 90 }.minOf { it.second })
    }

    @Test fun aMissingHourHoldsTheLastReading() {
        assertEquals(1, radii(listOf(50.0, null, null)).map { it.second }.distinct().size)
    }
}
