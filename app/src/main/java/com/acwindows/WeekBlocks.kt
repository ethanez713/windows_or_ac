package com.acwindows

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/** The days of one calendar week, under the title the home screen gives it. */
internal class WeekBlock(val start: LocalDate, val title: String, val range: String, val days: List<DayForecast>)

/** [days] in calendar weeks, which begin on whichever day the phone's locale says. */
internal fun weekBlocks(
    days: List<DayForecast>, today: LocalDate, locale: Locale = Locale.getDefault(),
    firstDay: DayOfWeek = WeekFields.of(locale).firstDayOfWeek,
): List<WeekBlock> {
    fun weekOf(d: LocalDate) = d.with(TemporalAdjusters.previousOrSame(firstDay))
    val dayMonth = DateTimeFormatter.ofPattern("d MMMM", locale)
    val thisWeek = weekOf(today)
    return days.groupBy { weekOf(LocalDate.parse(it.date)) }.toSortedMap().map { (start, inWeek) ->
        val first = LocalDate.parse(inWeek.first().date)
        val last = LocalDate.parse(inWeek.last().date)
        val title = when (start) {
            thisWeek -> "This week"
            thisWeek.plusWeeks(1) -> "Next week"
            else -> "Week of ${start.format(dayMonth)}"
        }
        val range = when {
            first == last -> last.format(dayMonth)
            first.month == last.month -> "${first.dayOfMonth} to ${last.format(dayMonth)}"
            else -> "${first.format(dayMonth)} to ${last.format(dayMonth)}"
        }
        WeekBlock(start, title, range, inWeek)
    }
}
