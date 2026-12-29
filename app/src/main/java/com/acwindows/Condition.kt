package com.acwindows

/** What an hour's weather comes down to. Each has its own colour and texture, the same on every surface. */
enum class Condition { OPEN, HOT, COLD, HUMID, DRY, SMOKY, RAIN, STORM, UNKNOWN }

internal fun conditionOf(p: ForecastPoint, c: Comfort): Condition {
    if (p.score >= c.openScoreMin) return Condition.OPEN
    val factor = limitingFactor(c, p)
    // Winter air is dry as well as cold, and cold is the reason anyone would give.
    if (factor != null && isTooCold(p.tempF, c)) return Condition.COLD
    return when (factor) {
        Factor.TEMP -> if (p.tempF == null) Condition.UNKNOWN else Condition.HOT
        Factor.DEW -> when {
            p.dewPointF == null -> Condition.UNKNOWN
            p.dewPointF < c.dewPointMinIdealF -> Condition.DRY
            else -> Condition.HUMID
        }
        Factor.AQI -> Condition.SMOKY
        Factor.RAIN -> if (isStorm(p)) Condition.STORM else Condition.RAIN
        null -> Condition.UNKNOWN
    }
}
