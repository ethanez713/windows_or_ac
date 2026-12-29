package com.acwindows

/**
 * Cloud cover as sky with clouds drawn on it: cyan by day and near-black violet by night, the
 * sky's own colours in either theme, under a screen of white dots whose area equals the cover.
 */
internal object CloudRamp {
    private const val CLEAR_DAY = 0xFF12B6DC.toInt()

    /** Shared with the UV bar, so night is one colour. */
    const val CLEAR_NIGHT = 0xFF150A24.toInt()
    const val CLOUD = 0xFFFFFFFF.toInt()

    fun sky(isDay: Boolean?) = if (isDay == false) CLEAR_NIGHT else CLEAR_DAY

    /** What the eye makes of the screen from afar, for text that has to read on it. */
    fun average(isDay: Boolean?, coverPct: Double) = Tokens.mix(sky(isDay), CLOUD, (coverPct / 100).toFloat().coerceIn(0f, 1f))

    /**
     * The dot radius, as a ratio of grid spacing, at which a hex screen's white fraction equals
     * the cover, sampled every 5% and interpolated. A plain sqrt(cover * area / pi) under-covers
     * once the dots overlap, near 90%.
     */
    private val RADIUS_AT = floatArrayOf(
        0.0000f, 0.1174f, 0.1658f, 0.2034f, 0.2347f, 0.2625f, 0.2876f, 0.3105f, 0.3321f, 0.3522f, 0.3713f,
        0.3893f, 0.4070f, 0.4233f, 0.4392f, 0.4547f, 0.4697f, 0.4839f, 0.4981f, 0.5175f, 0.5690f,
    )

    fun dotRatio(cover: Float): Float {
        val t = cover.coerceIn(0f, 1f) * (RADIUS_AT.size - 1)
        val i = t.toInt().coerceAtMost(RADIUS_AT.size - 2)
        return RADIUS_AT[i] + (RADIUS_AT[i + 1] - RADIUS_AT[i]) * (t - i)
    }

    /** Dots are solid: a faded one would paint less white than its area says. Cover runs smoothly from hour to hour. */
    fun halftone(cells: Cells, height: Float, spacing: Float, coverPct: List<Double?>, dot: (x: Float, y: Float, radius: Float) -> Unit) {
        val cover = coverPct.map { ((it ?: 0.0) / 100).toFloat().coerceIn(0f, 1f) }
        if (cover.isEmpty()) return
        fun coverAt(x: Float): Float {
            val t = (x / cells.cell - 0.5f).coerceIn(0f, cover.lastIndex.toFloat())
            val i = t.toInt()
            return cover[i] + (cover[minOf(i + 1, cover.lastIndex)] - cover[i]) * (t - i)
        }
        val rowPitch = spacing * HEX_ROW_PITCH
        val rows = (height / rowPitch).toInt() + 1
        val first = (height - (rows - 1) * rowPitch) / 2
        repeat(rows) { row ->
            var x = if (row % 2 == 0) 0f else spacing / 2
            while (x <= cells.width) {
                val here = coverAt(x)
                if (here > 0.01f) dot(x, first + row * rowPitch, dotRatio(here) * spacing)
                x += spacing
            }
        }
    }

    /** sqrt(3)/2: how far apart hex-packed rows sit, relative to the dots in a row. */
    private const val HEX_ROW_PITCH = 0.8660254f
}
