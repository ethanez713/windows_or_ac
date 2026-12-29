package com.acwindows

import kotlin.math.abs
import kotlin.math.hypot

internal data class Pt(val x: Float, val y: Float)

internal data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun touches(o: Box): Boolean = left < o.right && o.left < right && top < o.bottom && o.top < bottom

    /** Whether the segment [a]..[b], [pad] thick on each side, enters this box. */
    fun meets(a: Pt, b: Pt, pad: Float): Boolean {
        var from = 0f
        var to = 1f
        fun clip(start: Float, delta: Float, low: Float, high: Float): Boolean {
            if (delta == 0f) return start > low && start < high
            val t1 = (low - start) / delta
            val t2 = (high - start) / delta
            from = maxOf(from, minOf(t1, t2))
            to = minOf(to, maxOf(t1, t2))
            return from < to
        }
        return clip(a.x, b.x - a.x, left - pad, right + pad) && clip(a.y, b.y - a.y, top - pad, bottom + pad)
    }
}

/**
 * Finds room for text on a plot. Everything already drawn is declared first; each label then
 * takes the first of its candidate boxes that is inside the plot and touches none of it, and
 * becomes an obstacle for the labels after it, so callers place the most important first.
 */
internal class PlotLabels(private val width: Float, private val height: Float, private val gap: Float) {
    private class Stroke(val a: Pt, val b: Pt, val halfWidth: Float)

    private val curves = mutableListOf<Stroke>()
    private val levels = mutableListOf<Float>()
    private val taken = mutableListOf<Box>()

    fun avoidCurve(a: Pt, b: Pt, halfWidth: Float) { curves += Stroke(a, b, halfWidth) }

    /** A gridline. A label keeps off it unless that would leave it nowhere to go. */
    fun avoidLevel(y: Float) { levels += y }

    fun avoid(box: Box) { taken += box }

    fun claim(candidates: List<Box>): Box? {
        val clear = candidates.filter(::isClear)
        val box = clear.firstOrNull { b -> levels.none { it > b.top - 1f && it < b.bottom + 1f } }
            ?: clear.firstOrNull() ?: return null
        taken += box
        return box
    }

    private fun isClear(b: Box): Boolean =
        b.left >= 0f && b.top >= 0f && b.right <= width && b.bottom <= height &&
            taken.none { it.touches(Box(b.left - gap, b.top - gap, b.right + gap, b.bottom + gap)) } &&
            curves.none { b.meets(it.a, it.b, it.halfWidth + gap / 2) }

    /** Boxes near a point, nearest first, favouring the side the reading calls for. */
    fun around(at: Pt, w: Float, h: Float, above: Boolean): List<Box> {
        class Candidate(val box: Box, val cost: Float)
        val found = mutableListOf<Candidate>()
        for (column in -REACH_COLUMNS..REACH_COLUMNS) {
            val centre = (at.x + column * w / 4).coerceIn(w / 2, maxOf(w / 2, width - w / 2))
            for (row in -REACH_ROWS..REACH_ROWS) {
                val dy = row * h / 4
                val box = Box(centre - w / 2, at.y + dy - h / 2, centre + w / 2, at.y + dy + h / 2)
                val wrongSide = if (above) dy > 0 else dy < 0
                found += Candidate(box, hypot(abs(centre - at.x), abs(dy)) + if (wrongSide) h else 0f)
            }
        }
        return found.sortedBy { it.cost }.map { it.box }
    }

    /**
     * Boxes riding just above or below a gridline, at the left edge and then the right. An
     * upright standing too near the left edge to pass a label, [clearOf], moves the left ones past it.
     */
    fun beside(y: Float, w: Float, h: Float, inset: Float, belowFirst: Boolean = false, clearOf: Box? = null): List<Box> =
        listOf(if (clearOf != null && clearOf.left < inset + w + gap && clearOf.right > 0f) clearOf.right + inset else inset, (width - w - inset).coerceAtLeast(inset)).flatMap { left ->
            listOf(Box(left, y - gap - h, left + w, y - gap), Box(left, y + gap, left + w, y + gap + h))
        }.let { if (belowFirst) it.sortedByDescending(Box::top) else it }

    private companion object {
        const val REACH_COLUMNS = 16
        const val REACH_ROWS = 14
    }
}
