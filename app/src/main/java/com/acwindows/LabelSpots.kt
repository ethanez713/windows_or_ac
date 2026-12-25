package com.acwindows

import android.graphics.RectF

/** The boxes already holding text in one chart, so a later label can step aside for an earlier one. */
internal class LabelSpots {
    private val taken = mutableListOf<RectF>()

    fun reserve(box: RectF) {
        taken += box
    }

    /** Reserves and returns the first of [candidates] that covers no text, or the one covering least. */
    fun claim(candidates: List<RectF>): RectF =
        candidates.minBy { box -> taken.sumOf { overlapArea(box, it).toDouble() } }.also(::reserve)

    private fun overlapArea(a: RectF, b: RectF): Float {
        val w = minOf(a.right, b.right) - maxOf(a.left, b.left)
        val h = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        return if (w > 0 && h > 0) w * h else 0f
    }
}
