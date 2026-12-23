package com.acwindows

import java.time.LocalDateTime

/** Index of the row covering [now], or -1 when none of [points] is today's. */
internal fun nowIndexOf(points: List<ForecastPoint>, now: LocalDateTime = LocalDateTime.now()): Int {
    val nowIso = now.toString().take(16)   // local ISO times sort chronologically
    val i = points.indexOfLast { it.time.take(16) <= nowIso }
    return if (i >= 0 && points[i].time.take(10) == nowIso.take(10)) i else -1
}

/** Where [now] falls between the first row (0) and the last (1), to the minute; null when it doesn't. */
internal fun nowFractionOf(
    points: List<ForecastPoint>, stepMinutes: Int, now: LocalDateTime = LocalDateTime.now(),
): Float? {
    val i = nowIndexOf(points, now)
    if (i < 0 || points.size <= 1) return null
    val within = (now.minute % stepMinutes) / stepMinutes.toFloat()
    return ((i + within) / (points.size - 1)).coerceIn(0f, 1f)
}
