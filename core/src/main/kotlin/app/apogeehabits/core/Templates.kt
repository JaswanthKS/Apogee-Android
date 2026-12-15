package app.apogeehabits.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)

/** Ready-made habits for the "New habit" page. */
data class Template(
    val name: String,
    val icon: String,
    val color: Long,
    val kind: HabitKind = HabitKind.CHECK,
    val goal: Goal = Goal.AT_LEAST,
    val target: Double = 1.0,
    val unit: String = "",
    val step: Double = 1.0,
    val schedule: Schedule = Schedule(),
    val timeOfDay: TimeOfDay = TimeOfDay.ANYTIME,
    val health: HealthSource = HealthSource.NONE,
    val checklist: List<String> = emptyList(),
    val costPerDay: Double = 0.0,
    val unitsPerDay: Double = 0.0,
    val group: String = "Health",
) {
    fun toHabit(today: LocalDate, now: Long, order: Int): Habit = Habit(
        id = newId(), name = name, icon = icon, color = color, kind = kind, goal = goal, target = target, unit = unit,
        step = step, schedule = schedule, timeOfDay = timeOfDay, health = health,
        checklist = checklist.map { ChecklistItem(newId(), it) },
        quitSince = if (kind == HabitKind.QUIT) now else 0L, costPerDay = costPerDay, unitsPerDay = unitsPerDay,
        startDate = today, order = order, createdAt = now,
    )
}

object Templates {
    private val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)

    val all = listOf(
        Template("Drink water", "water", 0xFF2E6DA4, HabitKind.AMOUNT, target = 8.0, unit = "glasses", timeOfDay = TimeOfDay.ANYTIME),
        Template("Walk 8,000 steps", "walk", 0xFF2E7D6B, HabitKind.AMOUNT, target = 8000.0, unit = "steps", step = 500.0, health = HealthSource.STEPS),
        Template("Sleep 7½ hours", "moon", 0xFF5B5BD6, HabitKind.AMOUNT, target = 7.5, unit = "h", step = 0.5, health = HealthSource.SLEEP, timeOfDay = TimeOfDay.MORNING),
        Template("Eat 100 g protein", "apple", 0xFFB0413E, HabitKind.AMOUNT, target = 100.0, unit = "g", step = 10.0, health = HealthSource.PROTEIN),
        Template("Stay under 2,000 kcal", "apple", 0xFFB0413E, HabitKind.AMOUNT, goal = Goal.AT_MOST, target = 2000.0, unit = "kcal", step = 100.0, health = HealthSource.CALORIES_IN),
        Template("Exercise 30 min", "dumbbell", 0xFFC2410C, HabitKind.AMOUNT, target = 30.0, unit = "min", step = 5.0, health = HealthSource.EXERCISE),
        Template("Workout", "dumbbell", 0xFFC2410C, schedule = Schedule(Repeat.PER_WEEK, times = 3)),
        Template("Read", "book", 0xFF7A4FC2, HabitKind.AMOUNT, target = 20.0, unit = "pages", step = 5.0, timeOfDay = TimeOfDay.EVENING, group = "Mind"),
        Template("Meditate", "lotus", 0xFF0E8A7E, HabitKind.AMOUNT, target = 10.0, unit = "min", step = 5.0, timeOfDay = TimeOfDay.MORNING, group = "Mind"),
        Template("Journal", "pen", 0xFFB45309, timeOfDay = TimeOfDay.EVENING, group = "Mind"),
        Template("Gratitude: 3 things", "heart", 0xFFD6457A, timeOfDay = TimeOfDay.EVENING, group = "Mind"),
        Template("Stretch routine", "stretch", 0xFFB0306E, HabitKind.CHECKLIST, timeOfDay = TimeOfDay.EVENING,
            checklist = listOf("Neck rolls · 1 min", "Hamstrings · 2 min", "Hip openers · 2 min", "Child’s pose · 1 min")),
        Template("Morning routine", "sun", 0xFFD97706, HabitKind.CHECKLIST, timeOfDay = TimeOfDay.MORNING,
            checklist = listOf("Make the bed", "Glass of water", "Stretch", "Plan the day")),
        Template("Take vitamins", "pill", 0xFF15803D, timeOfDay = TimeOfDay.MORNING),
        Template("Floss", "tooth", 0xFF0891B2, timeOfDay = TimeOfDay.EVENING),
        Template("Learn a language", "globe", 0xFF4F46E5, HabitKind.AMOUNT, target = 15.0, unit = "min", step = 5.0, group = "Mind"),
        Template("Practice an instrument", "music", 0xFF9333EA, HabitKind.AMOUNT, target = 20.0, unit = "min", step = 5.0, schedule = Schedule(Repeat.WEEKDAYS, weekdays), group = "Mind"),
        Template("Screen time limit", "phone", 0xFF64748B, HabitKind.AMOUNT, Goal.AT_MOST, target = 120.0, unit = "min", step = 15.0, timeOfDay = TimeOfDay.EVENING, group = "Less of"),
        Template("Coffee limit", "coffee", 0xFF92400E, HabitKind.AMOUNT, Goal.AT_MOST, target = 2.0, unit = "cups", group = "Less of"),
        Template("Save money", "piggy", 0xFF047857, schedule = Schedule(Repeat.PER_WEEK, times = 1), group = "Life"),
        Template("Call family", "phone_call", 0xFFDB2777, schedule = Schedule(Repeat.PER_WEEK, times = 2), group = "Life"),
        Template("Tidy up 10 min", "broom", 0xFF0F766E, timeOfDay = TimeOfDay.EVENING, group = "Life"),
        Template("No soda", "soda", 0xFFB45309, HabitKind.QUIT, costPerDay = 3.0, unitsPerDay = 1.0, group = "Quit"),
        Template("Quit smoking", "smoke", 0xFF7C2D12, HabitKind.QUIT, costPerDay = 10.0, unitsPerDay = 10.0, group = "Quit"),
        Template("No alcohol", "glass", 0xFF9F1239, HabitKind.QUIT, costPerDay = 8.0, unitsPerDay = 2.0, group = "Quit"),
        Template("No junk food", "burger", 0xFFC2410C, HabitKind.QUIT, costPerDay = 6.0, group = "Quit"),
        Template("No doomscrolling", "phone", 0xFF475569, HabitKind.QUIT, group = "Quit"),
    )

    val groups: List<String> get() = all.map { it.group }.distinct()
}
