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

    /** Through each hour's colour at the middle of its cell, clear where an hour has none; null when none has. */
    private fun gradient(cells: Cells, colors: List<Int?>): LinearGradient? {
        var last = colors.firstNotNullOfOrNull { it } ?: return null
        val hues = colors.map { hue -> hue?.also { last = it } ?: Tokens.withAlpha(last, 0f) }
        val stops = hues.zipWithNext().flatMap { (a, b) -> (0 until BLEND_STEPS).map { Tokens.blend(a, b, it / BLEND_STEPS.toFloat()) } } + hues.last()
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

    /** Orange, turning red toward the comfort settings' hot mark and ice blue toward the cold one. Outside the full-score band it carries that weather's texture. */
    fun temperature(c: Canvas, plot: TempPlot, points: List<ForecastPoint>, comfort: Comfort, widthDp: Float = TEMP_STROKE) {
        val curve = plot.curve(plot.temps)
        if (curve.isEmpty()) return
        stroke.strokeWidth = widthDp * dp
        stroke.color = Palette.BLACK
        stroke.shader = gradient(plot.cells, points.map { p -> p.tempF?.let { temperatureColor(it, comfort) } })
        c.drawPath(pathOf(curve), stroke)
        stroke.shader = null
        beads(c, plot, plot.temps) { i ->
            points[i].tempF?.let { t ->
                when {
                    t > comfort.tempIdealF -> Condition.HOT to temperatureColor(t, comfort)
                    t < comfort.tempMinIdealF -> Condition.COLD to temperatureColor(t, comfort)
                    else -> null
                }
            }
        }
    }

    fun temperatureColor(tempF: Double, comfort: Comfort): Int {
        val toHot = 1 - (comfort.tempLineHotF - tempF) / TURN_F
        val toCold = 1 - (tempF - comfort.tempLineColdF) / TURN_F
        return if (toHot >= toCold) Tokens.blend(palette.hot, palette.red, toHot.coerceIn(0.0, 1.0).toFloat())
            else Tokens.blend(palette.hot, palette.cold, toCold.coerceIn(0.0, 1.0).toFloat())
    }

    /** Dotted while the dew point is inside the full-score band; solid outside it, where it costs the hour. */
    fun dewPoint(c: Canvas, plot: TempPlot, points: List<ForecastPoint>, comfort: Comfort) {
        val (outside, inside) = plot.curve(plot.dews).partition { piece ->
            val mid = midpoint(points[piece.from].dewPointF, points[piece.to].dewPointF)
            mid != null && (mid > comfort.dewPointIdealF || mid < comfort.dewPointMinIdealF)
        }
        stroke.color = palette.dew
        stroke.strokeWidth = DEW_STROKE * dp
        stroke.pathEffect = DashPathEffect(floatArrayOf(0.8f * dp, 3.8f * dp), 0f)
        c.drawPath(pathOf(inside), stroke)
        stroke.pathEffect = null
        c.drawPath(pathOf(outside), stroke)
        beads(c, plot, plot.dews) { i -> if ((points[i].dewPointF ?: 0.0) > comfort.dewPointIdealF) Condition.HUMID to palette.dew else null }
    }

    private fun pathOf(pieces: List<CurvePiece>) = Path().apply {
        pieces.forEachIndexed { i, piece ->
            if (i == 0 || pieces[i - 1].b != piece.a) moveTo(piece.a.x, piece.a.y)
            lineTo(piece.b.x, piece.b.y)
        }
    }

    /** A texture's mark on a disc of its line's colour, every [BEAD_PITCH] or so along the hours [kind] names. */
    private fun beads(c: Canvas, plot: TempPlot, values: List<Double?>, kind: (Int) -> Pair<Condition, Int>?) {
        var last = -BEAD_PITCH * dp / 2
        values.forEachIndexed { i, v ->
            val x = plot.cells.centre(i)
            if (v == null || x - last < BEAD_PITCH * dp || x + BEAD * dp > plot.width) return@forEachIndexed
            val (condition, color) = kind(i) ?: return@forEachIndexed
            last = x
            fill.color = color
            c.drawCircle(x, plot.y(v), BEAD * dp / 2, fill)
            textures.draw(c, condition, x, plot.y(v), BEAD * dp * 0.68f, palette.textureOn(color))
        }
    }

    private fun midpoint(a: Double?, b: Double?) = if (a == null || b == null) null else (a + b) / 2

    fun tempLabels(
        c: Canvas, plot: TempPlot, comfort: Comfort, unit: TempUnit, levels: List<Int>, valueSp: Float, scaleSp: Float, nameDew: Boolean,
        reserved: List<Box> = emptyList(), now: Box? = null,
    ) {
        fun face(ink: Ink) = if (ink == Ink.SCALE) type.medium else type.bold
        fun size(ink: Ink) = if (ink == Ink.SCALE) scaleSp else valueSp
        labelTemps(
            plot, levels, BEAD * dp, 2.5f * dp, 4 * dp, nameDew, reserved, now,
        ) { text, ink -> width(text, size(ink), face(ink)) to capHeight(size(ink)) }.forEach { l ->
            val color = when (l.ink) {
                Ink.TEMP -> temperatureInk(l.value, comfort, unit)
                Ink.DEW -> palette.dewInk
                Ink.SCALE -> palette.muted
            }
            text(c, l.text, l.box.left, l.box.bottom, size(l.ink), face(l.ink), color, halo = palette.day)
        }
    }

    private fun temperatureInk(value: Double, comfort: Comfort, unit: TempUnit) = when {
        value >= unit.fromF(comfort.tempLineHotF) -> palette.red
        value <= unit.fromF(comfort.tempLineColdF) -> palette.coldInk
        else -> palette.hotInk
    }

    /** The colour of one hour's score: open, or whatever holds it down. */
    fun scoreColor(p: ForecastPoint, comfort: Comfort): Int =
        palette.fill(conditionOf(p, comfort), veryHot = (p.tempF ?: 0.0) >= comfort.tempLineHotF)

    /** A closed hour is never shorter than its own texture, so the reason shows even at a score of 0. */
    fun scoreBars(
        c: Canvas, points: List<ForecastPoint>, comfort: Comfort, cells: Cells, top: Float, height: Float, full: Float, nowIndex: Int,
    ) {
        val gap = minOf(dp, cells.cell * 0.13f)
        val wide = cells.cell - 2 * gap
        val floor = minOf(wide, TEXTURE_MAX * dp) + 2 * dp
        val conditions = points.map { conditionOf(it, comfort) }
        val bars = points.mapIndexed { i, p ->
            val tall = maxOf(floor, (p.score / 100).toFloat() * full)
            Box(cells.left(i) + gap, top + height - tall, cells.left(i + 1) - gap, top + height)
        }
        fun alphaAt(i: Int) = if (i < nowIndex) PAST_ALPHA else 1f
        bars.forEachIndexed { i, b -> bar(c, b.left, b.top, b.right, b.bottom, Tokens.withAlpha(scoreColor(points[i], comfort), alphaAt(i)), minOf(wide / 2, 3 * dp)) }

        val perMark = ceil(TEXTURE_MIN * dp / wide).toInt()
        bars.indices.chunked(perMark).forEach { hours ->
            val condition = conditions[hours.first()]
            if (hours.size < perMark || hours.any { conditions[it] != condition }) return@forEach
            val ink = Tokens.withAlpha(palette.textureOn(scoreColor(points[hours.first()], comfort)), alphaAt(hours.first()))
            stack(c, condition, Box(bars[hours.first()].left, hours.maxOf { bars[it].top }, bars[hours.last()].right, top + height), ink)
        }
    }

    /** [condition]'s mark repeated up [box] from its foot, as many as fit whole. */
    private fun stack(c: Canvas, condition: Condition, box: Box, ink: Int) {
        val size = minOf(box.right - box.left, TEXTURE_MAX * dp) * 0.8f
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
        const val PAST_ALPHA = 0.5f
        const val BLEND_STEPS = 4
        const val CLOUD_SPACING = 2.4f

        /** The line starts to turn this many degrees short of its hot or cold mark. */
        const val TURN_F = 8.0
        const val BEAD = 9f
        const val BEAD_PITCH = 38f

        /** The widths of bar, in dp, a texture fills: under the first it cannot be made out. */
        const val TEXTURE_MIN = 5f
        const val TEXTURE_MAX = 10f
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
