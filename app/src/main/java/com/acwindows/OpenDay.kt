package com.acwindows

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalTime
import kotlin.math.roundToInt

/** What today's graph covers, and the way to the other. */
internal class TodayRange(val mode: DayViewMode, val onToggle: () -> Unit)

@Composable
internal fun OpenDay(
    day: DayForecast, name: String, comfort: Comfort, unit: TempUnit, clock: Clock, range: TodayRange?, onClose: () -> Unit,
) {
    val points = day.points
    var picked by rememberSaveable(day.date, points.size) { mutableStateOf<Int?>(null) }
    val now = remember(points) { nowPositionOf(points, day.stepMinutes) }
    val nowLabel = remember(points, clock) { clock.compact(LocalTime.now().let { it.hour * 60 + it.minute }) }
    val hour = picked ?: now?.toInt()
    val label = picked?.let { clock.compact(minutesOf(points[it].time)) } ?: nowLabel
    val bits = remember(points, hour, unit, comfort) { hour?.let { readoutOf(points[it], comfort, unit) } ?: peaksOf(points, comfort, unit) }

    Column {
        OpenDayHead(day, name, comfort, unit, clock, range, onClose)
        Readout(if (hour == null) "peak" else label, bits, picked != null) { picked = null }
        GraphCanvas(day, comfort, unit, clock, now, nowLabel, picked, spoken = "$label, " + bits.joinToString { "${it.name} ${it.value}" }) { picked = it }
    }
}

@Composable
private fun OpenDayHead(
    day: DayForecast, name: String, comfort: Comfort, unit: TempUnit, clock: Clock, range: TodayRange?, onClose: () -> Unit,
) {
    val p = Skin.palette
    val spans = remember(day, comfort) { openSpans(day, comfort.openScoreMin) }
    val summary = remember(day.points) { summarize(day.points) }
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Close this day", onClick = onClose).heightIn(min = 40.dp).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Title(name, size = 17.sp)
        Data(
            spansLong(day, spans, clock), Modifier.weight(1f), Color(if (spans.isEmpty()) p.muted else p.accentInk), maxLines = 2,
        )
        range?.let {
            val whole = it.mode == DayViewMode.TODAY
            IconAction(if (whole) R.drawable.ic_from_now else R.drawable.ic_whole_day, if (whole) "From now" else "Whole day", onClick = it.onToggle)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            WeatherGlyph(summary.morningCode, isDay = true, 16.dp)
            WeatherGlyph(summary.nightCode, isDay = false, 16.dp)
        }
        HighLow(summary, unit, 16.sp)
    }
}

internal class Bit(val name: String, val value: String, val ink: Palette.() -> Int)

private fun readoutOf(p: ForecastPoint, c: Comfort, unit: TempUnit): List<Bit> = listOfNotNull(
    Bit("score", p.score.roundToInt().toString()) {
        ink(conditionOf(p, c))
    },
    p.tempF?.let { Bit("temp", unit.deg(it)) { temperatureInk(it, c) } },
    p.dewPointF?.let { Bit("dew", unit.deg(it)) { dewInk } },
    humidityPct(p.tempF, p.dewPointF)?.let { Bit("RH", "$it%") { ink } },
    p.aqi?.let { Bit("AQI", "$it") { aqiBandInk(it) } },
    p.uvIndex?.let { Bit("UV", "${it.roundToInt()}") { ink } },
    p.precipProb?.let { Bit(if (isStorm(p)) "storm" else "rain", "${it.roundToInt()}%") { if (isStorm(p)) storm else rainInk } },
)

/** A day that isn't today has no present to read, so it reports its extremes. */
private fun peaksOf(points: List<ForecastPoint>, c: Comfort, unit: TempUnit): List<Bit> = listOfNotNull(
    points.maxOfOrNull { it.score }?.let { Bit("score", it.roundToInt().toString()) { ink } },
    points.mapNotNull { it.tempF }.maxOrNull()?.let { Bit("temp", unit.deg(it)) { temperatureInk(it, c) } },
    points.mapNotNull { it.dewPointF }.maxOrNull()?.let { Bit("dew", unit.deg(it)) { dewInk } },
    points.mapNotNull { it.aqi }.maxOrNull()?.let { Bit("AQI", "$it") { aqiBandInk(it) } },
    points.mapNotNull { it.uvIndex }.maxOrNull()?.let { Bit("UV", "${it.roundToInt()}") { ink } },
    points.mapNotNull { it.precipProb }.maxOrNull()?.let { Bit("rain", "${it.roundToInt()}%") { rainInk } },
    points.sumOf { it.precipIn ?: 0.0 }.takeIf { it > 0 }?.let { Bit("total", fmtInches(it)) { rainInk } },
)

