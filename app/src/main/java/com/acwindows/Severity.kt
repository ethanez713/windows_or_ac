package com.acwindows

/** The four things that can keep the windows shut. */
enum class Factor { TEMP, DEW, AQI, RAIN }

/** Short label for the limiting factor, as it appears beside its reading. */
fun Factor.label(): String = when (this) {
    Factor.TEMP -> "TEMP"
    Factor.DEW -> "DEW"
    Factor.AQI -> "AIR"
    Factor.RAIN -> "RAIN"
}

/**
 * How far past comfortable a reading is, on a scale where 0 is the ideal, 1 is the cutoff,
 * and above 1 keeps growing.
 *
 * This exists because the score cannot answer "which factor is worst". [Score] is a PRODUCT
 * of ramps, so it hits 0 the moment any single factor bottoms out — every blocked hour of a
 * bad day ties at zero, and picking the limiting factor at the lowest-scoring hour just
 * returns whichever hour came first. Severity keeps rising past the cutoff, so a maximum
 * over it finds the genuinely worst hour and the genuinely worst factor.
 */
fun severity(x: Double?, full: Double, zero: Double): Double {
    if (x == null) return 0.0
    if (zero <= full) return if (x <= full) 0.0 else 1.0
    val span = zero - full
    return when {
        x <= full -> 0.0
        x < zero -> (x - full) / span
        else -> 1.0 + (x - zero) / span
    }
}

/**
 * Mirror of [severity] for a floor: 0 at or above [full], 1 at [zero], and still
 * rising as [x] falls further, so two hours that have both already zeroed the
 * score can still be ranked.
 */
fun severityLow(x: Double?, full: Double, zero: Double): Double {
    if (x == null) return 0.0
    if (full <= zero) return if (x >= full) 0.0 else 1.0
    val span = full - zero
    return when {
        x >= full -> 0.0
        x > zero -> (full - x) / span
        else -> 1.0 + (zero - x) / span
    }
}

/** Hot-side and cold-side temperature severity, so a freezing hour still counts as temperature. */
fun tempSeverity(tempF: Double?, c: Comfort): Double = maxOf(
    severity(tempF, c.tempIdealF, c.maxTempF),
    severityLow(tempF, c.tempMinIdealF, c.tempMinF),
)

/** True when [tempF]'s penalty is on the cold side: below the floor, not above the ceiling. */
fun isTooCold(tempF: Double?, c: Comfort): Boolean =
    severityLow(tempF, c.tempMinIdealF, c.tempMinF) > severity(tempF, c.tempIdealF, c.maxTempF)

/** High-side and low-side dew severity. */
fun dewSeverity(dewF: Double?, c: Comfort): Double = maxOf(
    severity(dewF, c.dewPointIdealF, c.dewPointMaxF),
    severityLow(dewF, c.dewPointMinIdealF, c.dewPointMinF),
)

/** One hour's severity in every factor, against the user's [Comfort] thresholds. */
fun severities(c: Comfort, p: ForecastPoint): Map<Factor, Double> = mapOf(
    Factor.TEMP to tempSeverity(p.tempF, c),
    Factor.DEW to dewSeverity(p.dewPointF, c),
    Factor.AQI to severity(p.aqi?.toDouble(), c.aqiIdeal, c.aqiMax.toDouble()),
    Factor.RAIN to severity(p.precipProb, c.rainProbIdeal, c.rainProbMax),
)

/** One factor at the hour it is worst. */
data class Limiting(val factor: Factor, val point: ForecastPoint, val severity: Double)

/**
 * Every factor that on its own would hold an hour under [threshold], at the hour it is worst,
 * worst first. A factor hidden behind a worse one in the same hour (muggy dew under rain) is
 * still a reason the day is closed.
 */
fun badConditions(c: Comfort, points: List<ForecastPoint>, threshold: Double): List<Limiting> =
    points.filter { it.score < threshold }
        .flatMap { p ->
            val b = p.breakdown ?: Score.windowScoreBreakdown(c, p.tempF, p.dewPointF, p.aqi, p.precipProb)
            val sinks = mapOf(Factor.TEMP to b.fTemp, Factor.DEW to b.fHumid, Factor.AQI to b.fAqi, Factor.RAIN to b.fRain)
            severities(c, p).filter { (f, _) -> 100.0 * sinks.getValue(f) < threshold }
                .map { (f, s) -> Limiting(f, p, s) }
        }
        .groupBy { it.factor }
        .values.map { hours -> hours.maxBy { it.severity } }
        .sortedByDescending { it.severity }

/** A thunder chance at or above this gets the storm treatment on every surface. */
const val THUNDER_ALERT_PCT = 50.0

/**
 * The weather glyph an hour earns, derived from the numbers printed beside it rather than a
 * provider's per-day code, so the icon can never contradict them. Without a cloud reading, the
 * rain chance stands in for it.
 */
enum class WxRank { CLEAR, PARTLY, CLOUDY, RAIN, THUNDER }

fun wxRank(precipProb: Double?, thunderProb: Double?, cloudPct: Double?): WxRank {
    val rain = precipProb ?: 0.0
    return when {
        (thunderProb ?: 0.0) >= THUNDER_ALERT_PCT -> WxRank.THUNDER
        rain >= 20 -> WxRank.RAIN
        cloudPct != null -> when {
            cloudPct >= 70 -> WxRank.CLOUDY
            cloudPct >= 25 -> WxRank.PARTLY
            else -> WxRank.CLEAR
        }
        rain >= 8 -> WxRank.CLOUDY
        rain > 0 -> WxRank.PARTLY
        else -> WxRank.CLEAR
    }
}

/**
 * The factor holding an hour's score down: the smallest of the four multipliers. This is
 * only well-posed WITHIN an hour; across hours the multipliers all bottom out at 0, which is
 * what [severity] is for.
 */
fun ScoreBreakdown.limiting(): Factor? {
    val m = listOf(Factor.TEMP to fTemp, Factor.DEW to fHumid, Factor.AQI to fAqi, Factor.RAIN to fRain)
    return m.minByOrNull { it.second }?.first
}
