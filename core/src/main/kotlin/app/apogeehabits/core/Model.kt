package app.apogeehabits.core

import java.time.DayOfWeek
import java.time.LocalDate

/** What kind of habit this is. */
enum class HabitKind(val label: String) {
    /** Done or not done (tap once). */
    CHECK("Yes / no"),
    /** A number toward a target: glasses of water, pages, minutes, steps. */
    AMOUNT("Amount"),
    /** A short routine of steps, each ticked off. */
    CHECKLIST("Checklist"),
    /** A bad habit to stop: counts clean time since the last slip. */
    QUIT("Quit"),
}

/** For [HabitKind.AMOUNT]: reach at least the target (water) or stay at most at it (coffee, screen time). */
enum class Goal(val label: String) { AT_LEAST("At least"), AT_MOST("At most") }

/** How often the habit is due. */
enum class Repeat(val label: String) {
    DAILY("Every day"),
    WEEKDAYS("Chosen days"),
    PER_WEEK("Times a week"),
    PER_MONTH("Times a month"),
    EVERY_N_DAYS("Every few days"),
}

enum class TimeOfDay(val label: String) {
    MORNING("Morning"), AFTERNOON("Afternoon"), EVENING("Evening"), ANYTIME("Anytime");
}

/**
 * Health Connect data that can fill an [HabitKind.AMOUNT] habit on its own.
 * [unit] is what the habit shows; [defaultTarget] is used when the habit is created.
 */
enum class HealthSource(val label: String, val unit: String, val defaultTarget: Double, val step: Double, val atMost: Boolean = false, val measured: Boolean = false) {
    NONE("Off", "", 0.0, 1.0),
    STEPS("Steps", "steps", 8000.0, 500.0, measured = true),
    EXERCISE("Exercise minutes", "min", 30.0, 5.0, measured = true),
    SLEEP("Sleep", "h", 7.5, 0.5, measured = true),
    WATER("Water", "ml", 2000.0, 250.0),
    DISTANCE("Distance", "km", 5.0, 0.5, measured = true),
    ACTIVE_CALORIES("Active calories", "kcal", 400.0, 50.0, measured = true),
    // Food you log in Google Health (or any app that writes nutrition to Health Connect).
    CALORIES_IN("Calories eaten", "kcal", 2000.0, 100.0, atMost = true),
    PROTEIN("Protein", "g", 100.0, 10.0),
    CARBS("Carbs", "g", 250.0, 10.0, atMost = true),
    FAT("Fat", "g", 70.0, 5.0, atMost = true),
}

data class Schedule(
    val repeat: Repeat = Repeat.DAILY,
    /** For [Repeat.WEEKDAYS]. */
    val days: Set<DayOfWeek> = ALL_DAYS,
    /** For [Repeat.PER_WEEK] and [Repeat.PER_MONTH]: how many times in the period. */
    val times: Int = 3,
    /** For [Repeat.EVERY_N_DAYS]. */
    val every: Int = 2,
) {
    val isPeriodic: Boolean get() = repeat == Repeat.PER_WEEK || repeat == Repeat.PER_MONTH

    companion object {
        val ALL_DAYS: Set<DayOfWeek> = DayOfWeek.values().toSet()
    }
}

data class ChecklistItem(val id: String, val text: String)

/** Days a habit is on hold (holiday, illness): they never break a streak. [to] null = until resumed. */
data class Pause(val from: LocalDate, val to: LocalDate?) {
    fun contains(d: LocalDate): Boolean = !d.isBefore(from) && (to == null || !d.isAfter(to))
}

