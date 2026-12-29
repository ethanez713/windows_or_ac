package com.acwindows

import android.content.Context
import kotlin.math.roundToInt

/**
 * One temperature setting as typed. [f] is the stored °F and [text] what the box shows. Text
 * that still matches its value gives the value back untouched, because 78 °F shown as 25.6 °C
 * and read again is 78.08 °F, and a setting would creep every time the unit was switched.
 */
internal data class Setpoint(val f: Double, val text: String) {
    fun valueIn(unit: TempUnit): Double =
        if (text == show(f, unit)) f else text.number()?.let(unit::toF) ?: f

    fun switched(from: TempUnit, to: TempUnit): Setpoint = valueIn(from).let { of(it, to) }

    companion object {
        fun of(f: Double, unit: TempUnit) = Setpoint(f, show(f, unit))
        private fun show(f: Double, unit: TempUnit) = plain((unit.fromF(f) * 10).roundToInt() / 10.0)
    }
}

/** The four corners of a factor's ramp: 0 below, full from, full to, 0 above. */
internal data class Ramp(val zeroBelow: Setpoint, val fullFrom: Setpoint, val fullTo: Setpoint, val zeroAbove: Setpoint) {
    fun map(f: (Setpoint) -> Setpoint) = Ramp(f(zeroBelow), f(fullFrom), f(fullTo), f(zeroAbove))
}

/** Everything the settings screen stages. Two drafts are equal when nothing differs between them. */
internal data class SettingsDraft(
    val unit: TempUnit,
    val clock: Clock,
    val view: DayViewMode,
    val textScale: Int,
    val theme: ThemeChoice,
    val score: Int,
    val temp: Ramp,
    val lineCold: Setpoint,
    val lineHot: Setpoint,
    val dew: Ramp,
    val aqiFull: String,
    val aqiZero: String,
    val rainFull: String,
    val rainZero: String,
    val weights: Map<String, String>,
) {
    fun withUnit(to: TempUnit): SettingsDraft {
        val switch = { s: Setpoint -> s.switched(unit, to) }
        return copy(unit = to, temp = temp.map(switch), dew = dew.map(switch), lineCold = switch(lineCold), lineHot = switch(lineHot))
    }

    /** Writes what [AppConfig.load] reads. A box left empty or unreadable keeps [current]'s value. */
    fun save(context: Context, current: Comfort) {
        val e = context.getSharedPreferences("ac_windows", Context.MODE_PRIVATE).edit()
        fun put(key: String, s: Setpoint) = e.putString(key, s.valueIn(unit).toString())
        put("tempMinF", temp.zeroBelow)
        put("tempMinIdealF", temp.fullFrom)
        put("tempIdealF", temp.fullTo)
        put("maxTempF", temp.zeroAbove)
        put("tempLineColdF", lineCold)
        put("tempLineHotF", lineHot)
        put("dewPointMinF", dew.zeroBelow)
        put("dewPointMinIdealF", dew.fullFrom)
        put("dewPointIdealF", dew.fullTo)
        put("dewPointMaxF", dew.zeroAbove)
        e.putString("openScoreMin", score.toDouble().toString())
        e.putString("aqiIdeal", (aqiFull.number() ?: current.aqiIdeal).toString())
        e.putString("aqiMax", (aqiZero.number()?.roundToInt() ?: current.aqiMax).toString())
        e.putString("rainProbIdeal", (rainFull.number() ?: current.rainProbIdeal).toString())
        e.putString("rainProbMax", (rainZero.number() ?: current.rainProbMax).toString())
        e.putString("appTextScalePct", textScale.toString())
        e.putString("appTheme", theme.name)
        e.putString("dayViewMode", view.name)
        weights.forEach { (source, w) -> e.putString("weight_$source", plain((w.number() ?: 1.0).coerceIn(0.0, 10.0))) }
        e.apply()
        TempUnit.save(context, unit)
        if (clock != Clock.load(context)) Clock.save(context, clock)
    }

    companion object {
        fun load(context: Context): SettingsDraft {
            val cfg = AppConfig.load(context)
            val unit = TempUnit.load(context)
            val c = cfg.comfort
            fun at(f: Double) = Setpoint.of(f, unit)
            return SettingsDraft(
                unit = unit, clock = cfg.clock, view = cfg.dayViewMode, textScale = cfg.appTextScalePct, theme = cfg.theme,
                score = c.openScoreMin.roundToInt(),
                temp = Ramp(at(c.tempMinF), at(c.tempMinIdealF), at(c.tempIdealF), at(c.maxTempF)),
                lineCold = at(c.tempLineColdF), lineHot = at(c.tempLineHotF),
                dew = Ramp(at(c.dewPointMinF), at(c.dewPointMinIdealF), at(c.dewPointIdealF), at(c.dewPointMaxF)),
                aqiFull = plain(c.aqiIdeal), aqiZero = c.aqiMax.toString(),
                rainFull = plain(c.rainProbIdeal), rainZero = plain(c.rainProbMax),
                weights = AppConfig.KNOWN_SOURCES.associateWith { plain(cfg.sourceWeights[it] ?: 1.0) },
            )
        }
    }
}

/** A typed number, with either decimal mark. */
internal fun String.number(): Double? = trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

internal fun plain(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()
