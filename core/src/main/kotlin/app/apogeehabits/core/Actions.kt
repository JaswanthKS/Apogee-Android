package app.apogeehabits.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Every change the app can make, as pure functions: old data in, new data out.
 * The app and its widgets both go through these, so they behave the same.
 */
object Actions {
    private fun AppData.stamp(now: Long) = copy(savedAt = now)

    fun setEntry(d: AppData, habitId: String, day: LocalDate, now: Long, f: (Entry) -> Entry): AppData {
        val days = d.entriesOf(habitId).toMutableMap()
        val next = f(days[day] ?: Entry()).copy(updatedAt = now)
        if (next.isEmpty) days.remove(day) else days[day] = next
        val all = d.entries.toMutableMap()
        if (days.isEmpty()) all.remove(habitId) else all[habitId] = days
        return d.copy(entries = all).stamp(now)
    }

    /** Tap on a habit: done ↔ not done (checklists tick or untick every step). Amount habits add one step. */
    fun tap(d: AppData, h: Habit, day: LocalDate, now: Long): AppData = when (h.kind) {
        HabitKind.CHECK -> setEntry(d, h.id, day, now) { e -> e.copy(value = if (e.value >= 1.0) 0.0 else 1.0, skipped = false, auto = false) }
        HabitKind.CHECKLIST -> setEntry(d, h.id, day, now) { e ->
            if (h.checklist.isEmpty()) e.copy(value = if (e.value >= 1.0) 0.0 else 1.0, skipped = false)
            else {
                val all = h.checklist.all { it.id in e.checked }
                e.copy(checked = if (all) emptySet() else h.checklist.map { it.id }.toSet(), skipped = false)
            }
        }
        HabitKind.AMOUNT -> addAmount(d, h, day, h.step, now)
        HabitKind.QUIT -> d
    }

    fun addAmount(d: AppData, h: Habit, day: LocalDate, delta: Double, now: Long): AppData =
        if (h.isMeasured) d else setEntry(d, h.id, day, now) { e -> e.copy(value = (e.value + delta).coerceAtLeast(0.0), skipped = false, auto = false) }

    fun setAmount(d: AppData, h: Habit, day: LocalDate, value: Double, now: Long): AppData =
        setEntry(d, h.id, day, now) { e -> e.copy(value = value.coerceAtLeast(0.0), skipped = false, auto = false) }

    /** A value read from Health Connect. A bigger number the person typed in by hand is kept. */
    fun setFromHealth(d: AppData, h: Habit, day: LocalDate, value: Double, now: Long): AppData {
        val cur = d.entry(h.id, day)
        if (cur != null && !cur.auto && cur.value > value) return d
        if (cur != null && cur.auto && cur.value == value) return d
        if (cur == null && value <= 0.0) return d
        return setEntry(d, h.id, day, now) { e -> e.copy(value = value, auto = true) }
    }

    private val stepsInName = Regex("""(\d{1,3}(?:[,. ]\d{3})+|\d+(?:\.\d+)?)\s*(k)?\s*steps\b""", RegexOption.IGNORE_CASE)

    /** The daily step goal in a habit's name ("Walk 10,000 steps", "10k steps") when it isn't linked to Health Connect yet. */
    fun stepGoalInName(h: Habit): Double? {
        if (h.archived || h.isAuto || (h.kind != HabitKind.CHECK && h.kind != HabitKind.AMOUNT)) return null
        return stepsIn(h.name)
    }

    private fun stepsIn(name: String): Double? {
        val m = stepsInName.find(name) ?: return null
        val raw = m.groupValues[1]
        val k = m.groupValues[2].isNotEmpty()
        val n = (if (k) raw else raw.filter { it.isDigit() }).toDoubleOrNull() ?: return null
        return (if (k) n * 1000 else n).takeIf { it in 500.0..100_000.0 }
    }

    /**
     * The target to show when a habit starts following [source]: the steps in its name, else the number
     * the person typed ([typed]) if it makes sense for that kind of data, else the usual one.
     */
    fun targetFor(name: String, source: HealthSource, typed: Double?): Double {
        if (source == HealthSource.STEPS) stepsIn(name)?.let { return it }
        val usual = source.defaultTarget
        return typed?.takeIf { it > usual / 5 && it < usual * 5 } ?: usual
    }

