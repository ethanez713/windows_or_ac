package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The palette's own floors, so an edit to a colour can't quietly bring back something unreadable. */
class TokensTest {
    private val themes = listOf(Tokens.of(dark = true), Tokens.of(dark = false))

    private fun assertRatio(name: String, p: Palette, color: Int, ground: Int, floor: Double) {
        val ratio = Tokens.contrastRatio(color, ground)
        assertTrue("${if (p.dark) "dark" else "light"} $name is $ratio:1, below $floor:1", ratio >= floor)
    }

    @Test fun everyTextColourReadsOnEveryGroundItIsWrittenOn() = themes.forEach { p ->
        val inks = mapOf(
            "ink" to p.ink, "muted" to p.muted, "accentInk" to p.accentInk, "hotInk" to p.hotInk, "coldInk" to p.coldInk, "dewInk" to p.dewInk,
            "rainInk" to p.rainInk, "aqiInk" to p.aqiInk, "uvInk" to p.uvInk, "red" to p.red, "storm" to p.storm,
        )
        val grounds = mapOf("bg" to p.bg, "panel" to p.panel, "day" to p.day, "night" to p.night)
        inks.forEach { (ink, color) -> grounds.forEach { (on, ground) -> assertRatio("$ink on $on", p, color, ground, Tokens.MIN_TEXT_CONTRAST) } }
        listOf("ink" to p.ink, "muted" to p.muted, "accentInk" to p.accentInk).forEach { (n, c) -> assertRatio("$n on alt", p, c, p.alt, Tokens.MIN_TEXT_CONTRAST) }
        assertRatio("onAccent", p, p.onAccent, p.accent, Tokens.MIN_TEXT_CONTRAST)
        assertRatio("accentInk on accentBg", p, p.accentInk, p.accentBg, Tokens.MIN_TEXT_CONTRAST)
    }

    @Test fun everyMarkClearsTheFloorOnThePanel() = themes.forEach { p ->
        mapOf(
            "accent" to p.accent, "hot" to p.hot, "cold" to p.cold, "dew" to p.dew, "rain" to p.rain, "aqi" to p.aqi, "uv" to p.uv, "red" to p.red,
            "storm" to p.storm, "faint" to p.faint, "hot line" to HotRedArgb,
        ).forEach { (name, color) -> assertRatio(name, p, color, p.panel, Tokens.MIN_MARK_CONTRAST) }
    }

    @Test fun textOnAnyStripCellReads() = themes.forEach { p ->
        val fills = listOf(0, 60, 120, 180, 240).map(p::aqiBand) + listOf(0.0, 2.0, 5.0, 7.0, 9.0, 12.0).map(p::uvBand) +
            (0..100 step 5).map { p.cloudBand(it.toDouble()) }
        fills.forEach { assertRatio("strip text", p, p.inkOn(it), it, Tokens.MIN_TEXT_CONTRAST) }
    }

    @Test fun aHeavierRainIsNeverNarrower() {
        val widths = listOf(0.0, 0.04, 0.05, 0.1, 0.3, 1.0).map(Tokens::rainWidth)
        assertEquals(widths.sorted(), widths)
    }

    @Test fun rampsReachEachCategorysHueAndNeverJump() {
        for (dark in booleanArrayOf(true, false)) {
            val p = Tokens.of(dark)
            listOf(25, 75, 125, 175, 250).forEach { assertEquals(p.aqiBand(it), p.aqiRamp(it.toDouble())) }
            listOf(1.5, 4.5, 7.0, 9.5, 12.0).forEach { assertEquals(p.uvBand(it), p.uvRamp(it)) }
            (0..300).zipWithNext { a, b -> assertTrue(Tokens.contrastRatio(p.aqiRamp(a.toDouble()), p.aqiRamp(b.toDouble())) < 1.1) }
        }
    }

    @Test fun nightDarkensAnyWallpaperBehindASeeThroughWidget() {
        for (dark in booleanArrayOf(true, false)) for (behind in intArrayOf(0x000000, 0x808080, 0xFFFFFF)) for (opacity in listOf(0.3f, 0.65f, 1f)) {
            val p = Tokens.of(dark)
            val card = Tokens.mix(behind, p.panel and 0xFFFFFF, opacity)
            val shaded = Tokens.mix(card, p.nightVeil and 0xFFFFFF, (p.nightVeil ushr 24) / 255f)
            assertTrue((shaded and 0xFF) <= (card and 0xFF))
        }
    }
}
