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
            "ink" to p.ink, "muted" to p.muted, "accentInk" to p.accentInk, "hotInk" to p.hotInk, "tempInk" to p.tempInk, "coldInk" to p.coldInk, "dewInk" to p.dewInk,
            "rainInk" to p.rainInk, "aqiInk" to p.aqiInk, "uvInk" to p.uvInk, "red" to p.red, "storm" to p.storm,
        )
        val grounds = mapOf("bg" to p.bg, "panel" to p.panel, "open" to p.open, "day" to p.day, "night" to p.night)
        inks.forEach { (ink, color) -> grounds.forEach { (on, ground) -> assertRatio("$ink on $on", p, color, ground, Tokens.MIN_TEXT_CONTRAST) } }
        listOf("ink" to p.ink, "muted" to p.muted, "accentInk" to p.accentInk).forEach { (n, c) -> assertRatio("$n on alt", p, c, p.alt, Tokens.MIN_TEXT_CONTRAST) }
        assertRatio("onAccent", p, p.onAccent, p.accent, Tokens.MIN_TEXT_CONTRAST)
        assertRatio("accentInk on accentBg", p, p.accentInk, p.accentBg, Tokens.MIN_TEXT_CONTRAST)
    }

    @Test fun everyMarkClearsTheFloorOnThePanel() = themes.forEach { p ->
        mapOf(
            "accent" to p.accent, "open hour" to p.window, "temp" to p.temp, "hot" to p.hot, "scorch" to p.scorch, "cold" to p.cold, "dew" to p.dew, "rain" to p.rain, "aqi" to p.aqi, "uv" to p.uv, "red" to p.red,
            "storm" to p.storm, "faint" to p.faint,
        ).forEach { (name, color) ->
            listOf("panel" to p.panel, "open day" to p.open).forEach { (on, ground) -> assertRatio("$name on $on", p, color, ground, Tokens.MIN_MARK_CONTRAST) }
        }
    }

    @Test fun textOnAnyStripCellReads() = themes.forEach { p ->
        val fills = (0..300 step 10).map { p.aqiRamp(it.toDouble()) } + (0..24).map { p.uvRamp(it / 2.0) } +
            listOf(true, false).flatMap { day -> (0..100 step 5).map { CloudRamp.average(day, it.toDouble()) } }
        fills.forEach { assertRatio("strip text", p, p.inkOn(it), it, Tokens.MIN_TEXT_CONTRAST) }
    }

    @Test fun aHeavierRainIsNeverNarrower() {
        val widths = listOf(0.0, 0.04, 0.05, 0.1, 0.3, 1.0).map(Tokens::rainWidth)
        assertEquals(widths.sorted(), widths)
    }

    @Test fun rampsReachEachCategorysHueAndNeverJump() {
        for (dark in booleanArrayOf(true, false)) {
            val p = Tokens.of(dark)
            assertEquals(Palette.BAR_HUES, Palette.AQI_MIDDLES.map(p::aqiRamp))
            assertEquals(Palette.BAR_HUES, Palette.UV_MIDDLES.map(p::uvRamp))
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

    @Test fun everyTextureShowsOnItsOwnColour() = themes.forEach { p ->
        val fills = Condition.entries.filter { it != Condition.UNKNOWN }.map { p.fill(it) } + p.fill(Condition.HOT, veryHot = true)
        fills.forEach { assertRatio("texture", p, p.textureOn(it), it, 2.2) }
    }

    @Test fun aSnowflakeIsWhite() = themes.forEach { p -> assertEquals(Palette.WHITE, p.textureOn(p.cold)) }

    @Test fun theTemperatureLineLooksDifferentHotColdAndBetween() = themes.forEach { p ->
        val states = listOf(20.0, 65.0, 99.0).map { p.temperature(it, Comfort()) }
        for (a in states) for (b in states) if (a != b) {
            val apart = listOf(16, 8, 0).sumOf { Math.abs((a shr it and 0xFF) - (b shr it and 0xFF)) }
            assertTrue("%08X and %08X".format(a, b), apart >= 120)
        }
        assertEquals(3, states.distinct().size)
    }

    @Test fun greysAreNeverBluerThanTheyAreRed() = themes.forEach { p ->
        listOf(p.bg, p.panel, p.open, p.alt, p.line, p.grid, p.night, p.day, p.ink, p.muted, p.faint).forEach { grey ->
            val warmth = (grey shr 16 and 0xFF) - (grey and 0xFF)
            assertTrue("%08X".format(grey), warmth in 0..14)
        }
    }

    @Test fun aHalftoneCoversAsMuchOfTheSkyAsTheCloudsDo() {
        val cells = Cells(1, 400f)
        for (cover in listOf(20.0, 50.0, 80.0)) {
            var area = 0.0
            CloudRamp.halftone(cells, 173.2f, 10f, listOf(cover)) { _, _, r -> area += Math.PI * r * r }
            assertEquals(cover / 100, area / (400 * 173.2), 0.06)
        }
    }
}
