package com.acwindows

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.text.util.LocalePreferences
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Where the forecast is for, how many sources answered and when, and the way to everything else. */
@Composable
internal fun HomeHeader(
    ui: AppUiState, place: SavedLocation, mode: LocationProvider.LocationMode, clock: Clock, online: Boolean,
    onPlace: () -> Unit, onSources: () -> Unit, onRefresh: () -> Unit, onSettings: () -> Unit,
) {
    val p = Skin.palette
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 40.dp).clickable(onClickLabel = "Locations", role = Role.Button, onClick = onPlace),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            val follows = place.isCurrent
            Glyph(
                if (follows) mode.iconRes else R.drawable.ic_place, if (follows) mode.label else null, 15.dp,
                Color(if (follows && mode != LocationProvider.LocationMode.LIVE) p.aqi else p.accent),
            )
            Title(place.placeLabel, size = 20.sp, face = PlaceName)
        }
        val status = sourceStatus(ui, clock, online)
        Row(
            Modifier.heightIn(min = 40.dp).clip(ControlShape).clickable(onClickLabel = "Sources", role = Role.Button, enabled = ui.state != null, onClick = onSources)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(status.dot(p))))
            Column(Modifier.clearAndSetSemantics { contentDescription = status.spoken }) {
                Data(status.text, size = 13.sp)
                status.time?.let { Caption(it) }
            }
        }
        IconAction(
            R.drawable.ic_refresh, if (ui.refreshing) "Refreshing" else "Refresh", if (ui.refreshing) Modifier.spinning() else Modifier,
            tint = Color(if (ui.refreshing) p.accent else p.muted), onClick = onRefresh,
        )
        IconAction(R.drawable.ic_settings, "Settings", onClick = onSettings)
    }
}

@Composable
private fun Modifier.spinning(): Modifier {
    val turn = rememberInfiniteTransition(label = "refresh").animateFloat(
        0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "turn",
    )
    // Read inside the layer, so a frame turns the icon without composing the header again.
    return graphicsLayer { rotationZ = turn.value }
}

internal class SourceStatus(val text: String, val time: String?, val spoken: String, val dot: Palette.() -> Int)

internal fun sourceStatus(ui: AppUiState, clock: Clock, online: Boolean): SourceStatus {
    val time = ui.updatedAtMs.takeIf { it > 0 }
        ?.let { clock.full(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalTime()) }
    fun status(text: String, spoken: String = text, dot: Palette.() -> Int) =
        SourceStatus(text, time, listOfNotNull(spoken, time?.let { "updated $it" }).joinToString(", "), dot)
    val c = ui.state?.consensus
    if (ui.error != null) return status(if (online) "not updated" else "offline") { red }
    if (c == null) return SourceStatus("loading", null, "loading") { faint }
    val total = maxOf(c.sourcesAttempted, c.sourcesOk.size + c.sourcesFailed.size)
    return status("${c.sourcesOk.size}/$total", "${c.sourcesOk.size} of $total sources") {
        when {
            c.confidence == Confidence.CONFLICT -> hot
            c.confidence == Confidence.NONE -> red
            c.sourcesOk.size < total || c.confidence == Confidence.DEGRADED -> aqi
            else -> accent
        }
    }
}

/**
 * Today from the current moment on: the 15-minute rows when there are any, otherwise the
 * hours of [today] still ahead, otherwise all of it, so there is always something to draw.
 */
private fun fromNow(state: AppState, today: DayForecast): DayForecast {
    val now = LocalDateTime.now()
    val minute = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
    val quarter = now.withMinute(now.minute / 15 * 15).format(minute)
    state.nearTerm?.let { near ->
        val rows = near.points.filter { it.time.take(10) == today.date && it.time.take(16) >= quarter }
        if (rows.isNotEmpty()) return DayForecast(today.date, rows, near.stepMinutes)
    }
    val hour = now.withMinute(0).format(minute)
    val rest = today.points.filter { it.time.take(16) >= hour }
    return if (rest.isNotEmpty()) today.copy(points = rest) else today
}

