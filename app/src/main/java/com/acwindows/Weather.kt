package com.acwindows

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

/** The bundled weather glyph for a WMO code, its colour and its name. */
data class WxGlyph(val res: Int, val tint: Int, val name: String)

/**
 * Codes: 0-1 clear, 2 partly, 3 overcast, 45/48 fog, 56/57/66/67 freezing, 71-77/85/86 snow,
 * 95 thunder, 96/99 thunder with hail. The rest are drizzle, rain and showers, along with
 * anything unlisted, which is likelier to be wet than not.
 */
internal fun wxGlyph(code: Int?, isDay: Boolean, p: Palette): WxGlyph = when (code) {
    null, 3 -> WxGlyph(R.drawable.ic_wx_cloudy, p.muted, "cloudy")
    0, 1 -> if (isDay) WxGlyph(R.drawable.ic_wx_clear_day, p.aqi, "sunny") else WxGlyph(R.drawable.ic_wx_clear_night, p.cloud, "clear")
    2 -> if (isDay) WxGlyph(R.drawable.ic_wx_partly_day, p.aqi, "partly cloudy") else WxGlyph(R.drawable.ic_wx_partly_night, p.cloud, "partly cloudy")
    45, 48 -> WxGlyph(R.drawable.ic_wx_fog, p.muted, "fog")
    56, 57, 66, 67 -> WxGlyph(R.drawable.ic_wx_sleet, p.cold, "freezing rain")
    in 71..77, 85, 86 -> WxGlyph(R.drawable.ic_wx_snow, p.cold, "snow")
    95 -> WxGlyph(R.drawable.ic_wx_thunder, p.storm, "storms")
    96, 99 -> WxGlyph(R.drawable.ic_wx_hail, p.storm, "hail")
    else -> WxGlyph(R.drawable.ic_wx_rain, p.rain, "rain")
}

@Composable
internal fun WeatherGlyph(code: Int?, isDay: Boolean, size: Dp) {
    val glyph = wxGlyph(code, isDay, Skin.palette)
    Glyph(glyph.res, glyph.name, size, Color(glyph.tint))
}

/**
 * The compact "weather report" a collapsed day card shows on the right: morning and
 * night conditions and the day's high/low. Hours are local; "morning" is the
 * point nearest 9 AM (daytime icon), "night" the point nearest 9 PM (night icon).
 */
data class DaySummary(
    val morningCode: Int?,
    val nightCode: Int?,
    val highF: Double?,
    val lowF: Double?,
)

fun summarize(points: List<ForecastPoint>): DaySummary {
    val temps = points.mapNotNull { it.tempF }
    val nearestCodeTo = { target: Int ->
        points.filter { it.weatherCode != null }
            .minByOrNull { kotlin.math.abs(ForecastBuilder.hour(it.time) - target) }
            ?.weatherCode
    }
    return DaySummary(
        morningCode = nearestCodeTo(9),
        nightCode = nearestCodeTo(21),
        highF = temps.maxOrNull(),
        lowF = temps.minOrNull(),
    )
}
