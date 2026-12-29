package com.acwindows

import kotlin.math.ceil
import kotlin.math.roundToInt

/** [n] steps laid across [width] as equal cells, each reading at the middle of its cell. */
internal class Cells(val n: Int, val width: Float) {
    val cell = width / n.coerceAtLeast(1)
    fun left(i: Int) = i * cell
    fun centre(i: Int) = (i + 0.5f) * cell
    fun indexAt(x: Float) = (x / cell).toInt().coerceIn(0, (n - 1).coerceAtLeast(0))
}

/** One drawn stretch of a curve, coloured by the readings [from] and [to]. */
internal class CurvePiece(val a: Pt, val b: Pt, val from: Int, val to: Int)

/**
 * Temperature and dew point on one scale, in display units. The scale is the readings' own
 * range plus [padPx] at each end, which is the room their labels need, so nothing is reserved
 * beside the plot.
 */
internal class TempPlot(
    val temps: List<Double?>,
    val dews: List<Double?>,
    val width: Float,
    val height: Float,
    private val padPx: Float,
    minSpan: Double,
) {
    val cells = Cells(maxOf(temps.size, dews.size), width)
    private val low: Double
    private val high: Double
    val isEmpty: Boolean

    init {
        val known = (temps + dews).filterNotNull()
        isEmpty = known.isEmpty()
        val min = known.minOrNull() ?: 0.0
        val max = known.maxOrNull() ?: 0.0
        val slack = ((minSpan - (max - min)) / 2).coerceAtLeast(0.0)
        low = min - slack
        high = max + slack
    }

    fun y(v: Double): Float = (padPx + (high - v) / (high - low) * (height - 2 * padPx)).toFloat()

    /** Multiples of a step that starts at [step] and doubles until gridlines are [minGapPx] apart. */
    fun levels(step: Int, minGapPx: Float): List<Int> {
        if (isEmpty) return emptyList()
        val pxPerUnit = (height - 2 * padPx) / (high - low)
        var s = step
        while (s * pxPerUnit < minGapPx) s *= 2
        val top = high + padPx / pxPerUnit
        val bottom = low - padPx / pxPerUnit
        return generateSequence((ceil(bottom / s) * s).toInt()) { it + s }
            .takeWhile { it < top }.filter { it > bottom }.toList()
    }

    /** The curve through [values], broken at a missing hour and carried flat to the plot's edges. */
    fun curve(values: List<Double?>): List<CurvePiece> = buildList {
        values.forEachIndexed { i, v ->
            if (v == null) return@forEachIndexed
            val here = Pt(cells.centre(i), y(v))
            val prev = values.getOrNull(i - 1)
            val next = values.getOrNull(i + 1)
            if (prev == null) add(CurvePiece(Pt(cells.left(i), here.y), here, i, i))
            if (next == null) add(CurvePiece(here, Pt(cells.left(i + 1), here.y), i, i))
            else add(CurvePiece(here, Pt(cells.centre(i + 1), y(next)), i, i + 1))
        }
    }
}

internal enum class Ink { TEMP, DEW, SCALE }

internal class PlotLabel(val text: String, val value: Double, val ink: Ink, val box: Box)

/** Width and height of a label's glyphs, so placement can be tested without a canvas. */
internal typealias Measure = (text: String, ink: Ink) -> Pair<Float, Float>

/**
 * Every label on a [TempPlot]: each curve's high and low at the hour they fall on, then the
 * scale beside its gridlines. A scale label with nowhere clear is left out; its line stays.
 */
internal fun labelTemps(
    plot: TempPlot, levels: List<Int>, strokePx: Float, gapPx: Float, insetPx: Float, nameDew: Boolean,
    reserved: List<Box> = emptyList(), now: Box? = null, held: Int? = null, measure: Measure,
): List<PlotLabel> {
    val spots = PlotLabels(plot.width, plot.height, gapPx)
    (reserved + listOfNotNull(now)).forEach(spots::avoid)
    (plot.curve(plot.temps) + plot.curve(plot.dews)).forEach { spots.avoidCurve(it.a, it.b, strokePx / 2) }
    levels.forEach { spots.avoidLevel(plot.y(it.toDouble())) }
    val labels = mutableListOf<PlotLabel>()

    fun extremes(values: List<Double?>, ink: Ink, name: String) {
        val known = values.indices.filter { values[it] != null }
        val top = known.maxByOrNull { values[it]!! } ?: return
        val bottom = known.minByOrNull { values[it]!! }!!
        fun mark(i: Int, above: Boolean, prefix: String) {
            if (i == held) return
            val text = "$prefix${values[i]!!.roundToInt()}°"
            val (w, h) = measure(text, ink)
            spots.claim(spots.around(Pt(plot.cells.centre(i), plot.y(values[i]!!)), w, h, above))
                ?.let { labels += PlotLabel(text, values[i]!!, ink, it) }
        }
        mark(top, above = true, name)
        if (values[bottom]!!.roundToInt() != values[top]!!.roundToInt()) mark(bottom, above = false, "")
    }
    extremes(plot.temps, Ink.TEMP, "")
    extremes(plot.dews, Ink.DEW, if (nameDew) "dew " else "")

    levels.forEach { v ->
        val text = "$v°"
        val (w, h) = measure(text, Ink.SCALE)
        spots.claim(spots.beside(plot.y(v.toDouble()), w, h, insetPx, clearOf = now))?.let { labels += PlotLabel(text, v.toDouble(), Ink.SCALE, it) }
    }
    return labels
}

/** Where to centre a tag beside each of evenly spaced bars: on its bar, or spread about their middle when the bars are thinner than the type. */
internal fun tagCentres(barCentres: List<Float>, minPitch: Float): List<Float> {
    val pitch = barCentres.zipWithNext { a, b -> b - a }.firstOrNull() ?: return barCentres
    val middle = (barCentres.first() + barCentres.last()) / 2
    return barCentres.indices.map { middle + (it - barCentres.lastIndex / 2f) * maxOf(pitch, minPitch) }
}
