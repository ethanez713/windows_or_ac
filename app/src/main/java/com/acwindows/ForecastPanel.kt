package com.acwindows

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * The widget's panel: the open day's graph for the hours ahead, under one line of readings.
 * A bitmap because RemoteViews cannot draw vectors. The panel covers the whole card, so it
 * is clipped to the card's corners.
 */
object ForecastPanel {
    const val CORNER_DP = 18f

    /** Below either of these the strips under the score go and the scale thins to every other line. */
    private const val ROOMY_WIDTH = 240f
    private const val ROOMY_HEIGHT = 140f

    private const val HEADER_H = 24f
    private const val SCORE_H = 14f
    private const val STRIP_H = 7f
    private const val TEXT_SP = 12f
    private const val STALE_MS = 60 * 60_000L

    fun render(
        context: Context,
        s: Snapshot,
        cfg: AppConfig,
        place: String,
        widget: ForecastWidgetConfig,
        unit: TempUnit,
        clock: Clock,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        dark: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): Bitmap {
        val bmp = Bitmap.createBitmap(widthPx.coerceAtLeast(160), heightPx.coerceAtLeast(90), Bitmap.Config.ARGB_8888)
        val position = nowBarPos(s.firstHourMs, nowMs) ?: 0.0
        val start = position.toInt().coerceIn(0, (s.scores.size - 1).coerceAtLeast(0))
        val points = s.points().drop(start).take(widget.hours)
        if (points.isEmpty()) return bmp
        val g = GraphPainter(Tokens.of(dark), GraphType(context), density, density * widget.textScalePct / WIDGET_BASE_SCALE)
        Panel(context, bmp, g, s, points, cfg.comfort, place, widget, unit, clock, (position - start).toFloat(), nowMs).draw()
        return bmp
    }

    /** The text-size setting that draws the panel's type at its designed size. */
    private const val WIDGET_BASE_SCALE = 130f

