package app.apogeehabits.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

private var failures = 0
private var passes = 0
private val problems = mutableListOf<String>()
private fun check(name: String, cond: Boolean, detail: () -> String = { "" }) {
    if (cond) passes++ else { failures++; problems += "$name ${detail()}" }
}

private val zone: ZoneId = ZoneId.of("America/New_York")
private val today: LocalDate = LocalDate.of(2026, 12, 15) // a Tuesday
private val now: Long = today.atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
private val ws = DayOfWeek.MONDAY

private fun habit(id: String, kind: HabitKind = HabitKind.CHECK, start: LocalDate = today.minusDays(30), schedule: Schedule = Schedule(), target: Double = 1.0, goal: Goal = Goal.AT_LEAST) =
    Habit(id = id, name = id, kind = kind, startDate = start, schedule = schedule, target = target, goal = goal)

class CoreTest {
@Test
fun everything() {
    // ---- JSON round trip ----
    val tricky = "Quote \" backslash \\ newline \n tab \t unicode é ✓ emoji 🎉"
    val js = Json.write(mapOf("a" to tricky, "b" to listOf(1, 2.5, true, null), "c" to mapOf("x" to -3)))
    val back = Json.obj(js)
    check("json string", back["a"] == tricky) { "${back["a"]}" }
    check("json list", back["b"] == listOf(1L, 2.5, true, null)) { "${back["b"]}" }
    check("json nested", (back["c"] as Map<*, *>)["x"] == -3L)
    check("json parse spaces", Json.parse(" { \"k\" : [ 1 , 2 ] } ") == mapOf("k" to listOf(1L, 2L)))
    check("json unicode escape", Json.parse("\"\\u00e9\"") == "é")

    // ---- Daily streak ----
    var d = AppData(habits = listOf(habit("read", start = today.minusDays(9))))
    val h = d.habits[0]
    // done last 5 days (Dec 10..14), missed Dec 9, done Dec 6..8, today not yet
    for (k in 1..5) d = Actions.tap(d, h, today.minusDays(k.toLong()), now)
    for (k in 7..9) d = Actions.tap(d, h, today.minusDays(k.toLong()), now)
    var s = HabitMath.streak(h, d.entriesOf("read"), d.slips, today, ws, zone, now)
    check("streak current 5 (today open)", s.current == 5) { "$s" }
    check("streak best 5", s.best == 5) { "$s" }
    d = Actions.tap(d, h, today, now)
    s = HabitMath.streak(h, d.entriesOf("read"), d.slips, today, ws, zone, now)
    check("streak current 6 after today", s.current == 6) { "$s" }
    // skip Dec 9 → streak joins: 3 + 6 = 9
    d = Actions.setSkipped(d, h, today.minusDays(6), true, now)
    s = HabitMath.streak(h, d.entriesOf("read"), d.slips, today, ws, zone, now)
    check("skip keeps streak", s.current == 9) { "$s" }
    // tap toggles off
    d = Actions.tap(d, h, today, now)
    check("tap toggles off", d.entry("read", today) == null) { "${d.entry("read", today)}" }

    // ---- Weekdays schedule: Mon/Wed/Fri ----
    val mwf = habit("gym", schedule = Schedule(Repeat.WEEKDAYS, setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)), start = LocalDate.of(2026, 11, 30))
    var g = AppData(habits = listOf(mwf))
    // Mon Nov 30, Wed Dec 2, Fri Dec 4, Mon Dec 7, Wed Dec 9, Fri Dec 11, Mon Dec 14 → all done
    listOf(30 to 11, 2 to 12, 4 to 12, 7 to 12, 9 to 12, 11 to 12, 14 to 12).forEach { (day, m) -> g = Actions.tap(g, mwf, LocalDate.of(2026, m, day), now) }
    s = HabitMath.streak(mwf, g.entriesOf("gym"), g.slips, today, ws, zone, now)
    check("weekday streak 7", s.current == 7) { "$s" }
    check("tuesday not scheduled", !HabitMath.scheduledOn(mwf, today))
    check("tuesday state not due", HabitMath.dayState(mwf, today, g.entriesOf("gym"), emptySet(), today, zone) == DayState.OPEN || HabitMath.dayState(mwf, today, g.entriesOf("gym"), emptySet(), today, zone) == DayState.NOT_DUE)
    check("gym not shown tuesday", !HabitMath.showsOn(mwf, today, zone))