data class Habit(
    val id: String,
    val name: String,
    val description: String = "",
    val icon: String = "check",
    /** ARGB, e.g. 0xFF2E7D6B. */
    val color: Long = 0xFF2E7D6BL,
    val kind: HabitKind = HabitKind.CHECK,
    val goal: Goal = Goal.AT_LEAST,
    val target: Double = 1.0,
    val unit: String = "",
    /** How much one tap of "+" adds. */
    val step: Double = 1.0,
    val schedule: Schedule = Schedule(),
    val timeOfDay: TimeOfDay = TimeOfDay.ANYTIME,
    val category: String = "",
    /** Reminder times, minutes after midnight. */
    val reminders: List<Int> = emptyList(),
    /** Stay quiet when the habit is already done. */
    val remindOnlyIfOpen: Boolean = true,
    /** Habit stacking: remind about this habit right after the habit with this id is done. */
    val stackAfter: String = "",
    val health: HealthSource = HealthSource.NONE,
    val checklist: List<ChecklistItem> = emptyList(),
    /** For [HabitKind.QUIT]: when the person stopped (epoch millis). */
    val quitSince: Long = 0L,
    /** For [HabitKind.QUIT]: what the habit used to cost a day. */
    val costPerDay: Double = 0.0,
    /** For [HabitKind.QUIT]: how many a day before quitting (cans, cigarettes), for "avoided" counts. */
    val unitsPerDay: Double = 0.0,
    val reasons: List<String> = emptyList(),
    val startDate: LocalDate,
    val pauses: List<Pause> = emptyList(),
    val archived: Boolean = false,
    val order: Int = 0,
    val createdAt: Long = 0L,
) {
    val isQuit: Boolean get() = kind == HabitKind.QUIT
    val isAuto: Boolean get() = kind == HabitKind.AMOUNT && health != HealthSource.NONE
    /** Counted by a phone or watch, so tapping "+" would only add something that never happened. Water and food are still logged by hand. */
    val isMeasured: Boolean get() = isAuto && health.measured
}

/** One day of one habit. Missing entry = nothing logged. */
data class Entry(
    val value: Double = 0.0,
    val skipped: Boolean = false,
    val note: String = "",
    /** Ticked checklist item ids. */
    val checked: Set<String> = emptySet(),
    /** Filled in from Health Connect. */
    val auto: Boolean = false,
    val updatedAt: Long = 0L,
) {
    val isEmpty: Boolean get() = value == 0.0 && !skipped && note.isBlank() && checked.isEmpty()
}

/** A slip on a quit habit. */
data class Slip(val id: String, val habitId: String, val at: Long, val note: String = "")

enum class Priority(val label: String) { NONE("None"), LOW("Low"), MEDIUM("Medium"), HIGH("High") }

enum class TaskRepeat(val label: String) {
    NONE("Doesn't repeat"), DAILY("Every day"), WEEKDAYS("Weekdays"), WEEKLY("Every week"), MONTHLY("Every month"), YEARLY("Every year")
}

data class SubTask(val id: String, val text: String, val done: Boolean = false)

data class Task(
    val id: String,
    val title: String,
    val notes: String = "",
    val due: LocalDate? = null,
    /** Minutes after midnight, or null for "any time that day". */
    val time: Int? = null,
    val priority: Priority = Priority.NONE,
    val repeat: TaskRepeat = TaskRepeat.NONE,
    val remind: Boolean = false,
    val done: Boolean = false,
    val doneAt: Long = 0L,
    val subtasks: List<SubTask> = emptyList(),
    val category: String = "",
    val order: Int = 0,
    val createdAt: Long = 0L,
)

data class Category(val id: String, val name: String, val color: Long)

/** Everything the person has made: this is also exactly what a backup holds. */
data class AppData(
    val habits: List<Habit> = emptyList(),
    /** habit id → day → entry */
    val entries: Map<String, Map<LocalDate, Entry>> = emptyMap(),
    val slips: List<Slip> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val categories: List<Category> = emptyList(),
    /** When the data last changed (epoch millis), so backups can tell which copy is newer. */
    val savedAt: Long = 0L,
) {
    fun habit(id: String): Habit? = habits.firstOrNull { it.id == id }
    fun entriesOf(id: String): Map<LocalDate, Entry> = entries[id] ?: emptyMap()
    fun entry(id: String, d: LocalDate): Entry? = entries[id]?.get(d)
    fun slipsOf(id: String): List<Slip> = slips.filter { it.habitId == id }.sortedBy { it.at }
    val activeHabits: List<Habit> get() = habits.filter { !it.archived }.sortedBy { it.order }
    val isEmpty: Boolean get() = habits.isEmpty() && tasks.isEmpty()
}