    /**
     * Fills in the days before a measured habit was linked. The habit then starts on the first day that has data,
     * so its grid and streak begin with real history. Skipped days and bigger numbers typed by hand stay.
     */
    fun fillHistory(d: AppData, id: String, values: List<Pair<LocalDate, Double>>, now: Long): AppData {
        val h = d.habit(id)?.takeIf { it.isMeasured } ?: return d
        val days = values.filter { it.second > 0.0 && d.entry(id, it.first)?.skipped != true }.sortedBy { it.first }
        val first = days.firstOrNull()?.first ?: return d
        var start = h.startDate
        if (first.isBefore(start)) {
            val back = ChronoUnit.DAYS.between(first, start)
            // "Every N days" counts from the start, so move it by whole rounds to keep the same days due
            val every = if (h.schedule.repeat == Repeat.EVERY_N_DAYS) h.schedule.every.coerceAtLeast(1) else 1
            start = start.minusDays(back - back % every)
        }
        val moved = if (start == h.startDate) d else d.copy(habits = d.habits.map { if (it.id == id) it.copy(startDate = start) else it }).stamp(now)
        return days.filter { !it.first.isBefore(start) }.fold(moved) { acc, (day, v) -> setFromHealth(acc, h, day, v, now) }
    }

    /**
     * Turns a hand-ticked steps habit into one that Health Connect fills in.
     * Days already ticked become full days, so the history and the streak stay as they were.
     */
    fun followSteps(d: AppData, id: String, now: Long): AppData {
        val h = d.habit(id) ?: return d
        val goal = stepGoalInName(h) ?: return d
        val linked = h.copy(
            kind = HabitKind.AMOUNT, goal = Goal.AT_LEAST, target = goal, unit = HealthSource.STEPS.unit,
            step = HealthSource.STEPS.step, health = HealthSource.STEPS,
        )
        val days = d.entriesOf(id).mapValues { (_, e) ->
            if (HabitMath.isComplete(h, e) && e.value < goal) e.copy(value = goal, updatedAt = now) else e
        }
        return d.copy(
            habits = d.habits.map { if (it.id == id) linked else it },
            entries = if (days.isEmpty()) d.entries else d.entries + (id to days),
        ).stamp(now)
    }

    fun toggleStep(d: AppData, h: Habit, day: LocalDate, itemId: String, now: Long): AppData =
        setEntry(d, h.id, day, now) { e ->
            e.copy(checked = if (itemId in e.checked) e.checked - itemId else e.checked + itemId, skipped = false)
        }

    fun setSkipped(d: AppData, h: Habit, day: LocalDate, skipped: Boolean, now: Long): AppData =
        setEntry(d, h.id, day, now) { e -> e.copy(skipped = skipped) }

    fun setNote(d: AppData, h: Habit, day: LocalDate, note: String, now: Long): AppData =
        setEntry(d, h.id, day, now) { e -> e.copy(note = note.trim()) }

    /** Clears a day back to "nothing logged" (keeps the note). */
    fun clearDay(d: AppData, h: Habit, day: LocalDate, now: Long): AppData =
        setEntry(d, h.id, day, now) { e -> Entry(note = e.note) }

    // ---------- quit habits ----------

    fun addSlip(d: AppData, h: Habit, at: Long, note: String, now: Long): AppData =
        d.copy(slips = d.slips + Slip(newId(), h.id, at, note.trim())).stamp(now)

    fun removeSlip(d: AppData, slipId: String, now: Long): AppData =
        d.copy(slips = d.slips.filterNot { it.id == slipId }).stamp(now)

    // ---------- habits ----------

    fun upsertHabit(d: AppData, h: Habit, now: Long): AppData {
        val exists = d.habits.any { it.id == h.id }
        val list = if (exists) d.habits.map { if (it.id == h.id) h else it }
        else d.habits + h.copy(order = (d.habits.maxOfOrNull { it.order } ?: -1) + 1, createdAt = if (h.createdAt == 0L) now else h.createdAt)
        // checklist steps that were removed shouldn't stay ticked
        val ids = h.checklist.map { it.id }.toSet()
        val entries = if (h.kind == HabitKind.CHECKLIST && exists) d.entries.mapValues { (id, days) ->
            if (id != h.id) days else days.mapValues { (_, e) -> e.copy(checked = e.checked.intersect(ids)) }
        } else d.entries
        return d.copy(habits = list, entries = entries).stamp(now)
    }

    fun deleteHabit(d: AppData, id: String, now: Long): AppData = d.copy(
        habits = d.habits.filterNot { it.id == id }.map { if (it.stackAfter == id) it.copy(stackAfter = "") else it },
        entries = d.entries - id,
        slips = d.slips.filterNot { it.habitId == id },
    ).stamp(now)

    fun setArchived(d: AppData, id: String, archived: Boolean, now: Long): AppData =
        d.copy(habits = d.habits.map { if (it.id == id) it.copy(archived = archived) else it }).stamp(now)

