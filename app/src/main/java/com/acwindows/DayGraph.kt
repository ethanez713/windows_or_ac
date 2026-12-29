package com.acwindows

import android.graphics.Canvas
import android.graphics.Path
import kotlin.math.roundToInt

/**
 * The open day, drawn edge to edge: score, temperature and dew point, the AQI, UV and cloud
 * strips, rain, and one time axis under them all. Built once per size and data; only [draw]
 * runs as the finger moves.
 */
internal class DayGraph(
    private val points: List<ForecastPoint>,
    private val stepMinutes: Int,
    private val comfort: Comfort,
    private val unit: TempUnit,
    private val clock: Clock,
    private val g: GraphPainter,
    private val width: Float,
    private val nowPosition: Float?,
    private val nowLabel: String,
) {
    private val dp = g.dp
    private val palette = g.palette
    val cells = Cells(points.size, width)
    private val nowIndex = nowPosition?.toInt() ?: -1

    private val scoreHeight = SCORE_H * dp
    private val tempTop = scoreHeight
    private val tempHeight = TEMP_H * dp
    private val stripHeight = stripHeight(g)
    private val stripsTop = tempTop + tempHeight + STRIP_GAP * dp
    private val rainTop = stripsTop + 3 * (stripHeight + STRIP_GAP * dp)
    private val rainHeight = RAIN_H * dp
    private val axisTop = rainTop + rainHeight
    private val plot = tempPlotOf(points, unit, width, tempHeight, 11 * dp + g.capHeight(VALUE_SP) / 2)
    private val levels = plot.levels(unit.gridStep, 22 * dp)

    /** Everything, with the hour at [sel] picked out; without one the present is, on today. */
    fun draw(c: Canvas, sel: Int?) {
        val cursor = sel?.let(cells::centre) ?: nowPosition?.let { it * cells.cell }
        drawScore(c)
        at(c, tempTop) { drawTemps(c, sel, cursor) }
        strips.forEachIndexed { i, strip -> at(c, stripsTop + i * (stripHeight + STRIP_GAP * dp)) { drawStrip(c, strip, sel, cursor) } }
        at(c, rainTop) { drawRain(c, sel, cursor) }
        cursor?.let { g.upright(c, it, 0f, scoreHeight, palette.ink, CURSOR_DP) }
        at(c, axisTop) { drawAxis(c, sel, cursor) }
    }

    /** Where the present's line stands, which no label may cross. A dragged line would make them hop, so it doesn't count. */
    private fun nowLine(height: Float): Box? = nowPosition?.let { Box(it * cells.cell - dp, 0f, it * cells.cell + dp, height) }

    private inline fun at(c: Canvas, top: Float, block: () -> Unit) {
        c.save()
        c.translate(0f, top)
        block()
        c.restore()
    }

    private fun marks(c: Canvas, sel: Int?, cursor: Float?, height: Float) {
        if (sel != null) nowPosition?.let { g.upright(c, it * cells.cell, 0f, height, palette.faint, 1f) }
        cursor?.let { g.upright(c, it, 0f, height, palette.ink, CURSOR_DP) }
    }

    private fun drawScore(c: Canvas) {
        g.level(c, scoreHeight - SCORE_FULL * dp * (comfort.openScoreMin / 100).toFloat(), width, palette.faint, dashed = true)
        g.scoreBars(c, points, comfort, cells, 0f, scoreHeight, SCORE_FULL * dp, nowIndex)
    }

    /** A held hour's [value] beside its line, on whichever side has room. */
    private class Held(val text: String, val ink: Int, val box: Box)

    private fun held(text: String, ink: Int, cursor: Float, top: Float): Held {
        val w = g.width(text, VALUE_SP, g.type.bold)
        val right = cursor + HELD_GAP * dp
        val left = if (right + w <= width - 2 * dp) right else cursor - HELD_GAP * dp - w
        return Held(text, ink, Box(left, top, left + w, top + g.capHeight(VALUE_SP)))
    }

    private fun write(c: Canvas, held: Held) =
        g.text(c, held.text, held.box.left, held.box.bottom, VALUE_SP, g.type.bold, held.ink, halo = palette.day)

    /** Temperature over dew point, each level with its curve unless that would stack them on one another. */
    private fun heldReadings(sel: Int, cursor: Float): List<Held> {
        val p = points[sel]
        val h = g.capHeight(VALUE_SP)
        val edge = 3 * dp
        val apart = h + 5 * dp
        fun topAt(v: Double) = (plot.y(v) - h / 2).coerceIn(edge, tempHeight - h - edge)
        var temp = plot.temps[sel]?.let(::topAt)
        var dew = plot.dews[sel]?.let(::topAt)
        if (temp != null && dew != null && dew - temp < apart) {
            temp = ((temp + dew - apart) / 2).coerceIn(edge, tempHeight - h - edge - apart)
            dew = temp + apart
        }
        return listOfNotNull(
            temp?.let { held(unit.deg(p.tempF!!), palette.temperatureInk(p.tempF, comfort), cursor, it) },
            dew?.let { held(unit.deg(p.dewPointF!!), palette.dewInk, cursor, it) },
        )
    }

    private fun drawTemps(c: Canvas, sel: Int?, cursor: Float?) {
        g.ground(c, points, cells, 0f, tempHeight)
        if (plot.isEmpty) {
            message(c, "no temperature readings", tempHeight)
            return
        }
        val top = plot.y(unit.fromF(comfort.tempIdealF)).coerceIn(0f, tempHeight)
        val bottom = plot.y(unit.fromF(comfort.tempMinIdealF)).coerceIn(0f, tempHeight)
        if (bottom > top) g.bar(c, 0f, top, width, bottom, Tokens.withAlpha(palette.accent, 0.09f))
        levels.forEach { g.level(c, plot.y(it.toDouble()), width, palette.grid) }
        cursor?.let { g.upright(c, it, 0f, tempHeight, palette.ink, CURSOR_DP) }
        g.dewPoint(c, plot, points, comfort)
        g.temperature(c, plot, points, comfort)
        val readings = if (sel != null && cursor != null) heldReadings(sel, cursor) else emptyList()
        g.tempLabels(c, plot, comfort, unit, levels, VALUE_SP, SCALE_SP, nameDew = true, reserved = readings.map { it.box }, now = nowLine(tempHeight), held = sel)
        readings.forEach { write(c, it) }
    }

    /** One running value as a bar along the day, its name at the left and a reading at its hour. */
    private class Strip(
        val name: String, val values: List<Double?>, val color: (Int, Double) -> Int, val format: (Double) -> String,
        val showsLow: Boolean = false, val clouds: Path? = null, val under: (Int, Double) -> Int = color,
    )

    private val strips = listOf(
        Strip("AQI", points.map { it.aqi?.toDouble() }, { _, v -> palette.aqiRamp(v) }, { it.roundToInt().toString() }, showsLow = true),
        Strip("UV", points.map { it.uvIndex }, { _, v -> palette.uvRamp(v) }, { it.roundToInt().toString() }),
        Strip(
            "cloud", points.map { it.cloudPct }, { i, _ -> CloudRamp.sky(points[i].isDay) }, { "${it.roundToInt()}%" },
            clouds = g.clouds(cells, stripHeight, points.map { it.cloudPct }), under = { i, v -> CloudRamp.average(points[i].isDay, v) },
        ),
    )

    private fun drawStrip(c: Canvas, strip: Strip, sel: Int?, cursor: Float?) {
        val inset = STRIP_INSET * dp
        g.sweep(c, cells, inset, width - inset, 0f, stripHeight, points.indices.map { i -> strip.values[i]?.let { strip.color(i, it) } }) {
            strip.clouds?.let { g.shape(c, it, CloudRamp.CLOUD) }
        }
        marks(c, sel, cursor, stripHeight)
        val cap = g.capHeight(STRIP_SP)
        val top = (stripHeight - cap) / 2
        val spots = PlotLabels(width, stripHeight, 3 * dp)
        val now = nowLine(stripHeight)?.also(spots::avoid)
        fun write(text: String, candidates: (Float) -> List<Float>) {
            val w = g.width(text, STRIP_SP, g.type.bold)
            val box = spots.claim(candidates(w).map { Box(it, top, it + w, top + cap) }) ?: return
            val i = cells.indexAt((box.left + box.right) / 2)
            val under = strip.values[i]?.let { strip.under(i, it) } ?: palette.alt
            g.text(c, text, box.left, box.bottom, STRIP_SP, g.type.bold, palette.inkOn(under), halo = under)
        }
        write(strip.name) { listOfNotNull(inset + 5 * dp, now?.let { it.right + 4 * dp }) }
        val known = strip.values.indices.filter { strip.values[it] != null }
        val shown = when {
            known.isEmpty() -> { write("no readings") { w -> listOf((width - w) / 2) }; return }
            sel != null -> listOf(sel).filter { it in known }
            else -> listOfNotNull(
                known.maxBy { strip.values[it]!! },
                known.minBy { strip.values[it]!! }.takeIf { strip.showsLow },
            ).distinctBy { strip.format(strip.values[it]!!) }
        }
        shown.forEach { i ->
            write(strip.format(strip.values[i]!!)) { w ->
                val left = (cells.centre(i) - w / 2).coerceIn(inset + 5 * dp, width - w - inset - 5 * dp)
                (0..SLIDES).flatMap { listOf(left + it * 4 * dp, left - it * 4 * dp) }
            }
        }
    }

    private fun drawRain(c: Canvas, sel: Int?, cursor: Float?) {
        g.ground(c, points, cells, 0f, rainHeight)
        g.level(c, rainHeight / 2, width, palette.grid)
        val columns = g.rainColumns(c, points, stepMinutes, cells, rainHeight, rainHeight)
        marks(c, sel, cursor, rainHeight)

        val spots = PlotLabels(width, rainHeight, 2.5f * dp)
        columns.forEach(spots::avoid)
        nowLine(rainHeight)?.let(spots::avoid)
        spots.avoidLevel(rainHeight / 2)
        val held = if (sel != null && cursor != null && (points[sel].precipProb != null || points[sel].precipIn != null)) {
            val h = g.capHeight(VALUE_SP)
            val summit = rainHeight - ((points[sel].precipProb ?: 0.0) / 100).toFloat() * rainHeight
            val ink = if (isStorm(points[sel])) palette.storm else palette.rainInk
            held(rainText(points[sel]), ink, cursor, (summit - h / 2).coerceIn(3 * dp, rainHeight - h - 3 * dp))
        } else null
        held?.let { spots.avoid(it.box) }
        val wet = points.indices.filter { hasRain(points[it]) }
        if (points.all { it.precipProb == null && it.precipIn == null }) {
            message(c, "no rain readings", rainHeight)
        } else if (wet.isEmpty()) {
            if (held == null) message(c, "no rain in ${(points.size * stepMinutes + 59) / 60} h", rainHeight)
        } else if (held == null || sel != wet.maxWith(compareBy({ points[it].precipProb ?: 0.0 }, { points[it].precipIn ?: 0.0 }))) {
            val peak = wet.maxWith(compareBy({ points[it].precipProb ?: 0.0 }, { points[it].precipIn ?: 0.0 }))
            val text = rainText(points[peak])
            val w = g.width(text, VALUE_SP, g.type.bold)
            val h = g.capHeight(VALUE_SP)
            val summit = rainHeight - ((points[peak].precipProb ?: 0.0) / 100).toFloat() * rainHeight
            val ink = if (isStorm(points[peak])) palette.storm else palette.rainInk
            val box = spots.claim(spots.around(Pt(cells.centre(peak), summit), w, h, above = true))
            if (box != null) {
                g.text(c, text, box.left, box.bottom, VALUE_SP, g.type.bold, ink, halo = palette.day)
            } else {
                val on = if (isStorm(points[peak])) palette.storm else palette.rain
                val left = (cells.centre(peak) - w / 2).coerceIn(4 * dp, width - w - 4 * dp)
                val inside = Box(left, summit + 4 * dp, left + w, summit + 4 * dp + h)
                spots.avoid(inside)
                val pad = 3 * dp
                g.bar(c, inside.left - pad, inside.top - pad, inside.right + pad, inside.bottom + pad, on, radius = pad)
                g.text(c, text, left, inside.bottom, VALUE_SP, g.type.bold, palette.inkOn(on))
            }
        }
        scaleLabel(c, spots, "rain 100%", 0f)
        scaleLabel(c, spots, "50%", rainHeight / 2)
        held?.let { write(c, it) }
    }

    private fun scaleLabel(c: Canvas, spots: PlotLabels, text: String, y: Float) {
        val w = g.width(text, SCALE_SP, g.type.medium)
        val h = g.capHeight(SCALE_SP)
        val box = spots.claim(spots.beside(y, w, h, 4 * dp, belowFirst = true, clearOf = nowLine(rainHeight))) ?: return
        g.text(c, text, box.left, box.bottom, SCALE_SP, g.type.medium, palette.muted, halo = palette.night)
    }

    private fun message(c: Canvas, text: String, height: Float) {
        val w = g.width(text, SCALE_SP, g.type.medium)
        g.text(c, text, (width - w) / 2, (height + g.capHeight(SCALE_SP)) / 2, SCALE_SP, g.type.medium, palette.muted, halo = palette.night)
    }

    private fun drawAxis(c: Canvas, sel: Int?, cursor: Float?) {
        val baseline = (axisHeight(g) + g.capHeight(VALUE_SP)) / 2
        var taken: ClosedFloatingPointRange<Float>? = null
        if (cursor != null) {
            val text = sel?.let { clock.compact(minutesOf(points[it].time)) } ?: nowLabel
            val w = g.width(text, VALUE_SP, g.type.bold)
            val left = (cursor - w / 2).coerceIn(4 * dp, width - w - 4 * dp)
            g.text(c, text, left, baseline, VALUE_SP, g.type.bold, palette.ink)
            taken = left - 5 * dp..left + w + 5 * dp
        }
        axisTicks(points, clock, cells, 4 * dp, 5 * dp, taken) { g.width(it, SCALE_SP, g.type.medium) }
            .forEach { (x, text) -> g.text(c, text, x, baseline, SCALE_SP, g.type.medium, palette.muted) }
    }

    companion object {
        private const val SCORE_H = 46f
        private const val SCORE_FULL = 42f
        private const val TEMP_H = 148f
        private const val RAIN_H = 52f
        private const val VALUE_SP = 13f
        private const val SCALE_SP = 12f
        private const val STRIP_SP = 11.5f
        private const val STRIP_GAP = 3f

        /** Keeps a bar's round ends off the card's edge; its hours still line up with the axis. */
        private const val STRIP_INSET = 5f
        private const val CURSOR_DP = 1.2f
        private const val HELD_GAP = 5f
        private const val SLIDES = 40

        private fun stripHeight(g: GraphPainter) = maxOf(12 * g.dp, g.capHeight(STRIP_SP) + 4 * g.dp)
        private fun axisHeight(g: GraphPainter) = maxOf(17 * g.dp, g.capHeight(VALUE_SP) + 8 * g.dp)

        fun heightPx(g: GraphPainter): Float =
            (SCORE_H + TEMP_H + RAIN_H + 4 * STRIP_GAP) * g.dp + 3 * stripHeight(g) + axisHeight(g)
    }
}

