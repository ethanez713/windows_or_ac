package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class WeekBlocksTest {
    private val wednesday = LocalDate.parse("2026-06-10")

    private fun days(from: LocalDate, n: Int) = List(n) { DayForecast(from.plusDays(it.toLong()).toString(), emptyList()) }

    private fun titles(locale: Locale, today: LocalDate = wednesday, n: Int = 14) =
        weekBlocks(days(today, n), today, locale).map { "${it.title}: ${it.range} (${it.days.size})" }

    @Test fun mondayWeeks() = assertEquals(
        listOf("This week: 10 to 14 June (5)", "Next week: 15 to 21 June (7)", "Week of 22 June: 22 to 23 June (2)"),
        titles(Locale.UK),
    )

    @Test fun sundayWeeksFollowTheLocale() = assertEquals(
        listOf("This week: 10 to 13 June (4)", "Next week: 14 to 20 June (7)", "Week of 21 June: 21 to 23 June (3)"),
        titles(Locale.US),
    )

    @Test fun aWeekOfOneDayNamesThatDay() = assertEquals(
        listOf("This week: 14 June (1)", "Next week: 15 to 16 June (2)"),
        titles(Locale.UK, LocalDate.parse("2026-06-14"), 3),
    )

    @Test fun aWeekAcrossTwoMonthsNamesBoth() = assertEquals(
        listOf("This week: 29 June to 1 July (3)"), titles(Locale.UK, LocalDate.parse("2026-06-29"), 3),
    )

    @Test fun aWeekAcrossTheYearStaysWhole() = assertEquals(
        listOf("This week: 30 December to 3 January (5)", "Next week: 4 January (1)"),
        titles(Locale.UK, LocalDate.parse("2026-12-30"), 6),
    )
}
