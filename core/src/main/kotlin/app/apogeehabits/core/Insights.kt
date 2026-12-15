package app.apogeehabits.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class Insight(val icon: String, val title: String, val body: String)

data class HabitReport(val habit: Habit, val rate: Rate, val streak: Streak, val strength: Double)

data class PeriodReport(
    val from: LocalDate,
    val to: LocalDate,
    val rate: Rate,
    /** The same length of time just before, to compare against. */
    val previous: Rate,
    val perfectDays: Int,
    val days: List<Pair<LocalDate, Rate>>,
    val habits: List<HabitReport>,
    val tasksDone: Int,
)

object Insights {
    fun report(
        data: AppData, from: LocalDate, to: LocalDate, today: LocalDate, weekStart: DayOfWeek, zone: ZoneId,
        now: Long = System.currentTimeMillis(),
    ): PeriodReport {
        val end = minOf(to, today)
        val days = mutableListOf<Pair<LocalDate, Rate>>()
        var d = from
        while (!d.isAfter(end)) {
            days += d to HabitMath.daySummary(data, d, today, weekStart, zone)
            d = d.plusDays(1)
        }
        val length = ChronoUnit.DAYS.between(from, to) + 1
        val prevFrom = from.minusDays(length)
        val prevTo = from.minusDays(1)
        var prev = Rate(0, 0)
        d = prevFrom
        while (!d.isAfter(prevTo)) {
            prev += HabitMath.daySummary(data, d, today, weekStart, zone)
            d = d.plusDays(1)
        }
        val habits = data.activeHabits.map { h ->
            val e = data.entriesOf(h.id)
            val slips = HabitMath.slipDays(data.slips, h.id, zone)
            HabitReport(
                h,
                HabitMath.rate(h, e, slips, from, to, today, weekStart, zone),
                HabitMath.streak(h, e, data.slips, today, weekStart, zone, now),
                HabitMath.strength(h, e, slips, today, zone),
            )
        }
        val tasksDone = data.tasks.count { it.done && it.doneAt > 0 && HabitMath.dayOf(it.doneAt, zone).let { x -> !x.isBefore(from) && !x.isAfter(to) } }
        return PeriodReport(
            from, to,
            days.fold(Rate(0, 0)) { a, b -> a + b.second },
            prev,
            days.count { it.second.total > 0 && it.second.done == it.second.total },
            days, habits, tasksDone,
        )
    }

    /** How the days of the week compare over the last [weeks] weeks. */
    fun weekdayRates(data: AppData, today: LocalDate, weekStart: DayOfWeek, zone: ZoneId, weeks: Int = 8): Map<DayOfWeek, Rate> {
        val out = DayOfWeek.values().associateWith { Rate(0, 0) }.toMutableMap()
        var d = today.minusDays(weeks * 7L - 1)
        while (!d.isAfter(today)) {
            // today isn't over, so it would always look worse
            if (d != today) out[d.dayOfWeek] = out.getValue(d.dayOfWeek) + HabitMath.daySummary(data, d, today, weekStart, zone)
            d = d.plusDays(1)
        }
        return out
    }

    /** Short, plain observations for the Insights page, most useful first. */
    fun cards(data: AppData, today: LocalDate, weekStart: DayOfWeek, zone: ZoneId, now: Long = System.currentTimeMillis()): List<Insight> {
        val out = mutableListOf<Insight>()
        if (data.activeHabits.isEmpty()) return out

        val thisWeek = HabitMath.weekStart(today, weekStart)
        val week = report(data, thisWeek, thisWeek.plusDays(6), today, weekStart, zone, now)
        if (week.rate.total > 0 && week.previous.total > 0) {
            val diff = week.rate.percent - week.previous.percent
            out += Insight(
                if (diff >= 0) "trend_up" else "trend_down",
                "This week: ${week.rate.percent}%",
                when {
                    diff > 0 -> "Up $diff points on last week (${week.previous.percent}%). Keep it going."
                    diff < 0 -> "Down ${-diff} points on last week (${week.previous.percent}%). One good day turns it around."
                    else -> "Same as last week. Steady."
                },
            )
        }

        val month = report(data, today.minusDays(29), today, today, weekStart, zone, now)
        val tracked = month.habits.filter { !it.habit.isQuit && it.rate.total >= 7 }
        tracked.maxByOrNull { it.rate.fraction }?.takeIf { it.rate.fraction >= 0.6 }?.let {
            out += Insight("star", "Most consistent: ${it.habit.name}", "${it.rate.done} of ${it.rate.total} times in the last 30 days.")
        }
        tracked.minByOrNull { it.rate.fraction }?.takeIf { it.rate.fraction < 0.5 && tracked.size > 1 }?.let {
            out += Insight(
                "lightbulb", "Needs a hand: ${it.habit.name}",
                "${it.rate.done} of ${it.rate.total} in 30 days. Try a smaller goal, a reminder, or stacking it after a habit you never miss.",
            )
        }

        val days = weekdayRates(data, today, weekStart, zone).filterValues { it.total >= 4 }
        if (days.size >= 5) {
            val best = days.maxByOrNull { it.value.fraction }!!
            val worst = days.minByOrNull { it.value.fraction }!!
            if (best.value.percent - worst.value.percent >= 15) {
                out += Insight(
                    "calendar", "${Format.dayFull(best.key)}s are your best day",
                    "${best.value.percent}% done on ${Format.dayFull(best.key)}s, ${worst.value.percent}% on ${Format.dayFull(worst.key)}s (last 8 weeks).",
                )
            }
        }

        month.habits.filter { !it.habit.isQuit && it.streak.current >= 3 }.maxByOrNull { it.streak.current }?.let {
            out += Insight("flame", "${it.streak.unit.of(it.streak.current)} of ${it.habit.name}", "Your longest streak going right now. Best ever: ${it.streak.unit.of(it.streak.best)}.")
        }

        data.activeHabits.filter { it.isQuit }.forEach { h ->
            val q = QuitMath.stats(h, data.slips, now, zone)
            val days = (q.currentMs / HabitMath.DAY_MS).toInt()
            val saved = if (h.costPerDay > 0) " · ${Format.money(q.moneySaved)} saved" else ""
            out += Insight("shield", "${h.name}: ${StreakUnit.DAYS.of(days)} clean$saved", QuitMath.next(q.currentMs)?.let { "Next milestone: ${it.label}." } ?: "Every milestone reached.")
        }

        val byTime = TimeOfDay.values().filter { it != TimeOfDay.ANYTIME }.mapNotNull { t ->
            val list = month.habits.filter { it.habit.timeOfDay == t && !it.habit.isQuit }
            if (list.isEmpty()) null else t to list.fold(Rate(0, 0)) { a, b -> a + b.rate }
        }.filter { it.second.total >= 10 }
        if (byTime.size >= 2) {
            val b = byTime.maxByOrNull { it.second.fraction }!!
            out += Insight("sun", "${b.first.label} habits stick best", "${b.second.percent}% done in the last 30 days.")
        }

        if (month.perfectDays > 0) {
            out += Insight("trophy", "${month.perfectDays} perfect ${if (month.perfectDays == 1) "day" else "days"}", "Every habit done, in the last 30 days.")
        }
        if (week.tasksDone > 0) out += Insight("check", "${week.tasksDone} ${if (week.tasksDone == 1) "task" else "tasks"} done this week", "Nice work clearing your list.")
        return out
    }
}
