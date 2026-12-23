package com.acwindows

/**
 * The AQI colour ramp (docs/ux-redesign.md §0.2): a continuous gradient across the hour
 * axis rather than banded columns, so a day that drifts from 40 to 90 reads as a drift
 * instead of a step. Interpolated in plain sRGB between adjacent breakpoints.
 */
object AqiRamp {

    /** The EPA category breakpoints. */
    private val BREAKS = intArrayOf(0, 50, 100, 150, 200, 300)

    /**
     * The published EPA colours fix hue but not lightness: #00E400 and #FFFF00 measure
     * 1.05:1 on off-white, so the light ramp darkens the green and yellow steps to clear
     * the 3:1 floor while keeping the categories recognisable.
     */
    private val EPA_LIGHT = intArrayOf(
        0xFF00A400.toInt(), 0xFFA68A00.toInt(), 0xFFE86A00.toInt(),
        0xFFE00000.toInt(), 0xFF8F3F97.toInt(), 0xFF7E0023.toInt(),
    )
    private val EPA_DARK = intArrayOf(
        0xFF00E400.toInt(), 0xFFFFFF00.toInt(), 0xFFFF7E00.toInt(),
        0xFFFF0000.toInt(), 0xFFB060BC.toInt(), 0xFFC2335B.toInt(),
    )

    private fun stops(dark: Boolean): IntArray = if (dark) EPA_DARK else EPA_LIGHT

    /** The ramp colour for one AQI reading. Below 50 stays visually flat, as the EPA scale intends. */
    fun colorAt(aqi: Double, dark: Boolean = true): Int {
        val s = stops(dark)
        if (aqi <= BREAKS.first()) return s.first()
        if (aqi >= BREAKS.last()) return s.last()
        for (i in 0 until BREAKS.size - 1) {
            val lo = BREAKS[i]
            val hi = BREAKS[i + 1]
            if (aqi <= hi) {
                val t = ((aqi - lo) / (hi - lo)).toFloat()
                return Tokens.lerpSrgb(s[i], s[i + 1], t)
            }
        }
        return s.last()
    }

    /**
     * The gradient across an hour series, as the `colors` + `positions` pair a
     * [android.graphics.LinearGradient] or a Compose brush wants. Hours with no reading
     * hold the last known colour rather than dropping to green, which would read as clean
     * air that was never measured.
     */
    fun sweep(series: List<Int?>, dark: Boolean = true): Pair<IntArray, FloatArray> {
        val known = series.filterNotNull()
        if (known.isEmpty()) {
            val flat = colorAt(0.0, dark)
            return intArrayOf(flat, flat) to floatArrayOf(0f, 1f)
        }
        var last = known.first().toDouble()
        val colors = IntArray(series.size)
        series.forEachIndexed { i, v ->
            if (v != null) last = v.toDouble()
            colors[i] = colorAt(last, dark)
        }
        val denom = (series.size - 1).coerceAtLeast(1).toFloat()
        val positions = FloatArray(series.size) { it / denom }
        return colors to positions
    }
}
