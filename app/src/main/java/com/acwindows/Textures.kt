package com.acwindows

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.cos
import kotlin.math.sin

/**
 * The mark each [Condition] repeats over its colour, so a closed hour says why without resting
 * on telling two hues apart. An open hour and a dry one are plain: neither has anything in the air.
 */
internal class Textures {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    /** One mark filling a square of side [size] about ([x], [y]). */
    fun draw(c: Canvas, condition: Condition, x: Float, y: Float, size: Float, ink: Int) {
        line.color = ink
        solid.color = ink
        val r = size / 2
        when (condition) {
            Condition.COLD -> frost(c, x, y, r)
            Condition.RAIN -> drop(c, x, y, r)
            Condition.HOT -> rising(c, x, y, r)
            Condition.HUMID -> waves(c, x, y, r)
            Condition.SMOKY -> specks(c, x, y, r)
            Condition.STORM -> bolt(c, x, y, r)
            Condition.OPEN, Condition.DRY, Condition.UNKNOWN -> Unit
        }
    }

    /** Glints too small to read as shapes, mirrored from one place to the next so they do not line up: frost on water. */
    private fun frost(c: Canvas, x: Float, y: Float, r: Float) {
        val side = if (((x + y) / (2 * r)).toInt() % 2 == 0) 1f else -1f
        for ((dx, dy, reach) in GLINTS) glint(c, x + side * dx * r, y + dy * r, reach * r)
    }

    private fun glint(c: Canvas, x: Float, y: Float, r: Float) {
        val waist = r * 0.2f
        path.rewind()
        path.moveTo(x, y - r)
        path.quadTo(x + waist, y - waist, x + r, y)
        path.quadTo(x + waist, y + waist, x, y + r)
        path.quadTo(x - waist, y + waist, x - r, y)
        path.quadTo(x - waist, y - waist, x, y - r)
        path.close()
        c.drawPath(path, solid)
    }

    private fun drop(c: Canvas, x: Float, y: Float, r: Float) {
        path.rewind()
        path.moveTo(x, y - r)
        path.cubicTo(x + r * 0.35f, y - r * 0.35f, x + r * 0.68f, y, x + r * 0.68f, y + r * 0.34f)
        path.arcTo(x - r * 0.68f, y - r * 0.34f, x + r * 0.68f, y + r * 1.02f, 0f, 180f, false)
        path.cubicTo(x - r * 0.68f, y, x - r * 0.35f, y - r * 0.35f, x, y - r)
        path.close()
        c.drawPath(path, solid)
    }

    private fun rising(c: Canvas, x: Float, y: Float, r: Float) {
        line.strokeWidth = r * 0.4f
        for (dy in floatArrayOf(-0.42f, 0.5f)) {
            path.rewind()
            path.moveTo(x - r * 0.72f, y + (dy + 0.34f) * r)
            path.lineTo(x, y + (dy - 0.34f) * r)
            path.lineTo(x + r * 0.72f, y + (dy + 0.34f) * r)
            c.drawPath(path, line)
        }
    }

    private fun waves(c: Canvas, x: Float, y: Float, r: Float) {
        line.strokeWidth = r * 0.34f
        for (dy in floatArrayOf(-0.62f, 0f, 0.62f)) {
            val at = y + dy * r
            path.rewind()
            path.moveTo(x - r * 0.86f, at)
            path.quadTo(x - r * 0.43f, at - r * 0.5f, x, at)
            path.quadTo(x + r * 0.43f, at + r * 0.5f, x + r * 0.86f, at)
            c.drawPath(path, line)
        }
    }

    private fun specks(c: Canvas, x: Float, y: Float, r: Float) {
        for ((dx, dy) in SPECKS) c.drawCircle(x + dx * r, y + dy * r, r * 0.23f, solid)
    }

    private fun bolt(c: Canvas, x: Float, y: Float, r: Float) {
        path.rewind()
        path.moveTo(x + r * 0.3f, y - r)
        path.lineTo(x - r * 0.62f, y + r * 0.18f)
        path.lineTo(x - r * 0.04f, y + r * 0.18f)
        path.lineTo(x - r * 0.3f, y + r)
        path.lineTo(x + r * 0.62f, y - r * 0.2f)
        path.lineTo(x + r * 0.04f, y - r * 0.2f)
        path.close()
        c.drawPath(path, solid)
    }

    private companion object {
        /** Offsets and reach of each glint, as shares of the mark's half side. */
        val GLINTS = listOf(Triple(-0.38f, -0.28f, 0.55f), Triple(0.48f, 0.42f, 0.38f), Triple(0.42f, -0.68f, 0.2f))
        val SPECKS = listOf(-0.6f to -0.62f, 0.45f to -0.72f, -0.05f to -0.05f, 0.68f to 0.12f, -0.66f to 0.45f, 0.18f to 0.72f)
    }
}
