package com.acwindows

/**
 * The clear-sky backdrop the cloud bar is painted on: cyan by day, near-black violet by
 * night, chosen per hour from `isDay` (the sky's colour is objective, not theme-dependent).
 * Cloud cover is NOT mixed into this — it is laid over the top as a dot screen ([halftone]),
 * so the strip reads as sky with clouds drawn on it, [CLOUD] being the dots' white.
 */
object CloudRamp {

    private const val CLEAR_DAY = 0xFF12B6DC.toInt()      // cyan sky
    /** Near-black violet — a clear night sky. Shared with the UV bar so night is one colour. */
    const val CLEAR_NIGHT = 0xFF150A24.toInt()
    const val CLOUD = 0xFFFFFFFF.toInt()                  // halftone dot colour — pure white, to read against the sky blue

    private fun sky(isDay: Boolean?) = if (isDay ?: true) CLEAR_DAY else CLEAR_NIGHT

    /** Per-hour clear-sky colour as a horizontal-gradient sweep; adjacent hours blend at dusk/dawn. */
    fun skySweep(isDay: List<Boolean?>): Pair<IntArray, FloatArray> {
        if (isDay.isEmpty()) {
            val c = sky(true)
            return intArrayOf(c, c) to floatArrayOf(0f, 1f)
        }
        val colors = IntArray(isDay.size) { sky(isDay[it]) }
        val denom = (isDay.size - 1).coerceAtLeast(1).toFloat()
        return colors to FloatArray(isDay.size) { it / denom }
    }

    /**
     * The dot radius (as a ratio of grid spacing) that makes a hex halftone's white-pixel
     * fraction equal [cover] — the numerically inverted coverage curve, sampled every 0.05 from
     * cover 0 to 1 and linearly interpolated. A plain r = √(cover·cellArea/π) is exact only until
     * the dots start to overlap (~0.9) and then under-covers; these values correct the overlap
     * and reach a solid fill (dots merging) at 1.0. Validated by rasterisation: white-fraction
     * error < ~1% throughout.
     */
    private val COVER_Q = floatArrayOf(
        0.0000f, 0.1174f, 0.1658f, 0.2034f, 0.2347f, 0.2625f, 0.2876f, 0.3105f,
        0.3321f, 0.3522f, 0.3713f, 0.3893f, 0.4070f, 0.4233f, 0.4392f, 0.4547f,
        0.4697f, 0.4839f, 0.4981f, 0.5175f, 0.5690f,
    )

    internal fun dotRatio(cover: Float): Float {
        val t = cover.coerceIn(0f, 1f) * 20f
        val i = t.toInt().coerceIn(0, 19)
        return COVER_Q[i] + (COVER_Q[i + 1] - COVER_Q[i]) * (t - i)
    }

    /**
     * Cloud cover as a halftone: a hex grid of solid dots whose AREA equals the cover under
     * them, up to a solid fill at 100%. Solid because a faded dot paints less white than its
     * area and would break the proportion. Cover is interpolated between rows, so the screen
     * thickens and thins smoothly; a missing reading holds the last one.
     */
    fun halftone(
        left: Float, top: Float, right: Float, bottom: Float, spacing: Float, coverPct: List<Double?>,
        dot: (x: Float, y: Float, radius: Float) -> Unit,
    ) {
        if (coverPct.isEmpty()) return
        var last = 0f
        val cover = coverPct.map { pct -> pct?.let { last = (it / 100.0).toFloat().coerceIn(0f, 1f) }; last }
        fun coverAt(x: Float): Float {
            val t = ((x - left) / (right - left).coerceAtLeast(1f)).coerceIn(0f, 1f) * cover.lastIndex
            val i = t.toInt()
            val next = cover[(i + 1).coerceAtMost(cover.lastIndex)]
            return cover[i] + (next - cover[i]) * (t - i)
        }
        val rowPitch = spacing * HEX_ROW_PITCH
        var row = 0
        var y = top + rowPitch / 2
        while (y < bottom + rowPitch) {
            var x = left + if (row % 2 == 0) 0f else spacing / 2
            while (x <= right) {
                val c = coverAt(x)
                if (c > 0.01f) dot(x, y, dotRatio(c) * spacing)
                x += spacing
            }
            y += rowPitch
            row++
        }
    }

    /** √3/2: how far apart hex-packed rows sit, relative to the dots in a row. */
    private const val HEX_ROW_PITCH = 0.8660254f
}
