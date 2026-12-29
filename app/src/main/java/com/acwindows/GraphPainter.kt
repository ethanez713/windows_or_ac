package com.acwindows

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.ceil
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
    private val textures = Textures()
    private val capsule = Path()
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

    /**
     * One running value as a capsule from [left] to [right], a gradient through its hours'
     * colours. Where there is no reading it is bare track. [over] draws on it, inside its ends.
     */
    fun sweep(
        c: Canvas, cells: Cells, left: Float, right: Float, top: Float, height: Float, colors: List<Int?>, over: () -> Unit = {},
    ) {
        val round = height / 2
        bar(c, left, top, right, top + height, palette.alt, round)
        sweepFill.shader = gradient(cells, colors) ?: return
        c.drawRoundRect(left, top, right, top + height, round, round, sweepFill)
        c.save()
        capsule.rewind()
        capsule.addRoundRect(RectF(left, top, right, top + height), round, round, Path.Direction.CW)
        c.clipPath(capsule)
        over()
        c.restore()
        stroke.color = palette.grid
        stroke.strokeWidth = 0.75f * dp
        c.drawRoundRect(left, top, right, top + height, round, round, stroke)
    }

    /**
     * Through each hour's colour at the middle of its cell, clear where an hour has none; null
     * when none has. A [brisk] one turns within the middle of the gap between two hours: a fade
     * between opposite hues passes through grey.
     */
    private fun gradient(cells: Cells, colors: List<Int?>, brisk: Boolean = false): LinearGradient? {
        var last = colors.firstNotNullOfOrNull { it } ?: return null
        val hues = colors.map { hue -> hue?.also { last = it } ?: Tokens.withAlpha(last, 0f) }
        val steps = if (brisk) BRISK_STEPS else EVEN_STEPS
        val stops = hues.zipWithNext().flatMap { (a, b) -> steps.map { Tokens.blend(a, b, it) } } + hues.last()
        return LinearGradient(
            cells.centre(0), 0f, cells.centre(maxOf(1, hues.lastIndex)), 0f,
            (stops + stops.takeIf { it.size == 1 }.orEmpty()).toIntArray(), null, Shader.TileMode.CLAMP,
        )
    }

    /** The clouds of a [CloudRamp], as one shape to draw over its sky. */
    fun clouds(cells: Cells, height: Float, coverPct: List<Double?>) = Path().apply {
        CloudRamp.halftone(cells, height, CLOUD_SPACING * dp, coverPct) { x, y, r -> addCircle(x, y, r, Path.Direction.CW) }
    }

    fun shape(c: Canvas, path: Path, color: Int) {
        fill.color = color
        c.drawPath(path, fill)
    }

    /** Each closed stretch's texture along a bar, wherever a whole mark fits inside it. */
    fun textureAlong(c: Canvas, cells: Cells, conditions: List<Condition>, left: Float, right: Float, centreY: Float, size: Float) {
        var x = left + size
        while (x < right - size / 2) {
            val here = conditions[cells.indexAt(x)]
            if (conditions[cells.indexAt(x - size / 2)] == here && conditions[cells.indexAt(x + size / 2)] == here) {
                textures.draw(c, here, x, centreY, size, palette.textureOn(palette.fill(here)))
            }
            x += size * 1.9f
        }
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

    /** Always solid: its colour alone says which side of the comfort settings' hot and cold marks it is on. */
    fun temperature(c: Canvas, plot: TempPlot, points: List<ForecastPoint>, comfort: Comfort, widthDp: Float = TEMP_STROKE) {
        val path = pathOf(plot.curve(plot.temps))
        fun traced(width: Float, colors: (Double) -> Int) {
            stroke.color = Palette.BLACK
            stroke.strokeWidth = width * dp
            stroke.shader = gradient(plot.cells, points.map { p -> p.tempF?.let(colors) }, brisk = true)
            c.drawPath(path, stroke)
            stroke.shader = null
        }
        if (palette.frostEdge != 0) traced(widthDp + FROST_EDGE) {
            if (it <= comfort.tempLineColdF) palette.frostEdge else Tokens.withAlpha(palette.frostEdge, 0f)
        }
        traced(widthDp) { palette.temperature(it, comfort) }
    }

    /** Solid inside the full-score band, dotted where it costs the hour. */
    fun dewPoint(c: Canvas, plot: TempPlot, points: List<ForecastPoint>, comfort: Comfort) {
        stroke.color = palette.dew
        stroke.strokeWidth = DEW_STROKE * dp
        val comfortable = comfort.dewPointMinIdealF..comfort.dewPointIdealF
        val (solid, dotted) = plot.curve(plot.dews).partition { piece ->
            midpoint(points[piece.from].dewPointF, points[piece.to].dewPointF).let { it == null || it in comfortable }
        }
        c.drawPath(pathOf(solid), stroke)
        stroke.pathEffect = DashPathEffect(FloatArray(DEW_DOT.size) { DEW_DOT[it] * dp }, 0f)
        c.drawPath(pathOf(dotted), stroke)
        stroke.pathEffect = null
    }

    private fun pathOf(pieces: List<CurvePiece>) = Path().apply {
        pieces.forEachIndexed { i, piece ->
            if (i == 0 || pieces[i - 1].b != piece.a) moveTo(piece.a.x, piece.a.y)
            lineTo(piece.b.x, piece.b.y)
        }
    }

    private fun midpoint(a: Double?, b: Double?) = if (a == null || b == null) null else (a + b) / 2

    fun tempLabels(
        c: Canvas, plot: TempPlot, comfort: Comfort, unit: TempUnit, levels: List<Int>, valueSp: Float, scaleSp: Float, nameDew: Boolean,
        reserved: List<Box> = emptyList(), now: Box? = null,
        held: Int? = null,
    ) {
        fun face(ink: Ink) = if (ink == Ink.SCALE) type.medium else type.bold
        fun size(ink: Ink) = if (ink == Ink.SCALE) scaleSp else valueSp
        labelTemps(
            plot, levels, TEMP_STROKE * dp, 2.5f * dp, 4 * dp, nameDew, reserved, now, held,
        ) { text, ink -> width(text, size(ink), face(ink)) to capHeight(size(ink)) }.forEach { l ->
            val color = when (l.ink) {
                Ink.TEMP -> palette.temperatureInk(unit.toF(l.value), comfort)
                Ink.DEW -> palette.dewInk
                Ink.SCALE -> palette.muted
            }
            text(c, l.text, l.box.left, l.box.bottom, size(l.ink), face(l.ink), color, halo = palette.day)
        }
    }

    /** The colour of one hour's score: open, or whatever holds it down. */
    fun scoreColor(p: ForecastPoint, comfort: Comfort): Int =
        palette.fill(conditionOf(p, comfort), veryHot = (p.tempF ?: 0.0) >= comfort.tempLineHotF)

    /** A closed hour keeps a stub tall enough for a small mark; at a score of 0 it is also greyed. */
    fun scoreBars(
        c: Canvas, points: List<ForecastPoint>, comfort: Comfort, cells: Cells, top: Float, height: Float, full: Float, nowIndex: Int,
    ) {
        val gap = minOf(dp, cells.cell * 0.13f)
        val wide = cells.cell - 2 * gap
        val floor = CLOSED_FLOOR * dp
        val conditions = points.map { conditionOf(it, comfort) }
        val bars = points.mapIndexed { i, p ->
            val tall = maxOf(floor, (p.score / 100).toFloat() * full)
            Box(cells.left(i) + gap, top + height - tall, cells.left(i + 1) - gap, top + height)
        }
        fun alphaAt(i: Int) = if (i < nowIndex) PAST_ALPHA else 1f
        val colors = points.map { p ->
            val color = scoreColor(p, comfort)
            if (p.score.roundToInt() > 0) color else Tokens.desaturate(color, SPENT_DESATURATION)
        }
        bars.forEachIndexed { i, b -> bar(c, b.left, b.top, b.right, b.bottom, Tokens.withAlpha(colors[i], alphaAt(i)), minOf(wide / 2, 3 * dp)) }

        val perMark = ceil(TEXTURE_MIN * dp / wide).toInt()
        bars.indices.chunked(perMark).forEach { hours ->
            val condition = conditions[hours.first()]
            if (hours.size < perMark || hours.any { conditions[it] != condition }) return@forEach
            val ink = Tokens.withAlpha(palette.textureOn(colors[hours.first()]), alphaAt(hours.first()))
            stack(c, condition, Box(bars[hours.first()].left, hours.maxOf { bars[it].top }, bars[hours.last()].right, top + height), ink)
        }
    }

    /** [condition]'s mark repeated up [box] from its foot, as many as fit whole. */
    private fun stack(c: Canvas, condition: Condition, box: Box, ink: Int) {
        val size = minOf(minOf(box.right - box.left, TEXTURE_MAX * dp) * 0.8f, (box.bottom - box.top) * 0.75f)
        if (size < TEXTURE_SMALLEST * dp) return
        val pitch = size * 1.3f
        var y = box.bottom - pitch / 2 - 0.5f * dp
        while (y - size / 2 >= box.top) {
            textures.draw(c, condition, (box.left + box.right) / 2, y, size, ink)
            y -= pitch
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
        val condition = if (isStorm(p)) Condition.STORM else Condition.RAIN
        val color = palette.fill(condition)
        bar(c, box.left, box.top, box.right, box.bottom, Tokens.withAlpha(color, alpha), minOf(wide / 2, 2 * dp))
        if (wide >= TEXTURE_MIN * dp) stack(c, condition, box, Tokens.withAlpha(palette.textureOn(color), alpha))
        box
    }

    private companion object {
        const val CAP_HEIGHT = 0.71f
        const val TEMP_STROKE = 2.6f
        const val DEW_STROKE = 2.2f
        const val FROST_EDGE = 2f
        const val PAST_ALPHA = 0.5f
        val EVEN_STEPS = listOf(0f, 0.25f, 0.5f, 0.75f)
        val BRISK_STEPS = listOf(0f, 0f, 0.5f, 1f)
        const val CLOUD_SPACING = 2.4f

        /** On and off lengths in dp. */
        val DEW_DOT = floatArrayOf(0.4f, 4.4f)

        /** The widths of bar, in dp, a texture fills: under the first it cannot be made out. */
        const val TEXTURE_MIN = 5f
        const val TEXTURE_MAX = 10f
        const val TEXTURE_SMALLEST = 3f
        const val CLOSED_FLOOR = 5f
        const val SPENT_DESATURATION = 0.45f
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
