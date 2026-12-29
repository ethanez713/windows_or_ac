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
    /** The ground of the day that is open, set apart from the days around it. */
    val open: Int,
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
    /** An open hour. In light mode it is brighter than [accent], which has to carry white text. */
    val window: Int = accent,
    /** The temperature line between its hot and cold marks. */
    val temp: Int,
    val hot: Int,
    /** Past the hot mark. [red] is the shade of it that reads as text. */
    val scorch: Int,
    val cold: Int,
    /** Rings the white of a too-cold temperature line where the ground is too pale to show it. */
    val frostEdge: Int = 0,
    val dew: Int,
    val rain: Int,
    val aqi: Int,
    val uv: Int,
    val red: Int,
    val storm: Int,
    val cloud: Int,
    val accentInk: Int = accent,
    val tempInk: Int = temp,
    val hotInk: Int = hot,
    val coldInk: Int = cold,
    val dewInk: Int = dew,
    val rainInk: Int = rain,
    val aqiInk: Int = aqi,
    val uvInk: Int = uv,
) {
    /** An hour's colour. [veryHot] is past the temperature line's own hot mark. */
    fun fill(condition: Condition, veryHot: Boolean = false): Int = when (condition) {
        Condition.OPEN -> window
        Condition.HOT -> if (veryHot) scorch else hot
        Condition.COLD -> cold
        Condition.HUMID, Condition.DRY -> dew
        Condition.SMOKY -> aqi
        Condition.RAIN -> rain
        Condition.STORM -> storm
        Condition.UNKNOWN -> faint
    }

    /** The colour a texture is drawn in: white where it shows, else a deep shade of the fill. */
    fun textureOn(fill: Int): Int =
        if (Tokens.contrastRatio(WHITE, fill) >= MIN_TEXTURE_CONTRAST) WHITE else Tokens.mix(fill, BLACK, 0.7f)

    fun temperature(tempF: Double, comfort: Comfort): Int = when {
        tempF >= comfort.tempLineHotF -> scorch
        tempF <= comfort.tempLineColdF -> WHITE
        else -> temp
    }

    fun temperatureInk(tempF: Double, comfort: Comfort): Int = when {
        tempF >= comfort.tempLineHotF -> red
        tempF <= comfort.tempLineColdF -> ink
        else -> tempInk
    }

    fun ink(factor: Factor, cold: Boolean = false): Int = when (factor) {
        Factor.TEMP -> if (cold) coldInk else hotInk
        Factor.DEW -> dewInk
        Factor.AQI -> aqiInk
        Factor.RAIN -> rainInk
    }

    /** [fill] for the words and numbers that name the condition. */
    fun ink(condition: Condition): Int = when (condition) {
        Condition.OPEN -> accentInk
        Condition.HOT -> hotInk
        Condition.COLD -> coldInk
        Condition.HUMID, Condition.DRY -> dewInk
        Condition.SMOKY -> aqiInk
        Condition.RAIN -> rainInk
        Condition.STORM -> storm
        Condition.UNKNOWN -> muted
    }

    fun aqiBandInk(value: Int): Int = when {
        value <= 50 -> uvInk
        value <= 100 -> aqiInk
        value <= 150 -> hotInk
        value <= 200 -> red
        else -> storm
    }

    /** The EPA categories, blended: each one's own hue sits at the middle of its range. */
    fun aqiRamp(value: Double): Int = ramp(value, AQI_MIDDLES)

    /** The WHO exposure categories, blended. An index that rounds to none is the night sky. */
    fun uvRamp(index: Double): Int = if (index < 0.2) CloudRamp.CLEAR_NIGHT else ramp(index, UV_MIDDLES)

    private fun ramp(value: Double, middles: DoubleArray): Int {
        val above = middles.indexOfFirst { value < it }
        if (above == 0) return BAR_HUES.first()
        if (above < 0) return BAR_HUES.last()
        val from = middles[above - 1]
        return Tokens.blend(BAR_HUES[above - 1], BAR_HUES[above], ((value - from) / (middles[above] - from)).toFloat())
    }

    /** Black or white, whichever reads better on [fill]. */
    fun inkOn(fill: Int): Int =
        if (Tokens.contrastRatio(BLACK, fill) >= Tokens.contrastRatio(WHITE, fill)) BLACK else WHITE

    companion object {
        private const val MIN_TEXTURE_CONTRAST = 2.2

        /**
         * Good to hazardous on a bar. The same in both themes, and bright enough to miss the mark
         * floor on white: a bar is outlined and has its number written on it.
         */
        internal val BAR_HUES = listOf(0xFF62D92B, 0xFFFFD60A, 0xFFFF8A1F, 0xFFFF4538, 0xFFC24DFF).map { it.toInt() }

        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()

        internal val AQI_MIDDLES = doubleArrayOf(25.0, 75.0, 125.0, 175.0, 250.0)
        internal val UV_MIDDLES = doubleArrayOf(1.5, 4.5, 7.0, 9.5, 12.0)
    }
}

object Tokens {

