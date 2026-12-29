package com.acwindows

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.roundToInt

/**
 * The marks the open day and the widget share. [dp] and [sp] are pixels per unit, so one
 * painter serves a Compose canvas and a widget bitmap alike.
 */
internal class GraphPainter(val palette: Palette, val type: GraphType, val dp: Float, val sp: Float) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cellFill = Paint()
    private val sweepFill = Paint(Paint.DITHER_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val glyphs = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    fun width(text: String, sizeSp: Float, face: Typeface): Float {
        glyphs.textSize = sizeSp * sp
        glyphs.typeface = face
        return glyphs.measureText(text)
    }

    fun capHeight(sizeSp: Float) = sizeSp * sp * CAP_HEIGHT

    /** Text with its left end at [x]; [halo] rings it in the ground's colour so a line behind it stays off the glyphs. */
    fun text(c: Canvas, text: String, x: Float, baseline: Float, sizeSp: Float, face: Typeface, color: Int, halo: Int? = null) {
        glyphs.textSize = sizeSp * sp
        glyphs.typeface = face
        if (halo != null) {
            glyphs.style = Paint.Style.STROKE
            glyphs.strokeWidth = 3 * dp
            glyphs.strokeJoin = Paint.Join.ROUND
            glyphs.color = halo
            c.drawText(text, x, baseline, glyphs)
            glyphs.style = Paint.Style.FILL
        }
        glyphs.color = color
        c.drawText(text, x, baseline, glyphs)
    }

    /** One hour's block. Edges are not antialiased, so neighbours meet without a seam. */
    fun cell(c: Canvas, left: Float, top: Float, right: Float, bottom: Float, color: Int) {
        cellFill.color = color
        c.drawRect(left.roundToInt().toFloat(), top, right.roundToInt().toFloat(), bottom, cellFill)
    }

    /** One running value as a gradient through its hours' colours; it fades out where there is no reading. */
    fun sweep(c: Canvas, cells: Cells, top: Float, height: Float, colors: List<Int?>, outline: Int) {
        var last = colors.firstNotNullOfOrNull { it } ?: return
        val hues = colors.map { hue -> hue?.also { last = it } ?: Tokens.withAlpha(last, 0f) }
        sweepFill.shader = LinearGradient(
            cells.centre(0), 0f, cells.centre(maxOf(1, hues.lastIndex)), 0f,
            (hues + hues.takeIf { it.size == 1 }.orEmpty()).toIntArray(), null, Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, top, cells.width, top + height, sweepFill)
        stroke.color = outline
        stroke.strokeWidth = 0.75f * dp
        c.drawRect(0f, top, cells.width, top + height, stroke)
    }

    fun bar(c: Canvas, left: Float, top: Float, right: Float, bottom: Float, color: Int, radius: Float = 0f) {
        fill.color = color
        c.drawRoundRect(left, top, right, bottom, radius, radius, fill)
    }

    fun level(c: Canvas, y: Float, width: Float, color: Int, dashed: Boolean = false) {
        stroke.color = color
        stroke.strokeWidth = dp
        stroke.pathEffect = if (dashed) DashPathEffect(floatArrayOf(2 * dp, 3 * dp), 0f) else null
        c.drawLine(0f, y, width, y, stroke)
        stroke.pathEffect = null
    }

    fun upright(c: Canvas, x: Float, top: Float, bottom: Float, color: Int, widthDp: Float) {
        fill.color = color
        c.drawRect(x - widthDp * dp / 2, top, x + widthDp * dp / 2, bottom, fill)
    }

    fun dot(c: Canvas, x: Float, y: Float, radiusDp: Float, color: Int) {
        fill.color = color
        c.drawCircle(x, y, radiusDp * dp, fill)
    }

    fun ground(c: Canvas, points: List<ForecastPoint>, cells: Cells, top: Float, bottom: Float, shaded: Boolean = true) {
        points.forEachIndexed { i, p ->
            val color = if (shaded && p.isDay == false) palette.night else palette.day
            cell(c, cells.left(i), top, cells.left(i + 1), bottom, color)
        }
    }

    fun temperature(c: Canvas, plot: TempPlot, points: List<ForecastPoint>, comfort: Comfort, widthDp: Float = TEMP_STROKE) {
        stroke.strokeWidth = widthDp * dp
        plot.curve(plot.temps).forEach { piece ->
            val mid = midpoint(points[piece.from].tempF, points[piece.to].tempF) ?: return@forEach
            stroke.color = tempLineArgb(mid, comfort, palette.hot, palette.ink)
            c.drawLine(piece.a.x, piece.a.y, piece.b.x, piece.b.y, stroke)
        }
    }

    /** Heavier where the dew point is outside the full-score band, which is where it costs the hour. */
    fun dewPoint(c: Canvas, plot: TempPlot, points: List<ForecastPoint>, comfort: Comfort) {
        stroke.color = palette.dew
        plot.curve(plot.dews).forEach { piece ->
            val mid = midpoint(points[piece.from].dewPointF, points[piece.to].dewPointF) ?: return@forEach
            val outside = mid > comfort.dewPointIdealF || mid < comfort.dewPointMinIdealF
            stroke.strokeWidth = (if (outside) DEW_OUTSIDE_STROKE else DEW_STROKE) * dp
            c.drawLine(piece.a.x, piece.a.y, piece.b.x, piece.b.y, stroke)
        }
    }

    private fun midpoint(a: Double?, b: Double?) = if (a == null || b == null) null else (a + b) / 2

    fun tempLabels(
        c: Canvas, plot: TempPlot, levels: List<Int>, valueSp: Float, scaleSp: Float, nameDew: Boolean,
        reserved: List<Box> = emptyList(), now: Box? = null,
    ) {
        fun face(ink: Ink) = if (ink == Ink.SCALE) type.medium else type.bold
        fun size(ink: Ink) = if (ink == Ink.SCALE) scaleSp else valueSp
        labelTemps(
            plot, levels, DEW_OUTSIDE_STROKE * dp, 2.5f * dp, 4 * dp, nameDew, reserved, now,
        ) { text, ink -> width(text, size(ink), face(ink)) to capHeight(size(ink)) }.forEach { l ->
            val color = when (l.ink) {
                Ink.TEMP -> palette.hotInk
                Ink.DEW -> palette.dewInk
                Ink.SCALE -> palette.muted
            }
            text(c, l.text, l.box.left, l.box.bottom, size(l.ink), face(l.ink), color, halo = palette.day)
        }
    }

    /** The colour of one hour's score: open, or whatever holds it down. */
    fun scoreColor(p: ForecastPoint, comfort: Comfort): Int {
        if (p.score >= comfort.openScoreMin) return palette.accent
        val factor = limitingFactor(comfort, p) ?: return palette.muted
        val temp = p.tempF
        if (factor != Factor.TEMP || temp == null) return palette.mark(factor)
        return if (isTooCold(temp, comfort)) palette.cold else tempLineArgb(temp, comfort, palette.hot, palette.ink)
    }

    fun scoreBars(
        c: Canvas, points: List<ForecastPoint>, comfort: Comfort, cells: Cells, top: Float, height: Float,
        full: Float, nowIndex: Int, closedAlpha: Float = 1f,
    ) {
        val gap = minOf(0.7f * dp, cells.cell * 0.15f)
        points.forEachIndexed { i, p ->
            val tall = maxOf(4 * dp, (p.score / 100).toFloat() * full)
            val alpha = when {
                i < nowIndex -> PAST_ALPHA
                p.score >= comfort.openScoreMin -> 1f
                else -> closedAlpha
            }
            bar(
                c, cells.left(i) + gap, top + height - tall, cells.left(i + 1) - gap, top + height,
                Tokens.withAlpha(scoreColor(p, comfort), alpha), 1.2f * dp,
            )
        }
    }

    fun rainColumns(
        c: Canvas, points: List<ForecastPoint>, stepMinutes: Int, cells: Cells, bottom: Float, full: Float,
        alpha: Float = 1f, draws: (ForecastPoint) -> Boolean = ::hasRain,
    ): List<Box> = points.mapIndexedNotNull { i, p ->
        if (!draws(p)) return@mapIndexedNotNull null
        val wide = maxOf(2 * dp, cells.cell * 0.86f * Tokens.rainWidth((p.precipIn ?: 0.0) * 60 / stepMinutes))
        val tall = maxOf(2 * dp, ((p.precipProb ?: 0.0) / 100).toFloat() * full)
        val box = Box(cells.centre(i) - wide / 2, bottom - tall, cells.centre(i) + wide / 2, bottom)
        bar(c, box.left, box.top, box.right, box.bottom, Tokens.withAlpha(if (isStorm(p)) palette.storm else palette.rain, alpha))
        box
    }

    private companion object {
        const val CAP_HEIGHT = 0.71f
        const val TEMP_STROKE = 2.6f
        const val DEW_STROKE = 2f
        const val DEW_OUTSIDE_STROKE = 3f
        const val PAST_ALPHA = 0.42f
    }
}

