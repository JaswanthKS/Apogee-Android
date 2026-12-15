package app.apogeehabits.core

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Turns [AppData] into JSON and back. This one format is used for the file on the phone,
 * the Google Drive backup and "Export to file", so a backup always restores everything.
 * Unknown values fall back to safe defaults, so an older app can still read a newer backup.
 */
object Codec {
    const val FORMAT = "apogee-backup"
    const val VERSION = 1

    fun encode(d: AppData): String = Json.write(
        linkedMapOf(
            "format" to FORMAT,
            "version" to VERSION,
            "savedAt" to d.savedAt,
            "habits" to d.habits.map(::habitOut),
            "entries" to d.entries.filterValues { it.isNotEmpty() }.mapValues { (_, days) ->
                days.filterValues { !it.isEmpty }.entries.sortedBy { it.key }
                    .associate { (day, e) -> day.toString() to entryOut(e) }
            },
            "slips" to d.slips.map { linkedMapOf("id" to it.id, "habit" to it.habitId, "at" to it.at, "note" to it.note) },
            "tasks" to d.tasks.map(::taskOut),
            "categories" to d.categories.map { linkedMapOf("id" to it.id, "name" to it.name, "color" to it.color) },
        ),
    )

    /** Throws [Json.ParseException] or [IllegalArgumentException] if [text] isn't a backup from this app. */
    fun decode(text: String): AppData {
        val root = Json.obj(text)
        require(root.str("format") == FORMAT) { "This file isn't an Apogee backup" }
        val habits = root.maps("habits").mapNotNull { runCatching { habitIn(it) }.getOrNull() }
        val entries = root.map("entries").mapValues { (_, v) ->
            @Suppress("UNCHECKED_CAST")
            val days = v as? Map<String, Any?> ?: emptyMap()
            days.mapNotNull { (k, e) ->
                val day = runCatching { LocalDate.parse(k) }.getOrNull() ?: return@mapNotNull null
                @Suppress("UNCHECKED_CAST")
                val m = e as? Map<String, Any?> ?: return@mapNotNull null
                day to entryIn(m)
            }.toMap()
        }.filterValues { it.isNotEmpty() }
        return AppData(
            habits = habits,
            entries = entries,
            slips = root.maps("slips").map { Slip(it.str("id"), it.str("habit"), it.lng("at"), it.str("note")) },
            tasks = root.maps("tasks").mapNotNull { runCatching { taskIn(it) }.getOrNull() },
            categories = root.maps("categories").map { Category(it.str("id"), it.str("name"), it.lng("color", 0xFF607D8BL)) },
            savedAt = root.lng("savedAt"),
        )
    }

    /** Quick look at a backup without reading all of it: when it was saved and how many habits it holds. */
    fun peek(text: String): Pair<Long, Int>? = runCatching {
        val root = Json.obj(text)
        if (root.str("format") != FORMAT) null else root.lng("savedAt") to root.list("habits").size
    }.getOrNull()

    // ---------- habits ----------

    private fun habitOut(h: Habit): Map<String, Any?> = linkedMapOf(
        "id" to h.id, "name" to h.name, "description" to h.description, "icon" to h.icon, "color" to h.color,
        "kind" to h.kind.name, "goal" to h.goal.name, "target" to h.target, "unit" to h.unit, "step" to h.step,
        "repeat" to h.schedule.repeat.name, "days" to h.schedule.days.sorted().map { it.value },
        "times" to h.schedule.times, "every" to h.schedule.every,
        "timeOfDay" to h.timeOfDay.name, "category" to h.category,
        "reminders" to h.reminders, "remindOnlyIfOpen" to h.remindOnlyIfOpen, "stackAfter" to h.stackAfter,
        "health" to h.health.name,
        "checklist" to h.checklist.map { linkedMapOf("id" to it.id, "text" to it.text) },
        "quitSince" to h.quitSince, "costPerDay" to h.costPerDay, "unitsPerDay" to h.unitsPerDay, "reasons" to h.reasons,
        "startDate" to h.startDate.toString(),
        "pauses" to h.pauses.map { linkedMapOf("from" to it.from.toString(), "to" to it.to?.toString()) },
        "archived" to h.archived, "order" to h.order, "createdAt" to h.createdAt,
    )