    private val DARK = Palette(
        dark = true,
        bg = 0xFF100F0E.toInt(),
        panel = 0xFF191817.toInt(),
        open = 0xFF242220.toInt(),
        alt = 0xFF2A2826.toInt(),
        line = 0xFF2B2927.toInt(),
        grid = 0xFF403D3A.toInt(),
        night = 0xFF0D0C0B.toInt(),
        day = 0xFF2B2927.toInt(),
        nightVeil = 0x91000000.toInt(),
        wallpaper = 0xFF302E2B.toInt(),
        ink = 0xFFF3F1EE.toInt(),
        muted = 0xFFB3AFAA.toInt(),
        faint = 0xFF908B85.toInt(),
        accent = 0xFF1FE08F.toInt(),
        onAccent = 0xFF032114.toInt(),
        accentBg = 0xFF0E3B28.toInt(),
        temp = 0xFFFFB01F.toInt(),
        hot = 0xFFFF8A1F.toInt(),
        scorch = 0xFFFF3B30.toInt(),
        cold = 0xFF00B4F0.toInt(),
        dew = 0xFFAE7BFF.toInt(),
        rain = 0xFF2E7DFF.toInt(),
        aqi = 0xFFFFD60A.toInt(),
        uv = 0xFF7BE83A.toInt(),
        red = 0xFFFF5C4D.toInt(),
        storm = 0xFFF56BFF.toInt(),
        cloud = 0xFFE4E1DD.toInt(),
        rainInk = 0xFF5CA4FF.toInt(),
    )

    private val LIGHT = Palette(
        dark = false,
        bg = 0xFFF4F3F1.toInt(),
        panel = 0xFFFFFFFF.toInt(),
        open = 0xFFF6F1E8.toInt(),
        alt = 0xFFE7E4E0.toInt(),
        line = 0xFFDEDAD5.toInt(),
        grid = 0xFFCBC7C1.toInt(),
        night = 0xFFE9E6E1.toInt(),
        day = 0xFFFFFFFF.toInt(),
        nightVeil = 0x1C1B1917,
        wallpaper = 0xFFC6C1BA.toInt(),
        ink = 0xFF1B1917.toInt(),
        muted = 0xFF59544F.toInt(),
        faint = 0xFF77726B.toInt(),
        accent = 0xFF008749.toInt(),
        onAccent = 0xFFFFFFFF.toInt(),
        accentBg = 0xFFC9F2DC.toInt(),
        window = 0xFF009E57.toInt(),
        temp = 0xFFBF7600.toInt(),
        hot = 0xFFE05A00.toInt(),
        scorch = 0xFFD90F1E.toInt(),
        cold = 0xFF0093D4.toInt(),
        frostEdge = 0xFF59544F.toInt(),
        dew = 0xFF7A35F0.toInt(),
        rain = 0xFF0A5CF5.toInt(),
        aqi = 0xFFAC8200.toInt(),
        uv = 0xFF3E9400.toInt(),
        red = 0xFFC91818.toInt(),
        storm = 0xFFA80FC2.toInt(),
        cloud = 0xFF6B665F.toInt(),
        accentInk = 0xFF00703F.toInt(),
        tempInk = 0xFF855200.toInt(),
        hotInk = 0xFFB04500.toInt(),
        coldInk = 0xFF006C91.toInt(),
        dewInk = 0xFF6A28DB.toInt(),
        rainInk = 0xFF0A52DB.toInt(),
        aqiInk = 0xFF7A5C00.toInt(),
        uvInk = 0xFF2C6B00.toInt(),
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

    private fun linear(v: Int): Double {
        val s = v / 255.0
        return if (s <= 0.04045) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
    }

    /** [mix] in linear light, so the middle of a blend between two vivid hues stays bright instead of muddy. */
    fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val x = linear(a ushr shift and 0xFF)
            val v = x + (linear(b ushr shift and 0xFF) - x) * t
            val s = if (v <= 0.0031308) v * 12.92 else 1.055 * Math.pow(v, 1 / 2.4) - 0.055
            return Math.round(s.coerceIn(0.0, 1.0) * 255).toInt() shl shift
        }
        val alpha = Math.round((a ushr 24) + ((b ushr 24) - (a ushr 24)) * t)
        return (alpha shl 24) or ch(16) or ch(8) or ch(0)
    }

    /** [c] taken [amount] of the way to the grey of the same luminance. */
    fun desaturate(c: Int, amount: Float): Int {
        val v = luminance(c)
        val s = if (v <= 0.0031308) v * 12.92 else 1.055 * Math.pow(v, 1 / 2.4) - 0.055
        val level = Math.round(s.coerceIn(0.0, 1.0) * 255).toInt()
        return blend(c, (c and 0xFF000000.toInt()) or (level shl 16) or (level shl 8) or level, amount)
    }

    private fun luminance(c: Int): Double {
        return 0.2126 * linear(c shr 16 and 0xFF) + 0.7152 * linear(c shr 8 and 0xFF) + 0.0722 * linear(c and 0xFF)
    }

    /** WCAG contrast ratio. */
    fun contrastRatio(fg: Int, bg: Int): Double {
        val a = luminance(fg)
        val b = luminance(bg)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }
}