    /** Puts habits in the order of [ids] (ids not listed keep their place after them). */
    fun reorder(d: AppData, ids: List<String>, now: Long): AppData {
        val pos = ids.withIndex().associate { it.value to it.index }
        val sorted = d.habits.sortedWith(compareBy({ pos[it.id] ?: (ids.size + it.order) }, { it.order }))
        return d.copy(habits = sorted.mapIndexed { i, h -> h.copy(order = i) }).stamp(now)
    }

    /** Puts one habit on hold from [from] (until [to], or until resumed). */
    fun pause(d: AppData, id: String, from: LocalDate, to: LocalDate?, now: Long): AppData =
        d.copy(habits = d.habits.map { if (it.id == id) it.copy(pauses = it.pauses + Pause(from, to)) else it }).stamp(now)

    /** Ends the pause that covers [today]: it now stops yesterday (or disappears if it began today). */
    fun resume(d: AppData, id: String, today: LocalDate, now: Long): AppData = d.copy(
        habits = d.habits.map { h ->
            if (h.id != id) h else h.copy(pauses = h.pauses.mapNotNull { p ->
                when {
                    !p.contains(today) -> p
                    !p.from.isBefore(today) -> null
                    else -> p.copy(to = today.minusDays(1))
                }
            })
        },
    ).stamp(now)

    /** Holiday mode: every active habit on hold for these days. */
    fun vacation(d: AppData, from: LocalDate, to: LocalDate, now: Long): AppData =
        d.copy(habits = d.habits.map { if (it.archived) it else it.copy(pauses = it.pauses + Pause(from, to)) }).stamp(now)

    // ---------- tasks ----------

    fun upsertTask(d: AppData, t: Task, now: Long): AppData {
        val exists = d.tasks.any { it.id == t.id }
        val list = if (exists) d.tasks.map { if (it.id == t.id) t else it }
        else d.tasks + t.copy(createdAt = if (t.createdAt == 0L) now else t.createdAt, order = (d.tasks.maxOfOrNull { it.order } ?: -1) + 1)
        return d.copy(tasks = list).stamp(now)
    }

    fun completeTask(d: AppData, id: String, today: LocalDate, now: Long): AppData {
        val t = d.tasks.firstOrNull { it.id == id } ?: return d
        if (t.done) return d
        val (done, next) = TaskMath.complete(t, now, today, newId())
        val list = d.tasks.map { if (it.id == id) done else it } + listOfNotNull(next)
        return d.copy(tasks = list).stamp(now)
    }

    /** Un-ticks a task (its repeat copy, if one was made and is still untouched, goes away again). */
    fun reopenTask(d: AppData, id: String, now: Long): AppData {
        val t = d.tasks.firstOrNull { it.id == id } ?: return d
        val copy = d.tasks.firstOrNull {
            it.id != id && !it.done && it.title == t.title && it.repeat == t.repeat && t.repeat != TaskRepeat.NONE && it.createdAt == t.doneAt
        }
        return d.copy(tasks = d.tasks.filterNot { it.id == copy?.id }.map { if (it.id == id) it.copy(done = false, doneAt = 0L) else it }).stamp(now)
    }

    fun toggleSubtask(d: AppData, taskId: String, subId: String, now: Long): AppData = d.copy(
        tasks = d.tasks.map { t ->
            if (t.id != taskId) t else t.copy(subtasks = t.subtasks.map { if (it.id == subId) it.copy(done = !it.done) else it })
        },
    ).stamp(now)

    fun deleteTask(d: AppData, id: String, now: Long): AppData = d.copy(tasks = d.tasks.filterNot { it.id == id }).stamp(now)

    fun clearDoneTasks(d: AppData, now: Long): AppData = d.copy(tasks = d.tasks.filterNot { it.done }).stamp(now)

    // ---------- categories ----------

    fun upsertCategory(d: AppData, c: Category, now: Long): AppData {
        val exists = d.categories.any { it.id == c.id }
        return d.copy(categories = if (exists) d.categories.map { if (it.id == c.id) c else it } else d.categories + c).stamp(now)
    }

    fun deleteCategory(d: AppData, id: String, now: Long): AppData {
        val name = d.categories.firstOrNull { it.id == id }?.name ?: return d
        return d.copy(
            categories = d.categories.filterNot { it.id == id },
            habits = d.habits.map { if (it.category == name) it.copy(category = "") else it },
            tasks = d.tasks.map { if (it.category == name) it.copy(category = "") else it },
        ).stamp(now)
    }
}