/**
 * The one line that follows the finger. Its type gives way before it wraps, because a second
 * line coming and going would move the graph under the finger. Tapping it lets go of a picked hour.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Readout(time: String, bits: List<Bit>, picked: Boolean, onRelease: () -> Unit) {
    val p = Skin.palette
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(
        Modifier.fillMaxWidth().then(if (picked) Modifier.clickable(onClickLabel = "Let go of this hour", onClick = onRelease) else Modifier)
            .heightIn(min = 22.dp).padding(start = 10.dp, end = 10.dp, bottom = 4.dp),
    ) {
        val room = constraints.maxWidth
        val size = remember(time, bits, room, density) {
            val all = time + bits.joinToString("") { it.name + it.value }
            val gaps = with(density) { (6.dp + 7.dp * bits.size).roundToPx() }
            val sizes = READOUT_SIZES.filter { it.value * density.fontScale >= READOUT_FLOOR }
            sizes.firstOrNull {
                measurer.measure(all, TextStyle(fontFamily = Condensed, fontSize = it, fontWeight = FontWeight.Bold)).size.width + gaps <= room
            } ?: sizes.last()
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Data(time, Modifier.padding(end = 6.dp), weight = FontWeight.Bold, size = size)
            bits.forEach { bit ->
                Row(Modifier.padding(end = 4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Data(bit.name, color = Color(p.muted), weight = FontWeight.Medium, size = size)
                    Data(bit.value, color = Color(bit.ink(p)), weight = FontWeight.Bold, size = size)
                }
            }
        }
    }
}

private val READOUT_SIZES = listOf(14.sp, 13.sp, 12.sp, 11.sp, 10.sp)

/** Large type starts bigger, so it may shrink by more steps; nobody reads it below this many dp. */
private const val READOUT_FLOOR = 12f

@Composable
private fun GraphCanvas(
    day: DayForecast, comfort: Comfort, unit: TempUnit, clock: Clock, now: Float?, nowLabel: String, picked: Int?, spoken: String,
    onPick: (Int) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val palette = Skin.palette
    val painter = remember(palette, density) {
        GraphPainter(palette, GraphType(context), density.density, density.density * density.fontScale)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth.toFloat()
        val graph = remember(painter, width, day, comfort, unit, clock, now) {
            DayGraph(day.points, day.stepMinutes, comfort, unit, clock, painter, width, now, nowLabel)
        }
        val last = (day.points.size - 1).coerceAtLeast(1)
        Canvas(
            Modifier.fillMaxWidth().height(with(density) { DayGraph.heightPx(painter).toDp() })
                .semantics {
                    contentDescription = "Hour by hour graph"
                    stateDescription = spoken
                    progressBarRangeInfo = ProgressBarRangeInfo((picked ?: now?.toInt() ?: 0).toFloat(), 0f..last.toFloat(), last - 1)
                    setProgress { onPick(it.roundToInt().coerceIn(day.points.indices)); true }
                }
                .scrub(day.points.size, onPick),
        ) { drawIntoCanvas { graph.draw(it.nativeCanvas, picked) } }
    }
}

/**
 * Tap, hold or drag sideways to pick the hour under the finger. The sideways drag is consumed, so it
 * neither scrolls nor switches place; a vertical one passes through to the list, unless the
 * finger has held first.
 *
 * [onPick] is read when a touch lands, not captured when the handler starts: `pointerInput`
 * keeps its first lambda, and a data refresh replaces the state behind it. Size is a key
 * because the first layout can be empty and `pointerInput` does not restart on size alone.
 */
private fun Modifier.scrub(n: Int, onPick: (Int) -> Unit): Modifier = composed {
    val pick by rememberUpdatedState(onPick)
    var box by remember { mutableStateOf(IntSize.Zero) }
    fun indexAt(x: Float) = Cells(n, box.width.toFloat()).indexAt(x)
    onSizeChanged { box = it }
        .pointerInput(n, box) {
            if (box.width > 0) detectTapGestures { pick(indexAt(it.x)) }
        }
        .pointerInput(n, box) {
            if (box.width > 0) detectDragGesturesAfterLongPress(onDragStart = { pick(indexAt(it.x)) }) { change, _ ->
                pick(indexAt(change.position.x))
                change.consume()
            }
        }
        .pointerInput(n, box) {
            if (box.width > 0) detectHorizontalDragGestures(onDragStart = { pick(indexAt(it.x)) }) { change, _ ->
                pick(indexAt(change.position.x))
                change.consume()
            }
        }
}
