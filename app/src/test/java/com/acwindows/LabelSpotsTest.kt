package com.acwindows

import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LabelSpotsTest {
    private val rainLabel = RectF(0f, 0f, 100f, 20f)
    private val onTheRainLabel = RectF(0f, 5f, 30f, 25f)
    private val clear = RectF(0f, 40f, 30f, 60f)

    @Test
    fun `a label with nothing in its way takes its first choice`() {
        assertEquals(onTheRainLabel, LabelSpots().claim(listOf(onTheRainLabel, clear)))
    }

    @Test
    fun `a label steps off one already drawn, and off the one before it`() {
        val spots = LabelSpots().apply { reserve(rainLabel) }
        val further = RectF(0f, 80f, 30f, 100f)
        assertEquals(clear, spots.claim(listOf(onTheRainLabel, clear, further)))
        assertEquals(further, spots.claim(listOf(onTheRainLabel, clear, further)))
    }

    @Test
    fun `with no clear choice the least covered one wins`() {
        val spots = LabelSpots().apply { reserve(rainLabel) }
        val barelyTouching = RectF(0f, 18f, 30f, 38f)
        assertEquals(barelyTouching, spots.claim(listOf(onTheRainLabel, barelyTouching)))
    }
}
