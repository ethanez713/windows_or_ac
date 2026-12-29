package com.acwindows

import android.content.Context
import android.content.res.Configuration

/**
 * Every colour the app and the widget draw, as ARGB ints because the graphs are drawn with
 * [android.graphics.Paint]; [Skin] is the Compose face of the active set. The rules are in
 * docs/DESIGN.md.
 *
 * A series hue ([hot], [dew], [rain], ...) fills a mark. The matching `...Ink` writes text in
 * that series: on the light panel most fills are too pale to read as small type.
 */
class Palette(
    val dark: Boolean,
    val bg: Int,
    val panel: Int,
    val alt: Int,
    val line: Int,
    val grid: Int,
    val night: Int,
    val day: Int,
    /** [night] as a shade over the panel, for a widget whose card lets the wallpaper through. */
    val nightVeil: Int,
    /** Stands in for the wallpaper behind a widget preview. */
    val wallpaper: Int,
    val ink: Int,
    val muted: Int,
    /** Icons, handles and dashes only; it does not clear the text floor. */
    val faint: Int,
    val accent: Int,
    val onAccent: Int,
    val accentBg: Int,
    val hot: Int,
    val cold: Int,
    val dew: Int,
    val rain: Int,
    val aqi: Int,
    val uv: Int,
    val red: Int,
    val storm: Int,
    val cloud: Int,
    val accentInk: Int = accent,
    val hotInk: Int = hot,
    val coldInk: Int = cold,
    val dewInk: Int = dew,
    val rainInk: Int = rain,
    val aqiInk: Int = aqi,
    val uvInk: Int = uv,
) {
    fun mark(factor: Factor, cold: Boolean = false): Int = when (factor) {
        Factor.TEMP -> if (cold) this.cold else hot
        Factor.DEW -> dew
        Factor.AQI -> aqi
        Factor.RAIN -> rain
    }

    fun ink(factor: Factor, cold: Boolean = false): Int = when (factor) {
        Factor.TEMP -> if (cold) coldInk else hotInk
        Factor.DEW -> dewInk
        Factor.AQI -> aqiInk
        Factor.RAIN -> rainInk
    }

    /** The EPA categories, from the hues already in the set. */
    fun aqiBand(value: Int): Int = when {
        value <= 50 -> uv
        value <= 100 -> aqi
        value <= 150 -> hot
        value <= 200 -> red
        else -> storm
    }

    fun aqiBandInk(value: Int): Int = when {
        value <= 50 -> uvInk
        value <= 100 -> aqiInk
        value <= 150 -> hotInk
        value <= 200 -> red
        else -> storm
    }

    /** The WHO exposure categories. An index that rounds to none reads as night. */
    fun uvBand(index: Double): Int = when {
        index < 0.2 -> night
        index < 3 -> uv
        index < 6 -> aqi
        index < 8 -> hot
        index < 11 -> red
        else -> storm
    }

    /** [aqiBand] blended: each category's own hue sits at the middle of its range. */
    fun aqiRamp(value: Double): Int = ramp(value, AQI_MIDDLES, listOf(uv, aqi, hot, red, storm))

    fun uvRamp(index: Double): Int = if (index < 0.2) night else ramp(index, UV_MIDDLES, listOf(uv, aqi, hot, red, storm))

    private fun ramp(value: Double, middles: DoubleArray, hues: List<Int>): Int {
        val above = middles.indexOfFirst { value < it }
        if (above == 0) return hues.first()
        if (above < 0) return hues.last()
        val from = middles[above - 1]
        return Tokens.mix(hues[above - 1], hues[above], ((value - from) / (middles[above] - from)).toFloat())
    }

    fun cloudBand(pct: Double): Int =
        Tokens.mix(night, cloud, (pct / 100).toFloat().coerceIn(MIN_CLOUD_TINT, 1f))

    /** Black or white, whichever reads better on [fill]. */
    fun inkOn(fill: Int): Int =
        if (Tokens.contrastRatio(BLACK, fill) >= Tokens.contrastRatio(WHITE, fill)) BLACK else WHITE

    private companion object {
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()

        val AQI_MIDDLES = doubleArrayOf(25.0, 75.0, 125.0, 175.0, 250.0)
        val UV_MIDDLES = doubleArrayOf(1.5, 4.5, 7.0, 9.5, 12.0)

        /** A clear hour still shows as a cell, unlike an hour with no reading. */
        const val MIN_CLOUD_TINT = 0.05f
    }
}

object Tokens {

