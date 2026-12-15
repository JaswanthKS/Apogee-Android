package app.apogeehabits.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** How one day looks for one habit. */
enum class DayState {
    /** Goal reached. */
    DONE,
    /** Some progress, but the goal wasn't reached (a past day). */
    PARTIAL,
    /** Due and not done (a past day). */
    MISSED,
    /** Marked as skipped: never breaks a streak. */
    SKIPPED,
    /** The habit was on hold. */
    PAUSED,
    /** Not a day this habit is due. */
    NOT_DUE,
    /** Today, not done yet. */
    OPEN,
    FUTURE,
    BEFORE_START,
}

enum class StreakUnit(val one: String, val many: String) {
    DAYS("day", "days"), WEEKS("week", "weeks"), MONTHS("month", "months");

    fun of(n: Int) = "$n ${if (n == 1) one else many}"
}

data class Streak(val current: Int, val best: Int, val unit: StreakUnit)

/** done of total. */
data class Rate(val done: Int, val total: Int) {
    val fraction: Double get() = if (total == 0) 0.0 else done.toDouble() / total
    val percent: Int get() = (fraction * 100).roundToInt()
    operator fun plus(o: Rate) = Rate(done + o.done, total + o.total)
}

/** A habit as it shows on a day's list. */
data class DayItem(
    val habit: Habit,
    val state: DayState,
    val entry: Entry?,
    /** 0..1 toward today's goal (for "at most" habits: how much of the limit is used). */
    val progress: Double,
    val done: Boolean,
    /** For "times a week/month" habits: how many done so far this period, and how many are needed. */
    val periodDone: Int = 0,
    val periodQuota: Int = 0,
)

/**
 * All the habit arithmetic: what is due, what counts as done, streaks, habit strength and rates.
 * Everything here is a pure function of the data and "today", so it is easy to test.
 */
object HabitMath {
    /** Loop-style habit strength: each day moves the score 1/13 of a half-life toward that day's result. */
    private val DECAY = 0.5.pow(1.0 / 13.0)

