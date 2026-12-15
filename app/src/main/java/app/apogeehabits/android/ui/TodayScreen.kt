package app.apogeehabits.android.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.apogeehabits.android.AppViewModel
import app.apogeehabits.android.Route
import app.apogeehabits.android.Tab
import app.apogeehabits.android.data.Auth
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.core.DayItem
import app.apogeehabits.core.Format
import app.apogeehabits.core.HabitMath
import app.apogeehabits.core.Priority
import app.apogeehabits.core.QuitMath
import app.apogeehabits.core.StreakUnit
import app.apogeehabits.core.Task
import app.apogeehabits.core.TaskMath
import app.apogeehabits.core.TimeOfDay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun TodayScreen(vm: AppViewModel, notify: Notify, editTask: (Task?) -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val account by Auth.account.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val today = rememberToday()
    val day = vm.day.let { if (it.isAfter(today)) today else it }
    val zone = vm.zone
    val ws = Prefs.weekStart
    val items = remember(data, day, today, ws) { HabitMath.dayItems(data, day, today, ws, zone) }
    val summary = remember(data, day, today, ws) { HabitMath.daySummary(data, day, today, ws, zone) }
    val streaks = remember(data, today, ws) {
        data.activeHabits.associate { it.id to HabitMath.streak(it, data.entriesOf(it.id), data.slips, today, ws, zone) }
    }
    val now = System.currentTimeMillis()
    val quitLines = remember(data, today) {
        data.activeHabits.filter { it.isQuit }.associate { h ->
            val q = QuitMath.stats(h, data.slips, now, zone)
            val days = (q.currentMs / HabitMath.DAY_MS).toInt()
            h.id to (StreakUnit.DAYS.of(days) + " clean" + if (h.costPerDay > 0) " · ${Format.money(q.moneySaved, Prefs.currency)} saved" else "")
        }
    }
    val tasks = remember(data, day, today) { TaskMath.forDay(data.tasks, day, today) }
    val doneTasks = remember(data, day) { TaskMath.doneOn(data.tasks, day, zone) }
    var editing by remember { mutableStateOf<Pair<String, LocalDate>?>(null) }
    var pickDay by remember { mutableStateOf(false) }
    val best = streaks.values.filter { it.unit == StreakUnit.DAYS }.maxOfOrNull { it.current } ?: 0

    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        day.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())),
                        fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PageTitle(if (day == today) greeting() else Format.date(day, today))
                }
                RoundIconButton(Icons24.CALENDAR, "Pick a day", { pickDay = true })
                Spacer(Modifier.width(8.dp))
                val a = account
                if (a != null) Box(Modifier.clip(CircleShape).clickable { vm.tab = Tab.SETTINGS }) { Avatar(a.photo, a.name.firstOrNull() ?: 'H', 44.dp) }
            }
        }
        item { WeekStrip(vm, day, today) }
        item {
            Spacer(Modifier.height(12.dp))
            DayHero(summary.done, summary.total, tasks.size, best, day == today)
            Spacer(Modifier.height(18.dp))
        }

        if (tasks.isNotEmpty() || doneTasks.isNotEmpty() || day == today) {
            item {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BlockTitle("Tasks", Modifier.weight(1f))
                    TextButton(onClick = { vm.tab = Tab.TASKS }) { Text(if (tasks.isEmpty()) "All tasks" else "${tasks.size} left · See all") }
                }
            }
            val shown = tasks.take(6) + doneTasks.take(3)
            if (shown.isEmpty()) item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cardColor()).clickable { editTask(null) }.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PathIcon(Icons24.PLUS, MaterialTheme.colorScheme.primary, 20.dp, 2.2f)
                    Spacer(Modifier.width(12.dp))
                    Text("Add a task for today", fontSize = 15.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            }
            else item {
                Segmented(shown.size) { i, shape ->
                    val t = shown[i]
                    TaskRow(t, today, shape, onToggle = {
                        if (t.done) vm.reopenTask(t.id) else {
                            vm.completeTask(t.id)
                            notify("Done: ${t.title}") { vm.reopenTask(t.id) }
                        }
                    }, onOpen = { editTask(t) })
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }

        if (data.activeHabits.isEmpty()) {
            item {
                EmptyState(Icons24.SPARK, "Start with one small habit", "Pick from ideas like drinking water, reading or a daily walk — or make your own.")
                Button(onClick = { vm.open(Route.Templates) }, Modifier.fillMaxWidth().height(52.dp)) { Text("Add your first habit") }
            }
        } else if (items.isEmpty()) {
            item { EmptyState(Icons24.SUN, "Nothing due ${if (day == today) "today" else "this day"}", "Habits on a schedule show up on their days.") }
        }

        val visible = if (Prefs.hideDone && day == today) items.filter { !it.done } else items
        TimeOfDay.values().forEach { t ->
            val group = visible.filter { it.habit.timeOfDay == t }
            if (group.isEmpty()) return@forEach
            item(key = "head-$t") {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    PathIcon(timeIcon(t), MaterialTheme.colorScheme.onSurfaceVariant, 18.dp, 2f)
                    Spacer(Modifier.width(8.dp))
                    Text(t.label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text("${group.count { it.done }}/${group.size}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item(key = "group-$t") {
                Column(Modifier.animateContentSize()) {
                    Segmented(group.size) { i, shape ->
                        val it = group[i]
                        HabitRow(
                            item = it, streak = streaks[it.habit.id], quitLine = quitLines[it.habit.id], shape = shape,
                            onLog = { logTap(vm, it, day, notify) },
                            onMinus = { vm.add(it.habit, day, -it.habit.step) },
                            onToggleStep = { s -> vm.toggleStep(it.habit, day, s) },
                            onOpen = { vm.open(Route.HabitPage(it.habit.id)) },
                            onLongPress = { editing = it.habit.id to day },
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
        if (Prefs.hideDone && day == today) {
            val hidden = items.count { it.done }
            if (hidden > 0) item {
                TextButton(onClick = { Prefs.setHideDone(context, false) }, Modifier.fillMaxWidth()) { Text("Show $hidden done") }
            }
        }
        item { BottomSpace() }
    }

    editing?.let { (id, d) -> DaySheet(vm, id, d) { editing = null } }
    if (pickDay) DateDialog(day, { vm.day = it; pickDay = false }, { pickDay = false }, max = today)
}

private fun logTap(vm: AppViewModel, item: DayItem, day: LocalDate, notify: Notify) {
    val h = item.habit
    if (h.isQuit) { vm.open(Route.HabitPage(h.id)); return }
    vm.tap(h, day)
    if (h.isAuto && item.entry?.auto == true) notify("Added by hand on top of Health Connect", null)
}

private fun greeting(): String {
    val h = LocalTime.now().hour
    return when {
        h < 5 -> "Tonight"
        h < 12 -> "Good morning"
        h < 17 -> "Good afternoon"
        else -> "Good evening"
    }
}

fun timeIcon(t: TimeOfDay): String = when (t) {
    TimeOfDay.MORNING -> Icons24.SUN
    TimeOfDay.AFTERNOON -> Icons24.SUNSET
    TimeOfDay.EVENING -> Icons24.MOON
    TimeOfDay.ANYTIME -> Icons24.CLOCK
}

/** The last seven days: tap one to see (and fill in) that day. A dot shows how the day went. */
@Composable
private fun WeekStrip(vm: AppViewModel, day: LocalDate, today: LocalDate) {
    val data by vm.data.collectAsStateWithLifecycle()
    val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val sums = remember(data, today) { days.associateWith { HabitMath.daySummary(data, it, today, Prefs.weekStart, vm.zone) } }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        days.forEach { d ->
            val sel = d == day
            val s = sums.getValue(d)
            val fill = if (sel) MaterialTheme.colorScheme.primary else Color.Transparent
            val ink = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(fill).clickable(role = Role.Tab) { vm.day = d }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(Format.dayNarrow(d.dayOfWeek), fontSize = 12.sp, color = if (sel) ink else MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Text("${d.dayOfMonth}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = ink)
                Spacer(Modifier.height(5.dp))
                ProgressRing(
                    s.fraction.toFloat(), if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                    (if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface).copy(alpha = 0.15f),
                    Modifier.size(14.dp), stroke = 3.dp,
                )
            }
        }
    }
}

@Composable
private fun DayHero(done: Int, total: Int, tasksLeft: Int, best: Int, isToday: Boolean) {
    HeroCard(padding = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val f = if (total == 0) 0f else done.toFloat() / total
            ProgressRing(f, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f), Modifier.size(84.dp), stroke = 9.dp) {
                Text("${(f * 100).toInt()}%", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, style = Tnum)
            }
            Spacer(Modifier.width(18.dp))
            Column {
                Text(
                    when {
                        total == 0 -> "Nothing to track yet"
                        done == total -> if (isToday) "All done for today" else "Every habit done"
                        else -> "$done of $total done"
                    },
                    fontSize = 21.sp, fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                val bits = buildList {
                    if (isToday && tasksLeft > 0) add("$tasksLeft ${if (tasksLeft == 1) "task" else "tasks"} left")
                    if (best >= 2) add("best streak going: $best days")
                    if (isEmpty() && total > done) add("A little at a time counts")
                }
                if (bits.isNotEmpty()) Text(bits.joinToString(" · ").replaceFirstChar { it.uppercase() }, fontSize = 14.sp, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
            }
        }
    }
}

/** A task with its round check, due time and priority. */
@Composable
fun TaskRow(t: Task, today: LocalDate, shape: androidx.compose.ui.graphics.Shape, onToggle: () -> Unit, onOpen: () -> Unit) {
    val tick = rememberTick()
    val minuteNow = LocalTime.now().let { it.hour * 60 + it.minute }
    val overdue = TaskMath.isOverdue(t, today, minuteNow)
    val pColor = priorityColor(t.priority)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(shape).background(cardColor()).clickable(onClick = onOpen).padding(start = 4.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Checkbox) { tick(); onToggle() }, contentAlignment = Alignment.Center) {
            val ring = if (t.priority != Priority.NONE) pColor else MaterialTheme.colorScheme.outline
            Box(
                Modifier.size(24.dp).clip(CircleShape).background(if (t.done) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .border(2.dp, if (t.done) MaterialTheme.colorScheme.primary else ring, CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (t.done) PathIcon(Icons24.CHECK, MaterialTheme.colorScheme.onPrimary, 14.dp, 3f) }
        }
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(
                t.title, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textDecoration = if (t.done) TextDecoration.LineThrough else null,
                color = if (t.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            val meta = buildList {
                val due = t.due
                if (due != null) add(if (due == today && t.time == null) "Today" else Format.date(due, today) + (t.time?.let { " · " + Prefs.time(it) } ?: ""))
                if (t.repeat != app.apogeehabits.core.TaskRepeat.NONE) add(t.repeat.label)
                if (t.subtasks.isNotEmpty()) add("${t.subtasks.count { it.done }}/${t.subtasks.size}")
                if (t.category.isNotBlank()) add(t.category)
            }
            if (meta.isNotEmpty()) Text(
                meta.joinToString(" · "), fontSize = 13.sp,
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (t.priority == Priority.HIGH && !t.done) Text(
            "High", Modifier.clip(RoundedCornerShape(10.dp)).background(pColor.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp),
            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = pColor,
        )
        if (t.remind && !t.done) PathIcon(Icons24.BELL, MaterialTheme.colorScheme.onSurfaceVariant, 16.dp, 2f)
    }
}

@Composable
fun priorityColor(p: Priority): Color = when (p) {
    Priority.HIGH -> MaterialTheme.colorScheme.error
    Priority.MEDIUM -> if (isDarkAppearance()) Color(0xFFF5B83D) else Color(0xFFB26A00)
    Priority.LOW -> if (isDarkAppearance()) Color(0xFF6BB0FF) else Color(0xFF1F6FD0)
    Priority.NONE -> MaterialTheme.colorScheme.outline
}