internal fun hasRain(p: ForecastPoint) = (p.precipProb ?: 0.0) > 0 || (p.precipIn ?: 0.0) > 0

internal fun isStorm(p: ForecastPoint) = (p.thunderProb ?: 0.0) >= THUNDER_ALERT_PCT

/** "82% 0.2″", or "storm 82% 0.2″" in a thunder hour. */
internal fun rainText(p: ForecastPoint): String = listOfNotNull(
    "storm".takeIf { isStorm(p) },
    "${(p.precipProb ?: 0.0).roundToInt()}%",
    p.precipIn?.takeIf { it > 0 }?.let(::fmtInches),
).joinToString(" ")

internal fun tempPlotOf(points: List<ForecastPoint>, unit: TempUnit, width: Float, height: Float, padPx: Float,
    temps: Boolean = true, dews: Boolean = true) = TempPlot(
    points.map { p -> p.tempF?.takeIf { temps }?.let(unit::fromF) },
    points.map { p -> p.dewPointF?.takeIf { dews }?.let(unit::fromF) },
    width, height, padPx, minSpan = unit.deltaFromF(10.0),
)

/** Gridlines fall on round tens in °F and fives in °C, which are close to the same spacing. */
internal val TempUnit.gridStep: Int get() = if (this == TempUnit.F) 10 else 5
