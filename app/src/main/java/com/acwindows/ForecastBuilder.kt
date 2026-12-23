package com.acwindows

/**
 * Builds a scored [Forecast] from hourly series. Open-Meteo supplies the rows; every other feed
 * only votes on the rain fields (see [rainConsensus]).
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
     * [crossHourly] is NWS, [extraHourly] any further hourly feeds (today: met.no).
     * Both are keyed by the same local-ISO `time` string Open-Meteo uses, and any
     * row either of them lacks simply doesn't vote.
     */
    fun build(
        omHourly: List<Map<String, Any?>>, crossHourly: List<Map<String, Any?>>, c: Comfort,
        stepMinutes: Int = 60,
        extraHourly: List<List<Map<String, Any?>>> = emptyList(),
    ): Forecast {
        val rainVoters = (listOf(crossHourly) + extraHourly).map { feed ->
            feed.mapNotNull { h -> (h["time"] as? String)?.let { it to h } }.toMap()
        }

        val points = omHourly.mapNotNull { h ->
            val time = h["time"] as? String ?: return@mapNotNull null
            val tempF = h["tempF"] as? Double
            val dewPointF = h["dewPointF"] as? Double
            val aqi = h["aqi"] as? Int
            val precipProb = rainConsensus(h["precipProb"] as? Double, rainVoters, time, "precipProb")
            val precipIn = rainConsensus(h["precipIn"] as? Double, rainVoters, time, "precipIn")
            val weatherCode = h["weatherCode"] as? Int
            val thunderProb = thunderConsensus(rainVoters, time, weatherCode)
            val isDay = h["isDay"] as? Boolean
            val uvIndex = h["uvIndex"] as? Double
            val cloudPct = h["cloudPct"] as? Double
            val breakdown = Score.windowScoreBreakdown(
                c, tempF = tempF, dewPointF = dewPointF, aqi = aqi, precipProb = precipProb,
            )
            ForecastPoint(
                time = time,
                score = breakdown.score,
                tempF = tempF,
                dewPointF = dewPointF,
                aqi = aqi,
                precipProb = precipProb,
                precipIn = precipIn,
                thunderProb = thunderProb,
                weatherCode = weatherCode,
                isDay = isDay,
                uvIndex = uvIndex,
                cloudPct = cloudPct,
                breakdown = breakdown,
            )
        }
        return Forecast(points = points, stepMinutes = stepMinutes)
    }

    /**
     * The rain fields are the one place the sources genuinely disagree: Open-Meteo's
     * deterministic model routinely reports a 0.00" hour that NWS calls 70% likely, and
     * met.no puts real millimetres in hours Open-Meteo leaves empty. Taking Open-Meteo
     * alone therefore understates both the chance and the amount, which feeds straight
     * into the score's rain penalty. So every source that has a value for [key] at
     * [time] votes, and the median wins — the same robustness argument as the
     * current-conditions weighted median in WeatherRepository.aggregate.
     *
     * With an even number of voters the two middle values are averaged rather than one
     * being picked: at the usual count of two, picking a side would just be choosing a
     * single source again.
     */
    private fun rainConsensus(
        omValue: Double?, voters: List<Map<String, Map<String, Any?>>>, time: String, key: String,
    ): Double? {
        val vals = (listOfNotNull(omValue) + voters.mapNotNull { it[time]?.get(key) as? Double }).sorted()
        if (vals.isEmpty()) return null
        val mid = vals.size / 2
        return if (vals.size % 2 == 1) vals[mid] else (vals[mid - 1] + vals[mid]) / 2.0
    }

    /**
     * Thunder is a "does anyone see storms" signal, so it takes the MAXIMUM across voters
     * rather than the median the rain fields use: a single model that resolves a cell the
     * others smear away is the one worth listening to when the question is whether to
     * leave the windows open unattended.
     *
     * Falls back to the WMO code when no source reports a probability at all — 95 is
     * thunderstorm, 96/99 thunderstorm with hail — so a deployment without a Tomorrow.io
     * key still marks storm hours, just coarsely.
     */
    private fun thunderConsensus(
        voters: List<Map<String, Map<String, Any?>>>, time: String, weatherCode: Int?,
    ): Double? {
        val reported = voters.mapNotNull { it[time]?.get("thunderProb") as? Double }.maxOrNull()
        if (reported != null) return reported
        return when (weatherCode) {
            96, 99 -> 80.0
            95 -> 60.0
            else -> null
        }
    }
}