/** The days, in calendar weeks, one of them open. */
@Composable
internal fun ForecastWeeks(
    state: AppState, cfg: AppConfig, unit: TempUnit, updatedAtMs: Long, notices: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val comfort = cfg.comfort
    val today = remember(updatedAtMs) { LocalDate.now() }
    val days = remember(state) {
        state.forecast.points.groupBy { it.time.take(10) }
            .map { (date, points) -> DayForecast(date, points, state.forecast.stepMinutes) }.sortedBy { it.date }
    }
    var mode by rememberSaveable { mutableStateOf(cfg.dayViewMode) }
    val shown = remember(days, mode, state, today) {
        days.map { if (mode == DayViewMode.NOW && it.date == today.toString()) fromNow(state, it) else it }
    }
    val weeks = remember(shown, today) { weekBlocks(shown, today, firstDay = firstDayOfWeek()) }
    // Null once the open day is closed, so a separate flag records that a choice was made.
    var pick by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by rememberSaveable { mutableStateOf(false) }
    val open = if (picked) pick else (days.firstOrNull { it.date == today.toString() } ?: days.first()).date
    val toggle = { date: String -> picked = true; pick = if (open == date) null else date }
    val range = TodayRange(mode) {
        mode = if (mode == DayViewMode.NOW) DayViewMode.TODAY else DayViewMode.NOW
        AppConfig.saveDayViewMode(context, mode)
    }

    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { notices() } }
        items(weeks, key = { it.start.toString() }) { week ->
            Column {
                WeekHeader(week)
                Card {
                    week.days.forEachIndexed { i, day ->
                        val name = dayName(day.date, today)
                        val isOpen = day.date == open
                        val besideOpen = isOpen || week.days.getOrNull(i - 1)?.date == open
                        Column((if (isOpen) Modifier.background(Color(Skin.palette.open)) else Modifier).then(if (i > 0) Modifier.topRule(besideOpen) else Modifier)) {
                            if (isOpen) {
                                OpenDay(day, name, comfort, unit, cfg.clock, range.takeIf { day.date == today.toString() }) { toggle(day.date) }
                            } else {
                                DayRow(day, name, comfort, unit, cfg.clock) { toggle(day.date) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekHeader(week: WeekBlock) = Row(
    Modifier.fillMaxWidth().heightIn(min = 26.dp).padding(horizontal = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
) {
    Title(week.title, size = 16.sp)
    Caption(week.range)
}

/** The regional preference where the phone has one, else the locale's own. */
private fun firstDayOfWeek(): DayOfWeek = when (LocalePreferences.getFirstDayOfWeek()) {
    LocalePreferences.FirstDayOfWeek.SATURDAY -> DayOfWeek.SATURDAY
    LocalePreferences.FirstDayOfWeek.SUNDAY -> DayOfWeek.SUNDAY
    LocalePreferences.FirstDayOfWeek.FRIDAY -> DayOfWeek.FRIDAY
    LocalePreferences.FirstDayOfWeek.THURSDAY -> DayOfWeek.THURSDAY
    LocalePreferences.FirstDayOfWeek.WEDNESDAY -> DayOfWeek.WEDNESDAY
    LocalePreferences.FirstDayOfWeek.TUESDAY -> DayOfWeek.TUESDAY
    LocalePreferences.FirstDayOfWeek.MONDAY -> DayOfWeek.MONDAY
    else -> java.time.temporal.WeekFields.of(java.util.Locale.getDefault()).firstDayOfWeek
}

@Composable
internal fun SkeletonWeeks(clock: Clock) = Column(
    Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    listOf(5, 7).forEach { rows ->
        Column {
            Box(Modifier.height(26.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.CenterStart) {
                SkeletonBlock(Modifier.width(80.dp).height(14.dp))
            }
            Card { repeat(rows) { i -> Box(if (i > 0) Modifier.topRule() else Modifier) { SkeletonRow(clock) } } }
        }
    }
}