    private fun habitIn(m: Map<String, Any?>): Habit {
        val days = m.list("days").mapNotNull { (it as? Number)?.toInt() }.filter { it in 1..7 }.map { DayOfWeek.of(it) }.toSet()
        return Habit(
            id = m.str("id").ifBlank { error("habit without id") },
            name = m.str("name"),
            description = m.str("description"),
            icon = m.str("icon", "check"),
            color = m.lng("color", 0xFF2E7D6BL),
            kind = enumOr(m.str("kind"), HabitKind.CHECK),
            goal = enumOr(m.str("goal"), Goal.AT_LEAST),
            target = m.dbl("target", 1.0),
            unit = m.str("unit"),
            step = m.dbl("step", 1.0).takeIf { it > 0 } ?: 1.0,
            schedule = Schedule(
                repeat = enumOr(m.str("repeat"), Repeat.DAILY),
                days = days.ifEmpty { Schedule.ALL_DAYS },
                times = m.int("times", 3).coerceIn(1, 31),
                every = m.int("every", 2).coerceIn(1, 365),
            ),
            timeOfDay = enumOr(m.str("timeOfDay"), TimeOfDay.ANYTIME),
            category = m.str("category"),
            reminders = m.list("reminders").mapNotNull { (it as? Number)?.toInt() }.filter { it in 0 until 24 * 60 }.distinct().sorted(),
            remindOnlyIfOpen = m.bool("remindOnlyIfOpen", true),
            stackAfter = m.str("stackAfter"),
            health = enumOr(m.str("health"), HealthSource.NONE),
            checklist = m.maps("checklist").map { ChecklistItem(it.str("id"), it.str("text")) },
            quitSince = m.lng("quitSince"),
            costPerDay = m.dbl("costPerDay"),
            unitsPerDay = m.dbl("unitsPerDay"),
            reasons = m.strings("reasons"),
            startDate = m.strOrNull("startDate")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now(),
            pauses = m.maps("pauses").mapNotNull { p ->
                val from = p.strOrNull("from")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
                Pause(from, p.strOrNull("to")?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
            },
            archived = m.bool("archived"),
            order = m.int("order"),
            createdAt = m.lng("createdAt"),
        )
    }

    // ---------- entries ----------

    private fun entryOut(e: Entry): Map<String, Any?> {
        val m = linkedMapOf<String, Any?>()
        if (e.value != 0.0) m["v"] = e.value
        if (e.skipped) m["s"] = true
        if (e.note.isNotBlank()) m["n"] = e.note
        if (e.checked.isNotEmpty()) m["c"] = e.checked.sorted()
        if (e.auto) m["a"] = true
        if (e.updatedAt != 0L) m["u"] = e.updatedAt
        return m
    }

    private fun entryIn(m: Map<String, Any?>) = Entry(
        value = m.dbl("v"), skipped = m.bool("s"), note = m.str("n"),
        checked = m.strings("c").toSet(), auto = m.bool("a"), updatedAt = m.lng("u"),
    )

    // ---------- tasks ----------

    private fun taskOut(t: Task): Map<String, Any?> = linkedMapOf(
        "id" to t.id, "title" to t.title, "notes" to t.notes, "due" to t.due?.toString(), "time" to t.time,
        "priority" to t.priority.name, "repeat" to t.repeat.name, "remind" to t.remind,
        "done" to t.done, "doneAt" to t.doneAt,
        "subtasks" to t.subtasks.map { linkedMapOf("id" to it.id, "text" to it.text, "done" to it.done) },
        "category" to t.category, "order" to t.order, "createdAt" to t.createdAt,
    )

    private fun taskIn(m: Map<String, Any?>) = Task(
        id = m.str("id").ifBlank { error("task without id") },
        title = m.str("title"),
        notes = m.str("notes"),
        due = m.strOrNull("due")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        time = (m["time"] as? Number)?.toInt()?.takeIf { it in 0 until 24 * 60 },
        priority = enumOr(m.str("priority"), Priority.NONE),
        repeat = enumOr(m.str("repeat"), TaskRepeat.NONE),
        remind = m.bool("remind"),
        done = m.bool("done"),
        doneAt = m.lng("doneAt"),
        subtasks = m.maps("subtasks").map { SubTask(it.str("id"), it.str("text"), it.bool("done")) },
        category = m.str("category"),
        order = m.int("order"),
        createdAt = m.lng("createdAt"),
    )

    private inline fun <reified E : Enum<E>> enumOr(name: String, def: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: def

    // ---------- CSV (for spreadsheets) ----------

    /** One row per logged day: date, habit, value, unit, status, note. */
    fun csv(d: AppData): String {
        val sb = StringBuilder("date,habit,value,unit,skipped,note\n")
        val names = d.habits.associate { it.id to it }
        d.entries.flatMap { (id, days) -> days.map { Triple(it.key, id, it.value) } }
            .sortedWith(compareBy({ it.first }, { names[it.second]?.order ?: 0 }))
            .forEach { (day, id, e) ->
                val h = names[id] ?: return@forEach
                sb.append(day).append(',').append(cell(h.name)).append(',')
                    .append(Format.number(e.value)).append(',').append(cell(h.unit)).append(',')
                    .append(if (e.skipped) "yes" else "").append(',').append(cell(e.note)).append('\n')
            }
        d.slips.sortedBy { it.at }.forEach { s ->
            val h = names[s.habitId] ?: return@forEach
            val day = java.time.Instant.ofEpochMilli(s.at).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            sb.append(day).append(',').append(cell(h.name)).append(",slip,,,").append(cell(s.note)).append('\n')
        }
        return sb.toString()
    }

    private fun cell(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
}
