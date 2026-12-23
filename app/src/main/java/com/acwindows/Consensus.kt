package com.acwindows

import kotlin.math.abs
import kotlin.math.roundToInt

/** Sources further apart than this are reported as disagreeing. */
private const val TOLERANCE_F = 8.0

/**
 * Merges per-source readings into one consensus, a WEIGHTED MEDIAN per field: a single off
 * source (a station on sun-baked tarmac) can't drag the result, and the weights let the user
 * favour the sources they trust. Weight 0 drops a source entirely.
 */
internal fun consensusOf(readings: List<SourceReading>, weights: Map<String, Double>, attempted: Int): Consensus {
    fun weightOf(r: SourceReading) = (weights[r.source] ?: 1.0).coerceAtLeast(0.0)
    val ok = readings.filter { it.ok }
    val voting = ok.filter { weightOf(it) > 0 }
    fun median(field: (SourceReading) -> Double?): Double? =
        weightedMedian(voting.mapNotNull { r -> field(r)?.let { it to weightOf(r) } })

    val temps = voting.mapNotNull { it.tempF }
    val spread = if (temps.size >= 2) temps.max() - temps.min() else 0.0
    return Consensus(
        tempF = median { it.tempF },
        dewPointF = median { it.dewPointF },
        humidityPct = median { it.humidityPct },
        windMph = median { it.windMph },
        aqi = median { it.aqi?.toDouble() }?.roundToInt(),
        confidence = when {
            temps.isEmpty() -> Confidence.NONE
            temps.size == 1 -> Confidence.DEGRADED
            spread > TOLERANCE_F -> Confidence.CONFLICT
            else -> Confidence.HIGH
        },
        tempSpreadF = spread,
        sourcesOk = ok.map { it.source },
        sourcesFailed = readings.filter { !it.ok }.map { "${it.source}: ${it.error ?: "error"}" },
        sourcesAttempted = attempted,
    )
}

/**
 * The median of (value, weight) pairs, or null for none. Weights must be positive. When the
 * weight splits evenly the two middle values average: with two sources, taking either would
 * just be trusting one of them.
 */
internal fun weightedMedian(points: List<Pair<Double, Double>>): Double? {
    val sorted = points.sortedBy { it.first }
    val half = sorted.sumOf { it.second } / 2.0
    var cum = 0.0
    for ((i, point) in sorted.withIndex()) {
        cum += point.second
        if (abs(cum - half) < 1e-9) return (point.first + sorted[i + 1].first) / 2
        if (cum > half) return point.first
    }
    return null
}
