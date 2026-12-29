package com.acwindows

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.cos

/** Draws the widget at each size it is placed at, and the picture its picker entry shows, into ACW_SHOTS. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetShots {
    private val out = System.getenv("ACW_SHOTS")
    private val context = RuntimeEnvironment.getApplication()
    private val density = 2f
    private val now = LocalDateTime.of(LocalDate.of(2026, 6, 10), SampleWeather.evening)

    private fun card(name: String, w: Int, h: Int, dark: Boolean, widget: ForecastWidgetConfig, ageHours: Long = 0, snapshot: Snapshot = SampleWeather.snapshot(now)): Bitmap {
        val wPx = (w * density).toInt()
        val hPx = (h * density).toInt()
        val nowMs = now.plusHours(ageHours).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val panel = ForecastPanel.render(
            context, snapshot, AppConfig.load(context), name, widget, TempUnit.F, Clock.H24, wPx, hPx, density, dark, nowMs,
        )
        return Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888).also {
            val r = ForecastPanel.CORNER_DP * density
            Canvas(it).run {
                drawRoundRect(0f, 0f, wPx.toFloat(), hPx.toFloat(), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Tokens.of(dark).panel })
                drawBitmap(panel, 0f, 0f, null)
            }
        }
    }

    /** Freezing to scorching and back each day, dry to humid with it. */
    private fun swing() = SampleWeather.snapshot(now).run {
        fun wave(middle: Double, reach: Double) = scores.indices.map { middle - reach * cos((it + now.hour) * Math.PI / 12) }
        copy(tempSeries = wave(63.0, 36.0), dewSeries = wave(50.0, 20.0))
    }

    private fun save(bmp: Bitmap, name: String) {
        File(out!!).mkdirs()
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun sheet(name: String, cards: List<Bitmap>) {
        val gap = 28
        val sheet = Bitmap.createBitmap(cards.maxOf { it.width } + 2 * gap, cards.sumOf { it.height + gap } + gap, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet).apply { drawColor(Tokens.of(true).wallpaper) }
        var y = gap.toFloat()
        cards.forEach { canvas.drawBitmap(it, gap.toFloat(), y, null); y += it.height + gap }
        save(sheet, name)
    }

    @Test fun draw() {
        assumeTrue(out != null)
        val base = ForecastWidgetConfig()
        sheet("widget-sizes", listOf(
            card("Home", 379, 196, true, base.copy(hours = 24)), card("Lake", 379, 196, false, base.copy(hours = 72)),
            card("Home", 182, 150, true, base.copy(hours = 12)), card("Lake", 182, 150, false, base.copy(hours = 12)),
            card("Office", 379, 110, true, base.copy(hours = 48)), card("Office", 440, 300, false, base.copy(hours = 48, showCloud = true)),
        ))
        sheet("widget-edges", listOf(
            card("Swing", 379, 196, true, base.copy(hours = 48, showCloud = true), snapshot = swing()),
            card("Swing", 379, 196, false, base.copy(hours = 24, showCloud = true), snapshot = swing()),
            card("Grandmother's lake house, upstairs", 379, 196, true, base.copy(hours = 72, textScalePct = 200)),
            card("Home", 182, 150, true, base.copy(hours = 12, textScalePct = 200)),
            card("Home", 379, 196, true, base.copy(hours = 24, textScalePct = 80, showCloud = true)),
            card("Home", 379, 196, false, base.copy(hours = 48), ageHours = 5),
            card("Home", 379, 196, true, base.copy(hours = 24, showTemp = false, showDew = false)),
            card("Home", 379, 196, false, base.copy(hours = 24, showRain = false, showAqi = false, showScore = false, showUv = false, showDayNight = false)),
            card("Home", 379, 110, true, base.copy(hours = 3)), card("Home", 379, 110, false, base.copy(hours = 96)),
        ))
        save(card("Home", 379, 196, true, base.copy(hours = 48)), "widget_preview")
    }
}
