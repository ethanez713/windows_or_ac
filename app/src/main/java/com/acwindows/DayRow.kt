package com.acwindows

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One closed day: when to open, the hours as bars, and what the weather does. */
@Composable
internal fun DayRow(day: DayForecast, name: String, comfort: Comfort, unit: TempUnit, clock: Clock, onOpen: () -> Unit) {
    val p = Skin.palette
    val spans = remember(day, comfort) { openSpans(day, comfort.openScoreMin) }
    val summary = remember(day.points) { summarize(day.points) }
    val why = remember(day, comfort, unit) { reasons(day, comfort, unit) }
    val inches = remember(day.points) { day.points.sumOf { it.precipIn ?: 0.0 } }
    val spoken = remember(day, comfort, unit, clock) {
        listOfNotNull(
            name, spansLong(day, spans, clock), summary.highF?.let { "high ${unit.deg(it)}" }, summary.lowF?.let { "low ${unit.deg(it)}" },
        ).plus(why.map { it.text }).joinToString(", ")
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen)
            .clearAndSetSemantics { contentDescription = spoken; onClick("Open this day") { onOpen(); true } }
            .heightIn(min = 40.dp).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(textDp(nameWidth(clock)))) {
            Data(name)
            Data(
                spansShort(spans, clock), color = Color(if (spans.isEmpty()) p.muted else p.accentInk), weight = FontWeight.Medium, size = 11.5.sp,
            )
        }
        ScoreBars(day, comfort, Modifier.weight(1f).height(24.dp))
        Column(Modifier.width(textDp(READINGS_W))) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                HighLow(summary, unit, 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    WeatherGlyph(summary.morningCode, isDay = true, 14.dp)
                    WeatherGlyph(summary.nightCode, isDay = false, 14.dp)
                }
            }
            FitRow(Modifier.heightIn(min = 13.dp), gap = 5.dp) {
                why.forEach { Data(it.text, color = Color(p.ink(it.factor, it.cold)), weight = FontWeight.Medium, size = 11.5.sp) }
                if (inches > 0) Data(fmtInches(inches), color = Color(p.rainInk), weight = FontWeight.Medium, size = 11.5.sp)
            }
        }
    }
}

/** Twelve-hour spans run longer: "12a–12p 7p–12a" against "0–12 19–24". */
internal fun nameWidth(clock: Clock) = if (clock == Clock.H24) 60f else 84f
internal const val READINGS_W = 80f

@Composable
internal fun HighLow(s: DaySummary, unit: TempUnit, size: TextUnit) = Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
    Data(s.highF?.let(unit::deg) ?: "–", size = size)
    Data(s.lowF?.let(unit::deg) ?: "–", size = size, color = Color(Skin.palette.muted), weight = FontWeight.Medium)
}

@Composable
private fun ScoreBars(day: DayForecast, comfort: Comfort, modifier: Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val palette = Skin.palette
    val painter = remember(palette, density) { GraphPainter(palette, GraphType(context), density.density, density.density) }
    val now = remember(day) { nowIndexOf(day.points) }
    Canvas(modifier) {
        drawIntoCanvas {
            painter.scoreBars(
                it.nativeCanvas, day.points, comfort, Cells(day.points.size, size.width), 0f, size.height, size.height, now, closedAlpha = 0.85f,
            )
        }
    }
}

/** A day still on its way, on the row's own columns so nothing moves when it lands. */
@Composable
internal fun SkeletonRow(clock: Clock) = Row(
    Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    SkeletonBlock(Modifier.width(textDp(nameWidth(clock))).height(14.dp))
    SkeletonBlock(Modifier.weight(1f).height(18.dp))
    SkeletonBlock(Modifier.width(textDp(READINGS_W)).height(14.dp))
}

@Composable
internal fun SkeletonBlock(modifier: Modifier) =
    Box(modifier.clip(RoundedCornerShape(4.dp)).background(Color(Skin.palette.alt)))
