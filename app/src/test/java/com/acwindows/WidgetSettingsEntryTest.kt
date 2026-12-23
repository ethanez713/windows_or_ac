package com.acwindows

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The settings screen is exported, because launchers start it, so anything can open it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetSettingsEntryTest {

    private fun open(intent: Intent) =
        Robolectric.buildActivity(ForecastWidgetSettingsActivity::class.java, intent).create().get()

    @Test fun withoutAWidgetIdItClosesAndSavesNothing() {
        val screen = open(Intent())
        assertTrue(screen.isFinishing)
        assertEquals(Activity.RESULT_CANCELED, shadowOf(screen).resultCode)
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("ac_windows", Context.MODE_PRIVATE)
        assertFalse(prefs.all.keys.any { it.startsWith("forecastHours_") })
    }

    @Test fun leavingItAddsTheWidget() {
        val screen = open(Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 7))
        assertFalse(screen.isFinishing)
        assertEquals(Activity.RESULT_OK, shadowOf(screen).resultCode)
    }
}
