package com.acwindows

import android.content.Context
import android.text.format.DateFormat
import java.time.LocalTime

/** How the app writes a time of day. Unset, it follows the phone's own setting. */
enum class Clock(val label: String) {
    H24("24 h"), H12("12 h");

    /** The shortest form, for axes and open spans: "19", "19:15" or "7p", "7:15p". 1440 ends the day. */
    fun short(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        val tail = if (m == 0) "" else ":" + m.toString().padStart(2, '0')
        return if (this == H24) "$h$tail" else "${hour12(h)}$tail${if (h % 24 < 12) "a" else "p"}"
    }

    /** For one moment standing on its own: "19:00" or "7:00 PM". */
    fun full(minutes: Int): String {
        val h = minutes / 60 % 24
        val m = (minutes % 60).toString().padStart(2, '0')
        return if (this == H24) "$h:$m" else "${hour12(h)}:$m ${if (h < 12) "AM" else "PM"}"
    }

    fun full(time: LocalTime): String = full(time.hour * 60 + time.minute)

    /** [full], less its spaces, where other numbers share the line: "19:00" or "7p". */
    fun compact(minutes: Int): String = if (this == H24) full(minutes) else short(minutes)

    private fun hour12(h: Int) = (h % 12).let { if (it == 0) 12 else it }

    companion object {
        private const val KEY = "clock"
        private fun prefs(context: Context) = context.getSharedPreferences("ac_windows", Context.MODE_PRIVATE)

        fun load(context: Context): Clock =
            entries.firstOrNull { it.name == prefs(context).getString(KEY, null) }
                ?: if (DateFormat.is24HourFormat(context)) H24 else H12

        fun save(context: Context, clock: Clock) = prefs(context).edit().putString(KEY, clock.name).apply()
    }
}

/** Minutes after midnight of a row's local ISO time; 0 when it can't be read. */
internal fun minutesOf(iso: String): Int = runCatching {
    iso.substring(11, 13).toInt() * 60 + iso.substring(14, 16).toInt()
}.getOrDefault(0)
