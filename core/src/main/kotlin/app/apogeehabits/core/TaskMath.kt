package app.apogeehabits.core

import java.time.DayOfWeek
import java.time.LocalDate

object TaskMath {
    /** The next date a repeating task is due after [from]. */
    fun nextDue(t: Task, from: LocalDate): LocalDate? = when (t.repeat) {
        TaskRepeat.NONE -> null
        TaskRepeat.DAILY -> from.plusDays(1)
        TaskRepeat.WEEKDAYS -> {
            var d = from.plusDays(1)
            while (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY) d = d.plusDays(1)
            d
        }
        TaskRepeat.WEEKLY -> from.plusWeeks(1)
        TaskRepeat.MONTHLY -> from.plusMonths(1)
        TaskRepeat.YEARLY -> from.plusYears(1)
    }

    /**
     * Marks [t] done. A repeating task also gets its next copy (same task, next date, sub-tasks unticked),
     * so the history of finished ones stays.
     */
    fun complete(t: Task, now: Long, today: LocalDate, newId: String): Pair<Task, Task?> {
        val done = t.copy(done = true, doneAt = now)
        val base = t.due ?: today
        var next = nextDue(t, base)
        // a long-overdue daily task shouldn't come back for every missed day: jump to today or later
        while (next != null && next.isBefore(today)) next = nextDue(t, next)
        val copy = next?.let { t.copy(id = newId, due = it, done = false, doneAt = 0L, subtasks = t.subtasks.map { s -> s.copy(done = false) }, createdAt = now) }
        return done to copy
    }

    private val order = compareBy<Task>({ it.due }, { -it.priority.ordinal }, { it.time ?: Int.MAX_VALUE }, { it.order }, { it.createdAt })

    /** Not done and due today or earlier, overdue first. */
    fun forDay(tasks: List<Task>, d: LocalDate, today: LocalDate): List<Task> =
        tasks.filter { !it.done && it.due != null && (it.due == d || (d == today && it.due.isBefore(today))) }.sortedWith(order)

    fun upcoming(tasks: List<Task>, today: LocalDate): List<Task> =
        tasks.filter { !it.done && it.due != null && it.due.isAfter(today) }.sortedWith(order)

    /** Tasks without a date. */
    fun someday(tasks: List<Task>): List<Task> =
        tasks.filter { !it.done && it.due == null }.sortedWith(compareBy<Task>({ -it.priority.ordinal }, { it.order }, { it.createdAt }))

    fun recentlyDone(tasks: List<Task>, now: Long, days: Int = 7): List<Task> =
        tasks.filter { it.done && now - it.doneAt <= days * HabitMath.DAY_MS }.sortedByDescending { it.doneAt }

    /** Tasks finished on [d] (for the history on a day). */
    fun doneOn(tasks: List<Task>, d: LocalDate, zone: java.time.ZoneId): List<Task> =
        tasks.filter { it.done && it.doneAt > 0 && HabitMath.dayOf(it.doneAt, zone) == d }

    fun isOverdue(t: Task, today: LocalDate, minuteNow: Int): Boolean {
        val due = t.due ?: return false
        if (t.done) return false
        return due.isBefore(today) || (due == today && t.time != null && t.time < minuteNow)
    }
}