    private class Panel(
        val context: Context, val bmp: Bitmap, val g: GraphPainter, val s: Snapshot, val points: List<ForecastPoint>,
        val comfort: Comfort, val place: String, val widget: ForecastWidgetConfig, val unit: TempUnit, val clock: Clock,
        val nowPosition: Float, val nowMs: Long,
    ) {
        val c = Canvas(bmp)
        val dp = g.dp
        val palette = g.palette
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        val cells = Cells(points.size, w)
        val roomy = w >= ROOMY_WIDTH * dp && h >= ROOMY_HEIGHT * dp

        fun draw() {
            c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w, h), CORNER_DP * dp, CORNER_DP * dp, Path.Direction.CW) })
            val strips = strips()
            val axisH = maxOf(18 * dp, g.capHeight(TEXT_SP) + 10 * dp)
            val stripsH = strips.sumOf { (it.height + 2) * dp.toDouble() }.toFloat() + if (strips.isEmpty()) 0f else 2 * dp
            val top = maxOf(HEADER_H * dp, g.capHeight(TEXT_SP + 1) + 14 * dp)
            val bottom = h - axisH - stripsH
            c.save()
            c.translate(0f, top)
            drawPlot(bottom - top)
            c.restore()
            var y = bottom + 4 * dp
            strips.forEach { strip ->
                points.forEachIndexed { i, p ->
                    strip.color(p)?.let { g.cell(c, cells.left(i), y, cells.left(i + 1) - strip.gap, y + strip.height * dp, it) }
                }
                y += (strip.height + 2) * dp
            }
            g.upright(c, nowPosition * cells.cell, top, bottom, palette.ink, 1f)
            drawHeader(top)
            drawAxis(axisH)
            icon(R.drawable.ic_refresh, w - 20 * dp, h - 18 * dp, 12f, palette.muted)
        }

        private class Strip(val height: Float, val gap: Float = 0f, val color: (ForecastPoint) -> Int?)

        private fun strips(): List<Strip> = buildList {
            if (widget.showScore) add(Strip(SCORE_H, gap = if (cells.cell > 4 * dp) dp else 0f) { p ->
                Tokens.withAlpha(g.scoreColor(p, comfort), if (p.score >= comfort.openScoreMin) 1f else 0.45f)
            })
            if (roomy) {
                if (widget.showAqi) add(Strip(STRIP_H) { p -> p.aqi?.let(palette::aqiBand) })
                if (widget.showUv) add(Strip(STRIP_H) { p -> p.uvIndex?.let(palette::uvBand) })
                if (widget.showCloud) add(Strip(STRIP_H) { p -> p.cloudPct?.let(palette::cloudBand) })
            }
        }

        private fun drawPlot(height: Float) {
            if (widget.showDayNight) points.forEachIndexed { i, p ->
                if (p.isDay == false) g.cell(c, cells.left(i), 0f, cells.left(i + 1), height, palette.night)
            }
            val plot = tempPlotOf(
                points, unit, w, height, 8 * dp + g.capHeight(TEXT_SP) / 2, widget.showTemp, widget.showDew,
            )
            val levels = levelsOf(plot, height)
            levels.forEach { g.level(c, plot.y(it.toDouble()), w, palette.line) }
            val columns = if (!widget.showRain) emptyList() else g.rainColumns(c, points, 60, cells, height, height, alpha = 0.6f) { p ->
                hasRain(p) && !(widget.hideUnlikelyRain && (p.precipProb ?: 0.0) < comfort.rainProbIdeal && (p.precipIn ?: 0.0) <= 0)
            }
            if (widget.showDew) g.dewPoint(c, plot, points, comfort)
            if (widget.showTemp) g.temperature(c, plot, points, comfort, widthDp = 2.4f)
            val rainLabel = if (columns.isEmpty()) null else drawRainPeak(height, plot)
            g.tempLabels(c, plot, levels, TEXT_SP, TEXT_SP, nameDew = false, reserved = listOfNotNull(rainLabel), now = nowLine(height))
        }

        /** A small widget has room for two lines, the mild and the hot; a day that reaches neither gets round ones. */
        private fun levelsOf(plot: TempPlot, height: Float): List<Int> {
            val spacing = g.capHeight(TEXT_SP) + 8 * dp
            if (roomy) return plot.levels(unit.gridStep, spacing)
            val landmarks = if (unit == TempUnit.F) listOf(60, 80) else listOf(15, 25)
            return landmarks.filter { plot.y(it.toDouble()) in 0f..height }.ifEmpty { plot.levels(unit.gridStep * 2, spacing) }
        }

        private fun nowLine(height: Float) = Box(nowPosition * cells.cell - dp, 0f, nowPosition * cells.cell + dp, height)

        /** The wettest hour's chance and depth, standing on the plot's floor by its column. */
        private fun drawRainPeak(height: Float, plot: TempPlot): Box? {
            val peak = points.maxWith(compareBy({ it.precipProb ?: 0.0 }, { it.precipIn ?: 0.0 }))
            val text = rainText(peak)
            val spots = PlotLabels(w, height, 2.5f * dp)
            (plot.curve(plot.temps) + plot.curve(plot.dews)).forEach { spots.avoidCurve(it.a, it.b, 1.5f * dp) }
            spots.avoid(nowLine(height))
            val textW = g.width(text, TEXT_SP, g.type.bold)
            val summit = height - ((peak.precipProb ?: 0.0) / 100).toFloat() * height
            val at = Pt(cells.centre(points.indexOf(peak)), summit)
            val box = spots.claim(spots.around(at, textW, g.capHeight(TEXT_SP), above = true)) ?: return null
            g.text(
                c, text, box.left, box.bottom, TEXT_SP, g.type.bold,
                if (isStorm(peak)) palette.storm else palette.rainInk, halo = palette.panel,
            )
            return box
        }

        /** The place, temperature and score on the right; then as many of the other readings as fit, most useful first. */
        private fun drawHeader(height: Float) {
            val baseline = (height + g.capHeight(TEXT_SP + 1)) / 2 + dp
            val now = points.first()
            val scoreInk = if (now.score >= comfort.openScoreMin) palette.accentInk
                else limitingFactor(comfort, now)?.let { palette.ink(it, isTooCold(now.tempF, comfort)) } ?: palette.muted
            val score = now.score.roundToInt().toString()
            val facts = "${(s.tempF ?: now.tempF)?.let(unit::deg) ?: "no temp"}, "
            var x = w - 12 * dp - g.width(score, TEXT_SP + 1, g.type.bold)
            g.text(c, score, x, baseline, TEXT_SP + 1, g.type.bold, scoreInk)
            x -= g.width(facts, TEXT_SP + 1, g.type.bold)
            g.text(c, facts, x, baseline, TEXT_SP + 1, g.type.bold, palette.ink)
            val glyph = 14f
            val name = ellipsize("$place, ", x - (12 + glyph + 4) * dp)
            x -= g.width(name, TEXT_SP + 1, g.type.semibold)
            g.text(c, name, x, baseline, TEXT_SP + 1, g.type.semibold, palette.ink)
            x -= (glyph + 4) * dp
            icon(skyIcon(now), x, (height - glyph * dp) / 2 + dp, glyph, palette.muted)

            var left = 12 * dp
            readings(now).forEach { (text, ink) ->
                val wide = g.width(text, TEXT_SP, g.type.semibold)
                if (left + wide > x - 8 * dp) return@forEach
                g.text(c, text, left, baseline, TEXT_SP, g.type.semibold, ink)
                left += wide + 7 * dp
            }
        }

        private fun readings(now: ForecastPoint): List<Pair<String, Int>> = buildList {
            if (s.updatedAtMs > 0 && nowMs - s.updatedAtMs > STALE_MS) add("read ${timeOf(s.updatedAtMs)}" to palette.red)
            points.filter(::isStorm).maxByOrNull { it.thunderProb!! }?.let {
                add("storm ${it.thunderProb!!.roundToInt()}% at ${clock.short(minutesOf(it.time))}" to palette.storm)
            }
            (s.dewPointF ?: now.dewPointF)?.let { add("dew ${unit.deg(it)}" to palette.dewInk) }
            (s.aqi ?: now.aqi)?.let { add("AQI $it" to palette.aqiBandInk(it)) }
            now.precipProb?.let { add("rain ${it.roundToInt()}%" to palette.rainInk) }
            now.uvIndex?.let { add("UV ${it.roundToInt()}" to palette.uvInk) }
            now.cloudPct?.let { add("cloud ${it.roundToInt()}%" to palette.muted) }
        }

        private fun timeOf(ms: Long) = clock.compact(minutesOf(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDateTime().toString()))

        private fun drawAxis(height: Float) {
            val baseline = h - (height - g.capHeight(TEXT_SP)) / 2
            val text = timeOf(nowMs)
            val wide = g.width(text, TEXT_SP, g.type.bold)
            val left = (nowPosition * cells.cell - wide / 2).coerceIn(12 * dp, w - wide - 26 * dp)
            g.text(c, text, left, baseline, TEXT_SP, g.type.bold, palette.ink)
            val taken = left - 5 * dp..left + wide + 5 * dp
            val weekday = DateTimeFormatter.ofPattern("EEE")
            axisTicks(points, clock, cells, 12 * dp, 4 * dp, taken, label = { p ->
                if (minutesOf(p.time) == 0) LocalDate.parse(p.time.take(10)).format(weekday) else clock.short(minutesOf(p.time))
            }) { g.width(it, TEXT_SP, g.type.semibold) }
                .filter { (x, label) -> x + g.width(label, TEXT_SP, g.type.semibold) < w - 24 * dp }
                .forEach { (x, label) -> g.text(c, label, x, baseline, TEXT_SP, g.type.semibold, palette.muted) }
        }

        private fun icon(res: Int, x: Float, y: Float, sizeDp: Float, tint: Int) {
            ContextCompat.getDrawable(context, res)?.mutate()?.apply {
                setTint(tint)
                setBounds(x.roundToInt(), y.roundToInt(), (x + sizeDp * dp).roundToInt(), (y + sizeDp * dp).roundToInt())
                draw(c)
            }
        }

        private fun ellipsize(text: String, room: Float): String {
            fun fits(t: String) = g.width(t, TEXT_SP + 1, g.type.semibold) <= room
            if (fits(text)) return text
            val cut = (text.length downTo 1).firstOrNull { fits(text.take(it).trimEnd(' ', ',') + "…, ") } ?: return ""
            return text.take(cut).trimEnd(' ', ',') + "…, "
        }
    }

    /** From the numbers printed beside it, so the icon can never contradict them. */
    private fun skyIcon(p: ForecastPoint): Int {
        val night = p.isDay == false
        return when (wxRank(p.precipProb, p.thunderProb, p.cloudPct)) {
            WxRank.THUNDER -> R.drawable.ic_wx_thunder
            WxRank.RAIN -> R.drawable.ic_wx_rain
            WxRank.CLOUDY -> R.drawable.ic_wx_cloudy
            WxRank.PARTLY -> if (night) R.drawable.ic_wx_partly_night else R.drawable.ic_wx_partly_day
            WxRank.CLEAR -> if (night) R.drawable.ic_wx_clear_night else R.drawable.ic_wx_clear_day
        }
    }
}

/** The cached hours as forecast points, so the widget draws with the app's own code. */
internal fun Snapshot.points(): List<ForecastPoint> = scores.indices.map { i ->
    ForecastPoint(
        time = times.getOrNull(i).orEmpty(),
        score = scores[i],
        tempF = tempSeries.getOrNull(i),
        dewPointF = dewSeries.getOrNull(i),
        aqi = aqiSeries.getOrNull(i),
        precipProb = precipProb.getOrNull(i),
        precipIn = precipIn.getOrNull(i),
        thunderProb = thunderSeries.getOrNull(i),
        isDay = isDay.getOrNull(i),
        uvIndex = uvSeries.getOrNull(i),
        cloudPct = cloudSeries.getOrNull(i),
    )
}
