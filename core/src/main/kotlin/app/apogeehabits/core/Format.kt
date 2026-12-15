package app.apogeehabits.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

object Format {
    /** 8000 → "8,000", 7.5 → "7.5", 2.25 → "2.25". */
    fun number(x: Double): String {
        if (x.isNaN() || x.isInfinite()) return "0"
        val r = (x * 100).roundToLong() / 100.0
        return if (r == Math.rint(r)) String.format(Locale.US, "%,d", r.toLong())
        else String.format(Locale.US, "%,.2f", r).trimEnd('0').trimEnd('.')
    }

    fun withUnit(x: Double, unit: String): String = if (unit.isBlank()) number(x) else "${number(x)} $unit"

    fun money(x: Double, symbol: String = "$"): String =
        if (abs(x) >= 1000) "$symbol" + String.format(Locale.US, "%,.0f", x) else "$symbol" + String.format(Locale.US, "%,.2f", x)

    /** Minutes after midnight → "7:05 AM" or "07:05". */
    fun time(minutes: Int, h24: Boolean = false): String {
        val h = minutes / 60
        val m = minutes % 60
        if (h24) return String.format(Locale.US, "%02d:%02d", h, m)
        val ampm = if (h < 12) "AM" else "PM"
        val h12 = when (val x = h % 12) { 0 -> 12; else -> x }
        return String.format(Locale.US, "%d:%02d %s", h12, m, ampm)
    }

    /** "3d 4h", "5h 12m", "12m" — a compact length of time. */
    fun duration(ms: Long): String {
        val totalMin = ms / 60_000
        val d = totalMin / (60 * 24)
        val h = (totalMin / 60) % 24
        val m = totalMin % 60
        return when {
            d > 0 -> "${d}d ${h}h"
            h > 0 -> "${h}h ${m}m"
            else -> "${m}m"
        }
    }

    fun dayShort(d: DayOfWeek): String = d.getDisplayName(TextStyle.SHORT, Locale.getDefault())
    fun dayNarrow(d: DayOfWeek): String = d.getDisplayName(TextStyle.NARROW, Locale.getDefault())
    fun dayFull(d: DayOfWeek): String = d.getDisplayName(TextStyle.FULL, Locale.getDefault())

    /** "Today", "Yesterday", "Tomorrow", "Mon, Dec 15" or with the year when it isn't this year. */
    fun date(d: LocalDate, today: LocalDate): String = when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        today.plusDays(1) -> "Tomorrow"
        else -> {
            val base = "${dayShort(d.dayOfWeek)}, ${d.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${d.dayOfMonth}"
            if (d.year == today.year) base else "$base, ${d.year}"
        }
    }

    /** What a schedule means in words: "Every day", "Mon, Wed, Fri", "3 times a week", "Every 2 days". */
    fun schedule(s: Schedule, weekStart: DayOfWeek = DayOfWeek.MONDAY): String = when (s.repeat) {
        Repeat.DAILY -> "Every day"
        Repeat.WEEKDAYS -> when {
            s.days.size == 7 -> "Every day"
            s.days == setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY) -> "Weekdays"
            s.days == setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) -> "Weekends"
            else -> orderedDays(weekStart).filter { it in s.days }.joinToString(", ") { dayShort(it) }
        }
        Repeat.PER_WEEK -> if (s.times == 1) "Once a week" else "${s.times} times a week"
        Repeat.PER_MONTH -> if (s.times == 1) "Once a month" else "${s.times} times a month"
        Repeat.EVERY_N_DAYS -> if (s.every == 1) "Every day" else "Every ${s.every} days"
    }

    fun orderedDays(first: DayOfWeek): List<DayOfWeek> = (0 until 7).map { first.plus(it.toLong()) }

    /** The goal in words: "8 glasses", "At most 2 cups", "4 steps", "Done". */
    fun goal(h: Habit): String = when (h.kind) {
        HabitKind.CHECK -> "Once"
        HabitKind.AMOUNT -> (if (h.goal == Goal.AT_MOST) "At most " else "") + withUnit(h.target, h.unit)
        HabitKind.CHECKLIST -> "${h.checklist.size} steps"
        HabitKind.QUIT -> "Stay clean"
    }
}