/**
 * Hour labels (left end, text) at the left edge of their hours, as closely spaced as fit
 * without touching: every 1, 3, 6 or 12 hours. [taken] is the stretch the bold time holds.
 */
internal fun axisTicks(
    points: List<ForecastPoint>, clock: Clock, cells: Cells, inset: Float, gap: Float,
    taken: ClosedFloatingPointRange<Float>?, label: (ForecastPoint) -> String = { clock.short(minutesOf(it.time)) },
    measure: (String) -> Float,
): List<Pair<Float, String>> {
    class Tick(val left: Float, val right: Float, val text: String)
    fun ticks(everyHours: Int) = points.mapIndexedNotNull { i, p ->
        if (minutesOf(p.time) % (everyHours * 60) != 0) return@mapIndexedNotNull null
        val text = label(p)
        val w = measure(text)
        val left = (cells.left(i) - w / 2).coerceIn(inset, maxOf(inset, cells.width - w - inset))
        Tick(left, left + w, text)
    }
    val step = listOf(1, 3, 6, 12, 24)
    val fitting = step.map(::ticks).firstOrNull { row -> row.zipWithNext().all { (a, b) -> b.left - a.right >= 2 * gap } }
        ?: return emptyList()
    return fitting.filter { t -> taken == null || t.right < taken.start || t.left > taken.endInclusive }.map { it.left to it.text }
}
