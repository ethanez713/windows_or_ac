package com.acwindows

import kotlin.math.abs
import kotlin.math.roundToInt

internal class SourceInfo(val name: String, val short: String, val url: String?)

internal fun sourceInfo(id: String): SourceInfo = when (id) {
    "open-meteo" -> SourceInfo("Open-Meteo", "O-M", "https://open-meteo.com/")
    "nws" -> SourceInfo("NWS station", "NWS", "https://www.weather.gov/")
    "metno" -> SourceInfo("MET Norway", "MET", "https://www.met.no/en")
    "tomorrowio" -> SourceInfo("Tomorrow.io", "T.io", "https://www.tomorrow.io/")
    "pirateweather" -> SourceInfo("Pirate Weather", "PW", "https://pirateweather.net/")
    "airnow" -> SourceInfo("AirNow", "AirNow", "https://www.airnow.gov/")
    else -> SourceInfo(id, id, null)
}

internal fun keyFor(source: String): SecretsStore.Key? = SecretsStore.Key.entries.firstOrNull { it.id == source }

internal fun Secrets.has(key: SecretsStore.Key): Boolean = when (key) {
    SecretsStore.Key.TOMORROW_IO -> tomorrowIo
    SecretsStore.Key.PIRATE_WEATHER -> pirateWeather
    SecretsStore.Key.AIRNOW -> airNow
} != null

internal enum class Trouble { KEY, FAULT, NOT_COVERED }

/** What went wrong with a source, in a few words. [Trouble.NOT_COVERED] is a place it doesn't serve, which nobody can fix. */
internal fun troubleOf(r: SourceReading): Pair<Trouble, String> {
    val error = r.error.orEmpty()
    val code = Regex("HTTP (\\d+)").find(error)?.groupValues?.get(1)?.toInt()
    return when {
        code in setOf(401, 403) && keyFor(r.source) != null -> Trouble.KEY to "key rejected"
        code == 404 -> Trouble.NOT_COVERED to "does not cover this place"
        code == 429 -> Trouble.FAULT to "asked to wait"
        code != null -> Trouble.FAULT to "HTTP $code"
        error.startsWith("Unable to resolve host") -> Trouble.FAULT to "no connection"
        error.contains("timeout", ignoreCase = true) || error.contains("timed out", ignoreCase = true) -> Trouble.FAULT to "timed out"
        error.startsWith("no ") || error.startsWith("empty ") -> Trouble.NOT_COVERED to error
        else -> Trouble.FAULT to error.ifEmpty { "no answer" }
    }
}

/** The source furthest from the median, and by how much (°F, signed). */
internal fun outlier(sources: List<SourceReading>, medianF: Double?): Pair<SourceReading, Double>? {
    if (medianF == null) return null
    return sources.filter { it.ok && it.tempF != null }.maxByOrNull { abs(it.tempF!! - medianF) }?.let { it to it.tempF!! - medianF }
}

internal fun agreementText(c: Consensus, unit: TempUnit): String {
    val apart = "${unit.deltaFromF(c.tempSpreadF).roundToInt()}° apart"
    return when (c.confidence) {
        Confidence.HIGH -> "sources agree, $apart"
        Confidence.CONFLICT -> "sources disagree, $apart"
        Confidence.DEGRADED -> "one source only"
        Confidence.NONE -> "no readings"
    }
}

/** "72.9°": a tenth matters when two sources are being compared. */
internal fun TempUnit.tenth(f: Double): String = String.format(java.util.Locale.getDefault(), "%.1f°", fromF(f))