    fun dayOf(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /** The first day that counts: the start date, or for a quit habit the day the person stopped. */
    fun firstDay(h: Habit, zone: ZoneId): LocalDate =
        if (h.isQuit && h.quitSince > 0) dayOf(h.quitSince, zone) else h.startDate

    fun isPaused(h: Habit, d: LocalDate): Boolean = h.pauses.any { it.contains(d) }

    fun weekStart(d: LocalDate, first: DayOfWeek): LocalDate = d.with(TemporalAdjusters.previousOrSame(first))

    /** Is the habit due on [d]? "Times a week/month" habits can be done on any day. */
    fun scheduledOn(h: Habit, d: LocalDate): Boolean = when (h.schedule.repeat) {
        Repeat.DAILY, Repeat.PER_WEEK, Repeat.PER_MONTH -> true
        Repeat.WEEKDAYS -> d.dayOfWeek in h.schedule.days
        Repeat.EVERY_N_DAYS -> {
            val n = ChronoUnit.DAYS.between(h.startDate, d)
            n >= 0 && n % h.schedule.every.coerceAtLeast(1) == 0L
        }
    }

    /** Has the day's goal been reached? (Quit habits are handled with slips instead.) */
    fun isComplete(h: Habit, e: Entry?): Boolean {
        if (e == null) return h.kind == HabitKind.AMOUNT && h.goal == Goal.AT_MOST
        if (e.skipped) return false
        return when (h.kind) {
            HabitKind.CHECK -> e.value >= 1.0
            HabitKind.AMOUNT -> if (h.goal == Goal.AT_LEAST) e.value >= h.target - 1e-9 else e.value <= h.target + 1e-9
            HabitKind.CHECKLIST ->
                if (h.checklist.isEmpty()) e.value >= 1.0 else h.checklist.all { it.id in e.checked }
            HabitKind.QUIT -> false
        }
    }

    /** 0..1 toward the goal. For "at most" habits this is how much of the limit is used (over 1 = over the limit). */
    fun progress(h: Habit, e: Entry?): Double = when (h.kind) {
        HabitKind.CHECK -> if ((e?.value ?: 0.0) >= 1.0) 1.0 else 0.0
        HabitKind.AMOUNT -> if (h.target <= 0) 0.0 else (e?.value ?: 0.0) / h.target
        HabitKind.CHECKLIST ->
            if (h.checklist.isEmpty()) (if ((e?.value ?: 0.0) >= 1.0) 1.0 else 0.0)
            else h.checklist.count { it.id in (e?.checked ?: emptySet()) }.toDouble() / h.checklist.size
        HabitKind.QUIT -> 0.0
    }

    /** Credit a day gets toward habit strength (0..1). */
    private fun credit(h: Habit, e: Entry?): Double = when {
        h.kind == HabitKind.AMOUNT && h.goal == Goal.AT_MOST -> if (isComplete(h, e)) 1.0 else 0.0
        else -> min(1.0, progress(h, e))
    }

    fun slipDays(slips: List<Slip>, habitId: String, zone: ZoneId): Set<LocalDate> =
        slips.asSequence().filter { it.habitId == habitId }.map { dayOf(it.at, zone) }.toSet()

    fun dayState(
        h: Habit, d: LocalDate, entries: Map<LocalDate, Entry>, slipDays: Set<LocalDate>, today: LocalDate, zone: ZoneId,
    ): DayState {
        if (d.isBefore(firstDay(h, zone))) return DayState.BEFORE_START
        if (d.isAfter(today)) return DayState.FUTURE
        if (isPaused(h, d)) return DayState.PAUSED
        val e = entries[d]
        if (e?.skipped == true) return DayState.SKIPPED
        if (h.isQuit) return if (d in slipDays) DayState.MISSED else DayState.DONE
        val complete = isComplete(h, e)
        if (h.kind == HabitKind.AMOUNT && h.goal == Goal.AT_MOST) {
            // a limit: fine unless it was gone over (or, before the day is logged, still fine)
            return if (complete) DayState.DONE else if (d == today) DayState.OPEN else DayState.MISSED
        }
        if (complete) return DayState.DONE
        val p = progress(h, e)
        if (h.schedule.isPeriodic) return when {
            d == today -> DayState.OPEN
            p > 0 -> DayState.PARTIAL
            else -> DayState.NOT_DUE
        }
        if (!scheduledOn(h, d)) return DayState.NOT_DUE
        if (d == today) return DayState.OPEN
        return if (p > 0) DayState.PARTIAL else DayState.MISSED
    }

    // ---------- "times a week / month" ----------

    fun periodRange(h: Habit, d: LocalDate, weekStart: DayOfWeek): Pair<LocalDate, LocalDate> =
        if (h.schedule.repeat == Repeat.PER_MONTH) d.withDayOfMonth(1) to d.with(TemporalAdjusters.lastDayOfMonth())
        else weekStart(d, weekStart).let { it to it.plusDays(6) }

    /** How many times it is needed in the period holding [d] (fewer in the first, partial period and for skipped days). */
    fun periodQuota(h: Habit, d: LocalDate, entries: Map<LocalDate, Entry>, weekStart: DayOfWeek, zone: ZoneId): Int {
        val (from, to) = periodRange(h, d, weekStart)
        val first = firstDay(h, zone)
        val len = ChronoUnit.DAYS.between(from, to).toInt() + 1
        var available = 0
        var skipped = 0
        var day = from
        while (!day.isAfter(to)) {
            if (!day.isBefore(first) && !isPaused(h, day)) {
                available++
                if (entries[day]?.skipped == true) skipped++
            }
            day = day.plusDays(1)
        }
        if (available == 0) return 0
        val scaled = if (available >= len) h.schedule.times else ceil(h.schedule.times * available.toDouble() / len).toInt()
        return max(0, scaled - skipped)
    }

    /** Completed days in the period holding [d], counting only days up to [upTo]. */
    fun periodDone(h: Habit, d: LocalDate, entries: Map<LocalDate, Entry>, weekStart: DayOfWeek, upTo: LocalDate): Int {
        val (from, to) = periodRange(h, d, weekStart)
        val end = if (to.isAfter(upTo)) upTo else to
        var n = 0
        var day = from
        while (!day.isAfter(end)) {
            if (!day.isBefore(h.startDate) && isComplete(h, entries[day])) n++
            day = day.plusDays(1)
        }
        return n
    }

    // ---------- a day's list ----------

    /** Should the habit show on the list for [d]? */
    fun showsOn(h: Habit, d: LocalDate, zone: ZoneId): Boolean =
        !h.archived && !d.isBefore(firstDay(h, zone)) && !isPaused(h, d) &&
            (h.isQuit || h.schedule.isPeriodic || scheduledOn(h, d))

    fun dayItems(data: AppData, d: LocalDate, today: LocalDate, weekStart: DayOfWeek, zone: ZoneId): List<DayItem> =
        data.activeHabits.filter { showsOn(it, d, zone) }.map { h -> dayItem(data, h, d, today, weekStart, zone) }
            .sortedWith(compareBy({ it.habit.timeOfDay.ordinal }, { it.habit.order }))

    fun dayItem(data: AppData, h: Habit, d: LocalDate, today: LocalDate, weekStart: DayOfWeek, zone: ZoneId): DayItem {
        val entries = data.entriesOf(h.id)
        val slips = if (h.isQuit) slipDays(data.slips, h.id, zone) else emptySet()
        val state = dayState(h, d, entries, slips, today, zone)
        val e = entries[d]
        if (h.schedule.isPeriodic && !h.isQuit) {
            val quota = periodQuota(h, d, entries, weekStart, zone)
            val doneN = periodDone(h, d, entries, weekStart, d)
            return DayItem(h, state, e, progress(h, e), isComplete(h, e) || doneN >= quota, doneN, quota)
        }
        val done = when {
            h.isQuit -> d !in slips
            state == DayState.SKIPPED -> false
            else -> isComplete(h, e)
        }
        return DayItem(h, state, e, progress(h, e), done)
    }

    /** done / total for one day across all habits (what the day's progress ring shows). */
    fun daySummary(data: AppData, d: LocalDate, today: LocalDate, weekStart: DayOfWeek, zone: ZoneId): Rate {
        var done = 0
        var total = 0
        for (h in data.activeHabits) {
            if (!showsOn(h, d, zone) || d.isAfter(today)) continue
            val item = dayItem(data, h, d, today, weekStart, zone)
            if (item.state == DayState.SKIPPED) continue
            if (h.schedule.isPeriodic && !h.isQuit) {
                // a rest day for a "3 times a week" habit doesn't count against the day
                val doneThatDay = isComplete(h, item.entry)
                if (doneThatDay) { done++; total++ } else if (d == today && !item.done) total++
                continue
            }
            total++
            if (item.done) done++
        }
        return Rate(done, total)
    }

    // ---------- streaks ----------

    fun streak(
        h: Habit, entries: Map<LocalDate, Entry>, slips: List<Slip>, today: LocalDate, weekStart: DayOfWeek, zone: ZoneId,
        now: Long = System.currentTimeMillis(),
    ): Streak {
        if (h.isQuit) {
            val q = QuitMath.stats(h, slips, now, zone)
            return Streak((q.currentMs / DAY_MS).toInt(), (q.bestMs / DAY_MS).toInt(), StreakUnit.DAYS)
        }
        if (h.schedule.isPeriodic) return periodStreak(h, entries, today, weekStart, zone)
        var run = 0
        var best = 0
        var d = firstDay(h, zone)
        while (!d.isAfter(today)) {
            when (dayState(h, d, entries, emptySet(), today, zone)) {
                DayState.DONE -> if (scheduledOn(h, d)) { run++; best = max(best, run) }
                DayState.MISSED, DayState.PARTIAL -> run = 0
                else -> Unit
            }
            d = d.plusDays(1)
        }
        return Streak(run, best, StreakUnit.DAYS)
    }

    private fun periodStreak(h: Habit, entries: Map<LocalDate, Entry>, today: LocalDate, weekStart: DayOfWeek, zone: ZoneId): Streak {
        val unit = if (h.schedule.repeat == Repeat.PER_MONTH) StreakUnit.MONTHS else StreakUnit.WEEKS
        var run = 0
        var best = 0
        var p = periodRange(h, firstDay(h, zone), weekStart).first
        while (!p.isAfter(today)) {
            val (_, end) = periodRange(h, p, weekStart)
            val quota = periodQuota(h, p, entries, weekStart, zone)
            val done = periodDone(h, p, entries, weekStart, today)
            when {
                quota == 0 -> Unit
                done >= quota -> { run++; best = max(best, run) }
                !end.isBefore(today) -> Unit // this period isn't over yet
                else -> run = 0
            }
            p = end.plusDays(1)
        }
        return Streak(run, best, unit)
    }

    // ---------- habit strength ----------

    /** Habit strength (0..1) on each of [samples] (ascending dates). */
    fun strengthSeries(
        h: Habit, entries: Map<LocalDate, Entry>, slipDays: Set<LocalDate>, today: LocalDate, zone: ZoneId, samples: List<LocalDate>,
    ): List<Double> {
        val out = DoubleArray(samples.size)
        if (samples.isEmpty()) return emptyList()
        var si = 0
        val first = firstDay(h, zone)
        while (si < samples.size && samples[si].isBefore(first)) si++
        var score = 0.0
        var d = first
        val last = samples.last().let { if (it.isAfter(today)) today else it }
        val window = if (h.schedule.repeat == Repeat.PER_MONTH) 30 else 7
        while (!d.isAfter(last)) {
            val v: Double? = when {
                isPaused(h, d) -> null
                h.isQuit -> if (d in slipDays) 0.0 else 1.0
                entries[d]?.skipped == true -> null
                h.schedule.isPeriodic -> {
                    var count = 0
                    var avail = 0
                    for (k in 0 until window) {
                        val x = d.minusDays(k.toLong())
                        if (x.isBefore(first)) break
                        avail++
                        if (isComplete(h, entries[x])) count++
                    }
                    val quota = h.schedule.times * avail.toDouble() / window
                    if (d == today && count < quota) null else if (quota <= 0) null else min(1.0, count / quota)
                }
                !scheduledOn(h, d) -> null
                else -> {
                    val c = credit(h, entries[d])
                    if (d == today && c < 1.0) null else c
                }
            }
            if (v != null) score = score * DECAY + v * (1 - DECAY)
            while (si < samples.size && samples[si] == d) { out[si] = score; si++ }
            d = d.plusDays(1)
        }
        // samples after the last day keep the last score
        while (si < samples.size) { out[si] = score; si++ }
        return out.toList()
    }

    fun strength(h: Habit, entries: Map<LocalDate, Entry>, slipDays: Set<LocalDate>, today: LocalDate, zone: ZoneId): Double =
        strengthSeries(h, entries, slipDays, today, zone, listOf(today)).first()

    // ---------- rates ----------

    /** How often the goal was met between [from] and [to] (inclusive, never past today). */
    fun rate(
        h: Habit, entries: Map<LocalDate, Entry>, slipDays: Set<LocalDate>, from: LocalDate, to: LocalDate,
        today: LocalDate, weekStart: DayOfWeek, zone: ZoneId,
    ): Rate {
        val start = maxOf(from, firstDay(h, zone))
        val end = minOf(to, today)
        if (end.isBefore(start)) return Rate(0, 0)
        if (h.schedule.isPeriodic && !h.isQuit) {
            var done = 0
            var avail = 0
            var d = start
            while (!d.isAfter(end)) {
                if (!isPaused(h, d) && entries[d]?.skipped != true) {
                    avail++
                    if (isComplete(h, entries[d])) done++
                }
                d = d.plusDays(1)
            }
            val len = if (h.schedule.repeat == Repeat.PER_MONTH) 30.0 else 7.0
            val expected = max(1, (h.schedule.times * avail / len).roundToInt())
            return Rate(min(done, expected), expected)
        }
        var done = 0
        var total = 0
        var d = start
        while (!d.isAfter(end)) {
            when (dayState(h, d, entries, slipDays, today, zone)) {
                DayState.DONE -> if (h.isQuit || scheduledOn(h, d)) { done++; total++ }
                DayState.MISSED, DayState.PARTIAL -> total++
                else -> Unit
            }
            d = d.plusDays(1)
        }
        return Rate(done, total)
    }

    /** Total times done since the start (days with the goal reached). */
    fun totalDone(h: Habit, entries: Map<LocalDate, Entry>): Int = entries.count { (_, e) -> isComplete(h, e) && !(h.kind == HabitKind.AMOUNT && h.goal == Goal.AT_MOST && e.isEmpty) }

    /** Sum of an amount habit's values between two days. */
    fun total(entries: Map<LocalDate, Entry>, from: LocalDate, to: LocalDate): Double =
        entries.filterKeys { !it.isBefore(from) && !it.isAfter(to) }.values.sumOf { it.value }

    const val DAY_MS = 86_400_000L
}
