package com.acwindows

/**
 * Builds a scored [Forecast] from hourly series. Open-Meteo supplies the rows; every other feed
 * only votes on the rain fields (see [median]).
 */
object ForecastBuilder {

    fun hour(iso: String): Int =
        if (iso.length >= 13) iso.substring(11, 13).toIntOrNull() ?: -1 else -1

    private fun minute(iso: String): Int =
        if (iso.length >= 16) iso.substring(14, 16).toIntOrNull() ?: 0 else 0

    fun fmtHour(iso: String): String {
        val h = hour(iso)
        return if (h < 0) iso else fmtHourOf(h)
    }

    /**
     * The label for the END of a row: a window whose last open row is 6 AM runs until 7 AM.
     * Whole-hour steps read "7 AM"; a sub-hour step always shows minutes ("7:00 AM"), since
     * its rows don't all land on the hour.
     */
    fun fmtRowEnd(iso: String, stepMinutes: Int): String {
        val h = hour(iso)
        if (h < 0) return iso
        val total = ((h * 60 + minute(iso) + stepMinutes) % 1440 + 1440) % 1440
        val eh = total / 60
        val em = total % 60
        return if (stepMinutes % 60 == 0) fmtHourOf(eh) else fmtClockOf(eh, em)
    }

    private fun fmtHourOf(h: Int): String {
        val ampm = if (h < 12) "AM" else "PM"
        val h12 = (h % 12).let { if (it == 0) 12 else it }
        return "$h12 $ampm"
    }

    private fun fmtClockOf(h: Int, m: Int): String {
        val ampm = if (h < 12) "AM" else "PM"
        val h12 = (h % 12).let { if (it == 0) 12 else it }
        return "$h12:${m.toString().padStart(2, '0')} $ampm"
    }

    /**
     * [primary] supplies the rows; each of [rainFeeds] votes on the rain fields of the rows it
     * shares a `time` with.
     */
    fun build(
        primary: List<ForecastRow>, rainFeeds: List<List<ForecastRow>>, c: Comfort, stepMinutes: Int = 60,
    ): Forecast {
        val feeds = rainFeeds.map { rows -> rows.associateBy { it.time } }
        val points = primary.map { row ->
            val voters = feeds.mapNotNull { it[row.time] }
            val precipProb = median((voters + row).mapNotNull { it.precipProb })
            val breakdown = Score.windowScoreBreakdown(c, row.tempF, row.dewPointF, row.aqi, precipProb)
            ForecastPoint(
                time = row.time,
                score = breakdown.score,
                tempF = row.tempF,
                dewPointF = row.dewPointF,
                aqi = row.aqi,
                precipProb = precipProb,
                precipIn = median((voters + row).mapNotNull { it.precipIn }),
                thunderProb = thunderChance(voters, row.weatherCode),
                weatherCode = row.weatherCode,
                isDay = row.isDay,
                uvIndex = row.uvIndex,
                cloudPct = row.cloudPct,
                breakdown = breakdown,
            )
        }
        return Forecast(points = points, stepMinutes = stepMinutes)
    }

    /**
     * Rain is where the sources genuinely disagree: Open-Meteo's deterministic model routinely
     * reports a 0.00" hour that NWS calls 70% likely, and met.no puts real millimetres in hours
     * Open-Meteo leaves empty. So every source with a value votes and the median wins. An even
     * count averages the two middle values: with two voters, picking one would just be
     * trusting a single source again.
     */
    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    /**
     * Thunder is a "does anyone see storms" signal, so it takes the MAXIMUM rather than the
     * median: a single model that resolves a cell the others smear away is the one worth
     * listening to when the question is whether to leave the windows open unattended.
     *
     * Without a source that reports a probability (only Tomorrow.io does), the WMO code still
     * marks storm hours, just coarsely: 95 is thunderstorm, 96/99 thunderstorm with hail.
     */
    private fun thunderChance(voters: List<ForecastRow>, weatherCode: Int?): Double? =
        voters.mapNotNull { it.thunderProb }.maxOrNull() ?: when (weatherCode) {
            96, 99 -> 80.0
            95 -> 60.0
            else -> null
        }
}
