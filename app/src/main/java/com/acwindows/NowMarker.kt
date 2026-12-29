package com.acwindows

import java.time.LocalDateTime

/** Index of the row covering [now], or -1 when none of [points] is today's. */
internal fun nowIndexOf(points: List<ForecastPoint>, now: LocalDateTime = LocalDateTime.now()): Int {
    val nowIso = now.toString().take(16)   // local ISO times sort chronologically
    val i = points.indexOfLast { it.time.take(16) <= nowIso }
    return if (i >= 0 && points[i].time.take(10) == nowIso.take(10)) i else -1
}

/** [now] in rows from the left edge of the first, to the minute (1.5 = halfway through the second); null when it isn't today. */
internal fun nowPositionOf(
    points: List<ForecastPoint>, stepMinutes: Int, now: LocalDateTime = LocalDateTime.now(),
): Float? {
    val i = nowIndexOf(points, now)
    return if (i < 0) null else i + (now.minute % stepMinutes) / stepMinutes.toFloat()
}
