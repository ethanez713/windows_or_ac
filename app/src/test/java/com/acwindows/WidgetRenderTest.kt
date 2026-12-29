package com.acwindows

import android.graphics.Bitmap
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Runs the widget renderer on a real (native-graphics) Canvas with real resources,
 * so a render that throws or comes out blank fails `./gradlew test` in seconds — the crash
 * class of bug that plain JVM unit tests miss because `android.graphics` is stubbed there.
 *
 * This is the fast gate. It does NOT prove the RemoteViews inflate in a launcher's process —
 * that's [WidgetInflationTest], which runs the real RemoteViews.apply() on the emulator.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class WidgetRenderTest {

    private val ctx get() = RuntimeEnvironment.getApplication()
    private val density = 2.75f

    @Test
    fun everySizeAndEverySeriesDraws() {
        val sizes = listOf(182 to 150, 379 to 110, 379 to 196, 440 to 300)
        val series = listOf(
            ForecastWidgetConfig(showCloud = true),
            ForecastWidgetConfig(showScore = false, showUv = false, showAqi = false),
            ForecastWidgetConfig(showTemp = false, showDew = false),
            ForecastWidgetConfig(showRain = false, showDayNight = false, hours = 3),
            ForecastWidgetConfig(textScalePct = 200, hours = 96),
        )
        for (dark in booleanArrayOf(true, false)) for ((w, h) in sizes) for (widget in series) {
            val bmp = ForecastPanel.render(
                ctx, sampleSnapshot(), AppConfig.load(ctx), "Home", widget, TempUnit.F, Clock.H24, (w * density).toInt(), (h * density).toInt(), density, dark,
            )
            assertAlive(bmp, (w * density).toInt(), (h * density).toInt(), "${w}x$h dark=$dark $widget")
        }
    }

    private fun assertAlive(bmp: Bitmap, w: Int, h: Int, label: String) {
        assertTrue("$label: wrong size ${bmp.width}x${bmp.height}", bmp.width == w && bmp.height == h)
        assertTrue("$label: blank bitmap (renderer drew nothing)", distinctColors(bmp) >= 4)
    }
}
