package com.acwindows

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal data class DayForecast(val date: String, val points: List<ForecastPoint>, val stepMinutes: Int = 60)

/** A stretch of one day, in minutes after its midnight; [end] is 1440 when it runs out the day. */
internal data class OpenSpan(val start: Int, val end: Int)

/** The runs of hours scoring at least [threshold]. A run that crosses midnight ends at 24 and starts again at 0. */
internal fun openSpans(day: DayForecast, threshold: Double): List<OpenSpan> {
    val spans = mutableListOf<OpenSpan>()
    day.points.filter { it.score >= threshold }.forEach { p ->
        val start = minutesOf(p.time)
        val last = spans.lastOrNull()
        if (last?.end == start) spans[spans.lastIndex] = last.copy(end = start + day.stepMinutes)
        else spans += OpenSpan(start, start + day.stepMinutes)
    }
    return spans
}

/** "0–12 19–24", or "closed". */
internal fun spansShort(spans: List<OpenSpan>, clock: Clock): String =
    if (spans.isEmpty()) "closed" else spans.joinToString(" ") { "${clock.short(it.start)}–${clock.short(it.end)}" }

/** "open 0 to 12, 19 to 24", "open all day" or "closed all day"; "rest of day" for a day cut at the present. */
internal fun spansLong(day: DayForecast, spans: List<OpenSpan>, clock: Clock): String {
    val from = day.points.firstOrNull()?.let { minutesOf(it.time) } ?: 0
    val stretch = if (from == 0) "all day" else "rest of day"
    return when {
        spans.isEmpty() -> "closed $stretch"
        spans.singleOrNull() == OpenSpan(from, 1440) -> "open $stretch"
        else -> "open " + spans.joinToString(", ") { "${clock.short(it.start)} to ${clock.short(it.end)}" }
    }
}

/** What holds an hour's score down. */
internal fun limitingFactor(c: Comfort, p: ForecastPoint): Factor? =
    (p.breakdown ?: Score.windowScoreBreakdown(c, p.tempF, p.dewPointF, p.aqi, p.precipProb)).limiting()

/** One reason a day's hours are closed: "dew 67°". [cold] picks the hue. */
internal class Reason(val factor: Factor, val cold: Boolean, val text: String)

internal fun reasons(day: DayForecast, c: Comfort, unit: TempUnit): List<Reason> =
    badConditions(c, day.points, c.openScoreMin).mapNotNull { worst ->
        val p = worst.point
        val text = when (worst.factor) {
            Factor.TEMP -> p.tempF?.let { "temp ${unit.deg(it)}" }
            Factor.DEW -> p.dewPointF?.let { "dew ${unit.deg(it)}" }
            Factor.AQI -> p.aqi?.let { "AQI $it" }
            Factor.RAIN -> p.precipProb?.let { "rain ${it.roundToInt()}%" }
        }
        text?.let { Reason(worst.factor, worst.factor == Factor.TEMP && isTooCold(p.tempF, c), it) }
    }

/** "Today", else the weekday and day of month: "Thu 11". */
internal fun dayName(date: String, today: LocalDate, locale: Locale = Locale.getDefault()): String {
    val d = LocalDate.parse(date)
    return if (d == today) "Today" else d.format(DateTimeFormatter.ofPattern("EEE d", locale))
}

/** Relative humidity from temperature and dew point (Magnus), which the hourly rows don't carry. */
internal fun humidityPct(tempF: Double?, dewF: Double?): Int? {
    if (tempF == null || dewF == null) return null
    fun vapour(f: Double) = ((f - 32) * 5 / 9).let { Math.exp(17.625 * it / (243.04 + it)) }
    return (100 * vapour(dewF) / vapour(tempF)).roundToInt().coerceIn(0, 100)
}
