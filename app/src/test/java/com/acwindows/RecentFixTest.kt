package com.acwindows

import android.location.Location
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecentFixTest {

    private val now = 1_700_000_000_000L

    private fun fix(ageMin: Long, accuracyM: Float) = Location("test").apply {
        time = now - ageMin * 60_000
        accuracy = accuracyM
    }

    @Test fun anOldFixIsNotReusedHoweverAccurate() {
        assertNull(LocationProvider.recentFix(listOf(fix(ageMin = 180, accuracyM = 5f)), precise = true, now))
        assertNull(LocationProvider.recentFix(listOf(fix(ageMin = 180, accuracyM = 5f)), precise = false, now))
    }

    @Test fun preciseSkipsACoarseFixAndApproximateTakesTheNewest() {
        val coarse = fix(ageMin = 1, accuracyM = 2_000f)
        val sharp = fix(ageMin = 5, accuracyM = 10f)
        assertEquals(sharp, LocationProvider.recentFix(listOf(coarse, sharp), precise = true, now))
        assertEquals(coarse, LocationProvider.recentFix(listOf(coarse, sharp), precise = false, now))
    }
}