    private val DARK = Palette(
        dark = true,
        bg = 0xFF0B0F13.toInt(),
        panel = 0xFF131A20.toInt(),
        alt = 0xFF1E2830.toInt(),
        line = 0xFF222D36.toInt(),
        grid = 0xFF33414C.toInt(),
        night = 0xFF080B0E.toInt(),
        day = 0xFF182129.toInt(),
        nightVeil = 0x91000000.toInt(),
        wallpaper = 0xFF26323B.toInt(),
        ink = 0xFFEEF2F5.toInt(),
        muted = 0xFFA3AFBA.toInt(),
        faint = 0xFF7F8C98.toInt(),
        accent = 0xFF36D1BE.toInt(),
        onAccent = 0xFF04231F.toInt(),
        accentBg = 0xFF123A37.toInt(),
        hot = 0xFFFF9C52.toInt(),
        cold = 0xFF8FD3F0.toInt(),
        dew = 0xFFB0B6EE.toInt(),
        rain = 0xFF4DB8F7.toInt(),
        aqi = 0xFFE8D24A.toInt(),
        uv = 0xFF7CCB5A.toInt(),
        red = 0xFFFF7A70.toInt(),
        storm = 0xFFA78BFA.toInt(),
        cloud = 0xFFC8D2DB.toInt(),
    )

    private val LIGHT = Palette(
        dark = false,
        bg = 0xFFF1F4F6.toInt(),
        panel = 0xFFFFFFFF.toInt(),
        alt = 0xFFE1E7EB.toInt(),
        line = 0xFFD5DDE2.toInt(),
        grid = 0xFFC3CDD4.toInt(),
        night = 0xFFE3E9ED.toInt(),
        day = 0xFFFFFFFF.toInt(),
        nightVeil = 0x1C121A20,
        wallpaper = 0xFFB9C8D2.toInt(),
        ink = 0xFF121A20.toInt(),
        muted = 0xFF4F5C67.toInt(),
        faint = 0xFF6B7884.toInt(),
        accent = 0xFF00796B.toInt(),
        onAccent = 0xFFFFFFFF.toInt(),
        accentBg = 0xFFCDEBE6.toInt(),
        hot = 0xFFB8500A.toInt(),
        cold = 0xFF2E88AE.toInt(),
        dew = 0xFF565BA8.toInt(),
        rain = 0xFF0F6DB0.toInt(),
        aqi = 0xFFA98900.toInt(),
        uv = 0xFF3F8A22.toInt(),
        red = 0xFFB3261E.toInt(),
        storm = 0xFF6D28D9.toInt(),
        cloud = 0xFF5E6B77.toInt(),
        accentInk = 0xFF006659.toInt(),
        hotInk = 0xFF9E4308.toInt(),
        coldInk = 0xFF1B6786.toInt(),
        dewInk = 0xFF4F549F.toInt(),
        rainInk = 0xFF0D619D.toInt(),
        aqiInk = 0xFF735D00.toInt(),
        uvInk = 0xFF2C6A14.toInt(),
    )

    fun of(dark: Boolean): Palette = if (dark) DARK else LIGHT

    fun isDarkTheme(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    /**
     * How much of its hour a rain column covers, so a tall thin column reads as likely
     * drizzle and a tall wide one as a downpour. Steps rather than a scale: at this size only
     * a few widths can be told apart.
     */
    fun rainWidth(inchesPerHour: Double): Float = when {
        inchesPerHour >= 0.3 -> 1f
        inchesPerHour >= 0.1 -> 0.8f
        inchesPerHour >= 0.05 -> 0.55f
        else -> 0.3f
    }

    /** Every graphical mark must clear this against its own ground. */
    const val MIN_MARK_CONTRAST = 3.0
    const val MIN_TEXT_CONTRAST = 4.5

    fun withAlpha(c: Int, alpha: Float): Int =
        (c and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24)

    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val x = a ushr shift and 0xFF
            val y = b ushr shift and 0xFF
            return Math.round(x + (y - x) * t) shl shift
        }
        return ch(24) or ch(16) or ch(8) or ch(0)
    }

    private fun luminance(c: Int): Double {
        fun linear(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.04045) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linear(c shr 16 and 0xFF) + 0.7152 * linear(c shr 8 and 0xFF) + 0.0722 * linear(c and 0xFF)
    }

    /** WCAG contrast ratio. */
    fun contrastRatio(fg: Int, bg: Int): Double {
        val a = luminance(fg)
        val b = luminance(bg)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }
}