    // ---- 3 times a week ----
    val tpw = habit("run", schedule = Schedule(Repeat.PER_WEEK, times = 3), start = LocalDate.of(2026, 11, 30))
    var r = AppData(habits = listOf(tpw))
    // week Nov 30: 3 times; week Dec 7: 3 times; week Dec 14: 1 so far (Mon)
    listOf(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3),
        LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 14)).forEach { r = Actions.tap(r, tpw, it, now) }
    s = HabitMath.streak(tpw, r.entriesOf("run"), r.slips, today, ws, zone, now)
    check("weekly streak 2 weeks (current week not over)", s.current == 2 && s.unit == StreakUnit.WEEKS) { "$s" }
    val item = HabitMath.dayItem(r, tpw, today, today, ws, zone)
    check("period done 1 of 3", item.periodDone == 1 && item.periodQuota == 3) { "$item" }
    check("period not done", !item.done)
    // a missed week breaks it
    val r2 = AppData(habits = listOf(tpw), entries = mapOf("run" to r.entriesOf("run").filterKeys { it.isAfter(LocalDate.of(2026, 12, 6)) }))
    s = HabitMath.streak(tpw, r2.entriesOf("run"), r2.slips, today, ws, zone, now)
    check("missed first week", s.current == 1 && s.best == 1) { "$s" }

    // ---- Amount: at least / at most ----
    val water = habit("water", HabitKind.AMOUNT, target = 8.0)
    var w = AppData(habits = listOf(water.copy(step = 1.0)))
    repeat(5) { w = Actions.tap(w, w.habits[0], today, now) }
    check("water 5", w.entry("water", today)?.value == 5.0)
    check("water open", HabitMath.dayState(water, today, w.entriesOf("water"), emptySet(), today, zone) == DayState.OPEN)
    w = Actions.addAmount(w, water, today, 3.0, now)
    check("water done", HabitMath.dayState(water, today, w.entriesOf("water"), emptySet(), today, zone) == DayState.DONE)
    w = Actions.addAmount(w, water, today, -20.0, now)
    check("water not negative", w.entry("water", today) == null)
    val coffee = habit("coffee", HabitKind.AMOUNT, target = 2.0, goal = Goal.AT_MOST)
    var c = AppData(habits = listOf(coffee))
    check("at most empty past day is done", HabitMath.dayState(coffee, today.minusDays(1), c.entriesOf("coffee"), emptySet(), today, zone) == DayState.DONE)
    c = Actions.setAmount(c, coffee, today.minusDays(1), 3.0, now)
    check("at most over = missed", HabitMath.dayState(coffee, today.minusDays(1), c.entriesOf("coffee"), emptySet(), today, zone) == DayState.MISSED)

    // ---- Checklist ----
    val items = listOf(ChecklistItem("a", "A"), ChecklistItem("b", "B"))
    val st = habit("stretch", HabitKind.CHECKLIST).copy(checklist = items)
    var sd = AppData(habits = listOf(st))
    sd = Actions.toggleStep(sd, st, today, "a", now)
    check("checklist partial", HabitMath.progress(st, sd.entry("stretch", today)) == 0.5)
    sd = Actions.toggleStep(sd, st, today, "b", now)
    check("checklist done", HabitMath.isComplete(st, sd.entry("stretch", today)))
    sd = Actions.tap(sd, st, today, now)
    check("checklist tap clears", sd.entry("stretch", today) == null)
    // removing a step drops its tick
    sd = Actions.toggleStep(sd, st, today, "b", now)
    sd = Actions.upsertHabit(sd, st.copy(checklist = listOf(items[0])), now)
    check("removed step unticked", sd.entry("stretch", today)?.checked?.isEmpty() != false)

    // ---- Quit ----
    val quitStart = today.minusDays(20).atTime(21, 0).atZone(zone).toInstant().toEpochMilli()
    val soda = habit("soda", HabitKind.QUIT).copy(quitSince = quitStart, costPerDay = 3.0, unitsPerDay = 1.0)
    var q = AppData(habits = listOf(soda))
    val slipAt = today.minusDays(5).atTime(13, 0).atZone(zone).toInstant().toEpochMilli()
    q = Actions.addSlip(q, soda, slipAt, "party", now)
    val qs = QuitMath.stats(soda, q.slips, now, zone)
    check("quit current ~5 days", qs.currentMs / HabitMath.DAY_MS == 5L) { "${qs.currentMs / 3600000.0} h" }
    check("quit best ~14.7 days", qs.bestMs / HabitMath.DAY_MS == 14L) { "${qs.bestMs / 86400000.0}" }
    check("quit money", qs.moneySaved > 55 && qs.moneySaved < 58) { "${qs.moneySaved}" }
    check("quit slip day missed", HabitMath.dayState(soda, today.minusDays(5), emptyMap(), HabitMath.slipDays(q.slips, "soda", zone), today, zone) == DayState.MISSED)
    check("quit next milestone 1 week", QuitMath.next(qs.currentMs)?.days == 7)
    val qStreak = HabitMath.streak(soda, emptyMap(), q.slips, today, ws, zone, now)
    check("quit streak days", qStreak.current == 5 && qStreak.best == 14) { "$qStreak" }

    // ---- Strength ----
    val perfect = habit("perfect", start = today.minusDays(60))
    var p = AppData(habits = listOf(perfect))
    for (k in 0..60) p = Actions.tap(p, perfect, today.minusDays(k.toLong()), now)
    val strong = HabitMath.strength(perfect, p.entriesOf("perfect"), emptySet(), today, zone)
    check("strength high after 60 perfect days", strong > 0.9) { "$strong" }
    val none = HabitMath.strength(perfect, emptyMap(), emptySet(), today, zone)
    check("strength zero if never done", none == 0.0) { "$none" }
    val series = HabitMath.strengthSeries(perfect, p.entriesOf("perfect"), emptySet(), today, zone, (0..8).map { today.minusWeeks((8 - it).toLong()) })
    check("strength series rising", series.zipWithNext().all { (a, b) -> b >= a }) { "$series" }

    // ---- Pauses ----
    var pa = AppData(habits = listOf(habit("pz", start = today.minusDays(10))))
    for (k in 1..10) if (k !in 3..5) pa = Actions.tap(pa, pa.habits[0], today.minusDays(k.toLong()), now)
    pa = Actions.pause(pa, "pz", today.minusDays(5), today.minusDays(3), now)
    s = HabitMath.streak(pa.habits[0], pa.entriesOf("pz"), pa.slips, today, ws, zone, now)
    check("pause keeps streak", s.current == 7) { "$s" }
    pa = Actions.pause(pa, "pz", today, null, now)
    check("paused not shown", !HabitMath.showsOn(pa.habits[0], today, zone))
    pa = Actions.resume(pa, "pz", today, now)
    check("resumed shown", HabitMath.showsOn(pa.habits[0], today, zone)) { "${pa.habits[0].pauses}" }

    // ---- Every N days ----
    val e3 = habit("plants", schedule = Schedule(Repeat.EVERY_N_DAYS, every = 3), start = today.minusDays(9))
    check("every 3 due on start+9", HabitMath.scheduledOn(e3, today))
    check("every 3 not due on start+8", !HabitMath.scheduledOn(e3, today.minusDays(1)))

    // ---- Day summary ----
    val all = AppData(habits = listOf(water, coffee, mwf, soda), entries = w.entries, slips = q.slips)
    val sum = HabitMath.daySummary(all, today, today, ws, zone)
    check("summary counts water+coffee+soda (gym not tuesday)", sum.total == 3) { "$sum" }
    check("summary done coffee+soda+water", sum.done == 2 || sum.done == 3) { "$sum" }

    // ---- Tasks ----
    var t = AppData(tasks = listOf(Task("t1", "Dentist", due = today.minusDays(2), repeat = TaskRepeat.WEEKLY), Task("t2", "Car", due = today.plusDays(4))))
    check("overdue shows today", TaskMath.forDay(t.tasks, today, today).map { it.id } == listOf("t1"))
    t = Actions.completeTask(t, "t1", today, now)
    check("repeat makes next", t.tasks.size == 3 && t.tasks.any { !it.done && it.title == "Dentist" && it.due == today.minusDays(2).plusWeeks(1) }) { "${t.tasks}" }
    t = Actions.reopenTask(t, "t1", now)
    check("reopen removes copy", t.tasks.size == 2 && t.tasks.first { it.id == "t1" }.let { !it.done }) { "${t.tasks}" }
    val daily = Task("t3", "Old daily", due = today.minusDays(10), repeat = TaskRepeat.DAILY)
    val (_, next) = TaskMath.complete(daily, now, today, "n")
    check("old daily jumps to today+", next?.due == today) { "${next?.due}" }
    check("weekdays skip weekend", TaskMath.nextDue(Task("w", "x", repeat = TaskRepeat.WEEKDAYS), LocalDate.of(2026, 12, 18)) == LocalDate.of(2026, 12, 21))

    // ---- Codec round trip ----
    val full = AppData(
        habits = listOf(water, coffee, mwf.copy(reminders = listOf(420, 1260), category = "Fitness"), soda.copy(reasons = listOf("Sleep", "Money")), st, tpw, pa.habits[0]),
        entries = w.entries + c.entries + g.entries + sd.entries + r.entries + pa.entries + mapOf("stretch" to mapOf(today to Entry(note = "felt \"good\"\nyes", checked = setOf("a")))),
        slips = q.slips, tasks = t.tasks + Task("t9", "With subs", subtasks = listOf(SubTask("s1", "one", true)), time = 615, priority = Priority.HIGH),
        categories = listOf(Category("c1", "Fitness", 0xFF00AA00)), savedAt = now,
    )
    val text = Codec.encode(full)
    val decoded = Codec.decode(text)
    check("codec habits", decoded.habits == full.habits) { "\n${decoded.habits}\n${full.habits}" }
    check("codec entries", decoded.entries == full.entries.mapValues { it.value.filterValues { e -> !e.isEmpty } }.filterValues { it.isNotEmpty() }) { "\n${decoded.entries}\n${full.entries}" }
    check("codec slips", decoded.slips == full.slips)
    check("codec tasks", decoded.tasks == full.tasks) { "\n${decoded.tasks}\n${full.tasks}" }
    check("codec categories", decoded.categories == full.categories)
    check("codec savedAt", decoded.savedAt == now)
    check("codec peek", Codec.peek(text) == (now to 7))
    check("codec rejects other json", runCatching { Codec.decode("{\"x\":1}") }.isFailure)
    check("csv has header", Codec.csv(full).startsWith("date,habit"))

    // ---- Wear snapshot ----
    val snap = WearSnapshot.build(full, today, ws, zone, now)
    val snapBack = WearCodec.decode(WearCodec.encode(snap))
    check("wear roundtrip", snapBack == snap) { "\n$snapBack\n$snap" }
    check("wear has items", snap.items.isNotEmpty())

    // ---- Insights don't crash, report works ----
    val cards = Insights.cards(full, today, ws, zone, now)
    check("insights produced", cards.isNotEmpty()) { "$cards" }
    val rep = Insights.report(full, today.minusDays(6), today, today, ws, zone, now)
    check("report days", rep.days.size == 7)

    // ---- Templates ----
    val th = Templates.all.map { it.toHabit(today, now, 0) }
    check("templates unique ids", th.map { it.id }.toSet().size == th.size)
    check("quit template has start", th.filter { it.isQuit }.all { it.quitSince == now })

    // ---- Format ----
    check("format 8000", Format.number(8000.0) == "8,000") { Format.number(8000.0) }
    check("format 7.5", Format.number(7.5) == "7.5") { Format.number(7.5) }
    check("format 2.25", Format.number(2.25) == "2.25")
    check("format time", Format.time(7 * 60 + 5) == "7:05 AM" && Format.time(0) == "12:00 AM" && Format.time(13 * 60) == "1:00 PM")
    check("format schedule", Format.schedule(mwf.schedule) == "Mon, Wed, Fri") { Format.schedule(mwf.schedule) }
    check("money", Format.money(54.4) == "$54.40")

    // ---- Delete cleans references ----
    var del = AppData(habits = listOf(water, coffee.copy(stackAfter = "water")), entries = w.entries)
    del = Actions.deleteHabit(del, "water", now)
    check("delete clears stack", del.habits.single().stackAfter == "" && del.entries.isEmpty())

    // ---- Health ----
    val steps = habit("steps", HabitKind.AMOUNT, target = 8000.0).copy(health = HealthSource.STEPS)
    var hs = AppData(habits = listOf(steps))
    hs = Actions.setFromHealth(hs, steps, today, 6240.0, now)
    check("health sets value", hs.entry("steps", today)?.let { it.value == 6240.0 && it.auto } == true)
    hs = Actions.setAmount(hs, steps, today, 9000.0, now)
    hs = Actions.setFromHealth(hs, steps, today, 7000.0, now)
    check("manual bigger kept", hs.entry("steps", today)?.value == 9000.0)

    fun named(n: String) = habit("walk").copy(name = n)
    check("step goal comma", Actions.stepGoalInName(named("Walk 10,000 steps")) == 10000.0)
    check("step goal plain", Actions.stepGoalInName(named("8000 Steps a day")) == 8000.0)
    check("step goal k", Actions.stepGoalInName(named("7.5k steps")) == 7500.0)
    check("step goal none", listOf("Take vitamins", "12 steps program", "Walk").all { Actions.stepGoalInName(named(it)) == null })
    check("step goal already linked", Actions.stepGoalInName(steps.copy(name = "Walk 8,000 steps")) == null)
    val walk = named("Walk 10,000 steps")
    var fs = AppData(habits = listOf(walk))
    fs = Actions.tap(fs, walk, today.minusDays(1), now)
    fs = Actions.setSkipped(fs, walk, today.minusDays(2), true, now)
    fs = Actions.followSteps(fs, "walk", now)
    val linked = fs.habit("walk")!!
    check("follow steps links", linked.isAuto && linked.health == HealthSource.STEPS && linked.target == 10000.0)
    check("follow steps keeps done day", HabitMath.isComplete(linked, fs.entry("walk", today.minusDays(1))))
    check("follow steps keeps skip", fs.entry("walk", today.minusDays(2))?.skipped == true)
    fs = Actions.setFromHealth(fs, linked, today, 4321.0, now)
    check("follow steps fills today", fs.entry("walk", today)?.value == 4321.0)

    check("measured ignores plus", Actions.tap(fs, linked, today, now) === fs && Actions.addAmount(fs, linked, today, 500.0, now) === fs)
    val drink = habit("drink", HabitKind.AMOUNT, target = 2000.0).copy(health = HealthSource.WATER, step = 250.0)
    check("water keeps plus", Actions.tap(AppData(habits = listOf(drink)), drink, today, now).entry("drink", today)?.value == 250.0)
    check("target from name", Actions.targetFor("Walk 10,000 steps", HealthSource.STEPS, null) == 10000.0)
    check("target typed", Actions.targetFor("Walk", HealthSource.STEPS, 6000.0) == 6000.0 && Actions.targetFor("Rest", HealthSource.SLEEP, 8.0) == 8.0)
    check("target usual", Actions.targetFor("Drink", HealthSource.WATER, 8.0) == 2000.0 && Actions.targetFor("Walk", HealthSource.STEPS, null) == 8000.0)

    val recent = linked.copy(startDate = today.minusDays(1))
    var hist = AppData(habits = listOf(recent))
    hist = Actions.setSkipped(hist, recent, today.minusDays(4), true, now)
    hist = Actions.setAmount(hist, recent, today.minusDays(1), 12000.0, now)
    hist = Actions.fillHistory(hist, "walk", listOf(today.minusDays(29) to 0.0, today.minusDays(6) to 9000.0, today.minusDays(4) to 7000.0, today.minusDays(1) to 11000.0), now)
    check("history start", hist.habit("walk")?.startDate == today.minusDays(6))
    check("history value", hist.entry("walk", today.minusDays(6))?.let { it.value == 9000.0 && it.auto } == true)
    check("history keeps skip", hist.entry("walk", today.minusDays(4))?.let { it.skipped && it.value == 0.0 } == true)
    check("history keeps bigger", hist.entry("walk", today.minusDays(1))?.value == 12000.0)
    check("history empty", Actions.fillHistory(hist, "walk", emptyList(), now) === hist)
    val third = recent.copy(schedule = Schedule(Repeat.EVERY_N_DAYS, every = 3))
    val h3 = Actions.fillHistory(AppData(habits = listOf(third)), "walk", listOf(today.minusDays(6) to 9000.0), now).habit("walk")!!
    check("history keeps rhythm", h3.startDate == today.minusDays(4) && HabitMath.scheduledOn(h3, today.minusDays(1)))

    assertEquals(problems.joinToString("\n"), 0L, failures.toLong())
}
}
