package app.apogeehabits.android.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.apogeehabits.android.AppViewModel
import app.apogeehabits.android.Route
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.android.widget.Widgets
import app.apogeehabits.core.Format
import app.apogeehabits.core.Goal
import app.apogeehabits.core.Habit
import app.apogeehabits.core.HabitKind
import app.apogeehabits.core.HabitMath
import app.apogeehabits.core.QuitMath
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.YearMonth

/** A habit's own page: a quit habit gets the clean-time page, everything else the stats page. */
@Composable
fun HabitPage(vm: AppViewModel, id: String, notify: Notify) {
    val data by vm.data.collectAsStateWithLifecycle()
    val h = data.habit(id)
    if (h == null) {
        LaunchedEffect(id) { vm.back() }
        return
    }
    if (h.isQuit) QuitDetail(vm, h, notify) else HabitDetail(vm, h, notify)
}

/** Back, title, edit and the ⋮ menu (pause, pin to widget, share, archive, delete). */
@Composable
private fun DetailHeader(vm: AppViewModel, h: Habit, notify: Notify, onShare: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pause by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val paused = HabitMath.isPaused(h, today)
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(Icons24.BACK, "Back", { vm.back() })
        Spacer(Modifier.weight(1f))
        RoundIconButton(Icons24.EDIT, "Edit habit", { vm.open(Route.Edit(h.id)) })
        Spacer(Modifier.width(8.dp))
        Box {
            RoundIconButton("M12 5.5h.01 M12 12h.01 M12 18.5h.01", "More", { menu = true })
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text(if (paused) "Resume" else "Pause…") }, leadingIcon = { PathIcon(if (paused) Icons24.PLAY else Icons24.PAUSE, MaterialTheme.colorScheme.onSurface, 20.dp) }, onClick = {
                    menu = false
                    if (paused) { vm.resume(h.id); notify("${h.name} is back on", null) } else pause = true
                })
                DropdownMenuItem(text = { Text("Show on the habit widget") }, leadingIcon = { PathIcon(Icons24.WIDGET, MaterialTheme.colorScheme.onSurface, 20.dp) }, onClick = {
                    menu = false
                    Prefs.setWidgetHabit(context, h.id)
                    Widgets.refreshSoon(context)
                    notify("The “One habit” widget now shows ${h.name}", null)
                })
                DropdownMenuItem(text = { Text("Share streak card") }, leadingIcon = { PathIcon(Icons24.SHARE, MaterialTheme.colorScheme.onSurface, 20.dp) }, onClick = { menu = false; onShare() })
                DropdownMenuItem(text = { Text("Archive") }, leadingIcon = { PathIcon(Icons24.ARCHIVE, MaterialTheme.colorScheme.onSurface, 20.dp) }, onClick = {
                    menu = false
                    vm.archive(h.id, true)
                    vm.back()
                    notify("${h.name} archived") { vm.archive(h.id, false) }
                })
                DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) }, leadingIcon = { PathIcon(Icons24.TRASH, MaterialTheme.colorScheme.error, 20.dp) }, onClick = {
                    menu = false; confirmDelete = true
                })
            }
        }
    }
    if (confirmDelete) ConfirmDialog(
        "Delete ${h.name}?", "Its whole history goes too. To keep the history, archive it instead.", "Delete",
        onConfirm = {
            confirmDelete = false
            val before = vm.snapshot()
            vm.delete(h.id)
            vm.back()
            notify("${h.name} deleted") { vm.undo(before) }
        },
        onDismiss = { confirmDelete = false },
    )
    if (pause) PauseDialog(h.name, { from, to -> vm.pause(h.id, from, to); pause = false; notify("${h.name} paused. Streaks are safe.", null) }, { pause = false })
}

@Composable
fun PauseDialog(name: String, onPause: (LocalDate, LocalDate?) -> Unit, onDismiss: () -> Unit) {
    val today = LocalDate.now()
    var pickEnd by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pause $name") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Paused days don't count and never break a streak — for holidays, illness or a busy stretch.", fontSize = 14.sp)
                listOf("For 3 days" to 3L, "For a week" to 7L, "For 2 weeks" to 14L).forEach { (label, n) ->
                    OutlinedButton(onClick = { onPause(today, today.plusDays(n - 1)) }, Modifier.fillMaxWidth()) { Text(label) }
                }
                OutlinedButton(onClick = { pickEnd = true }, Modifier.fillMaxWidth()) { Text("Until a date…") }
                OutlinedButton(onClick = { onPause(today, null) }, Modifier.fillMaxWidth()) { Text("Until I resume it") }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (pickEnd) DateDialog(today.plusDays(7), { onPause(today, it); pickEnd = false }, { pickEnd = false }, min = today)
}

@Composable
private fun StatTile(label: String, value: String, sub: String, modifier: Modifier, highlight: Boolean = false) {
    val bg = if (highlight) MaterialTheme.colorScheme.primaryContainer else cardColor()
    val fg = if (highlight) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(bg).padding(14.dp)) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = fg.copy(alpha = 0.75f))
        Text(value, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = fg, style = Tnum, maxLines = 1)
        Text(sub, fontSize = 12.sp, color = fg.copy(alpha = 0.75f), maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitDetail(vm: AppViewModel, h: Habit, notify: Notify) {
    val data by vm.data.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val today = rememberToday()
    val zone = vm.zone
    val ws = Prefs.weekStart
    val entries = data.entriesOf(h.id)
    val slips = remember(data) { HabitMath.slipDays(data.slips, h.id, zone) }
    val streak = remember(data, today) { HabitMath.streak(h, entries, data.slips, today, ws, zone) }
    val strength = remember(data, today) { HabitMath.strength(h, entries, slips, today, zone) }
    val weeks = 20
    val dates = remember(today, ws) { gridDates(today, weeks, ws) }
    val cells = remember(data, today, ws) {
        dates.map { d -> Cell(d, HabitMath.progress(h, entries[d]).toFloat(), HabitMath.dayState(h, d, entries, slips, today, zone)) }
    }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    val monthCells = remember(data, month, today) {
        (1..month.lengthOfMonth()).associate { n ->
            val d = month.atDay(n)
            d to Cell(d, HabitMath.progress(h, entries[d]).toFloat(), HabitMath.dayState(h, d, entries, slips, today, zone))
        }
    }
    val samples = remember(today) { (0..12).map { today.minusWeeks((12 - it).toLong()) } }
    val series = remember(data, today) { HabitMath.strengthSeries(h, entries, slips, today, zone, samples) }
    val week = remember(data, today) { HabitMath.rate(h, entries, slips, HabitMath.weekStart(today, ws), today, today, ws, zone) }
    val month30 = remember(data, today) { HabitMath.rate(h, entries, slips, today.minusDays(29), today, today, ws, zone) }
    val all = remember(data, today) { HabitMath.rate(h, entries, slips, h.startDate, today, today, ws, zone) }
    val item = remember(data, today) { HabitMath.dayItem(data, h, today, today, ws, zone) }
    var editing by remember { mutableStateOf<LocalDate?>(null) }
    val color = habitColor(h)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        DetailHeader(vm, h, notify) { ShareCard.share(context, h, data, today) }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HabitBadge(h, 64.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(h.name, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 32.sp)
                    Text(
                        Format.schedule(h.schedule, ws) + " · " + Format.goal(h) + if (h.category.isNotBlank()) " · ${h.category}" else "",
                        fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (HabitMath.isPaused(h, today)) Text("Paused", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.tertiary)
                }
            }
            if (h.description.isNotBlank()) Text(h.description, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (HabitMath.showsOn(h, today, zone)) HabitRow(
                item = item, streak = streak, quitLine = null, shape = RoundedCornerShape(24.dp),
                onLog = { vm.tap(h, today) }, onMinus = { vm.add(h, today, -h.step) },
                onToggleStep = { vm.toggleStep(h, today, it) }, onOpen = { editing = today }, onLongPress = { editing = today },
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("Streak", "${streak.current}", streak.unit.many, Modifier.weight(1f))
                StatTile("Best", "${streak.best}", streak.unit.many, Modifier.weight(1f))
                StatTile("Strength", "${(strength * 100).toInt()}%", strengthWord(strength), Modifier.weight(1f), highlight = true)
            }

            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BlockTitle("Last $weeks weeks", Modifier.weight(1f))
                    Text("${HabitMath.totalDone(h, entries)} times in all", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(12.dp))
                DayGrid(cells, weeks, color, today, onTap = { editing = it })
                Spacer(Modifier.height(8.dp))
                Text("Tap a square to fill in, skip or add a note to that day.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundIconButton("M15 6l-6 6 6 6", "Previous month", { month = month.minusMonths(1) })
                    Text(monthName(month), Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    RoundIconButton(Icons24.CHEVRON, "Next month", { if (month < YearMonth.from(today)) month = month.plusMonths(1) })
                }
                Spacer(Modifier.height(12.dp))
                MonthCalendar(month, monthCells, color, today, ws, onTap = { editing = it })
                if (h.kind == HabitKind.AMOUNT) {
                    val total = HabitMath.total(entries, month.atDay(1), month.atEndOfMonth())
                    val logged = entries.filterKeys { YearMonth.from(it) == month }.count { it.value.value > 0 }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Total ${Format.withUnit(total, h.unit)}" + if (logged > 0) " · average ${Format.withUnit(total / logged, h.unit)} a day logged" else "",
                        fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            AppCard {
                BlockTitle("Habit strength")
                Text(
                    "Recent days count more than old ones. A missed day dents it a little; a skipped day doesn't count against you.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                )
                LineChart(series, color, labels = listOf("12 weeks ago", "Today"))
            }

            AppCard {
                BlockTitle("How often")
                Spacer(Modifier.height(10.dp))
                listOf("This week" to week, "Last 30 days" to month30, "Since ${Format.date(h.startDate, today)}" to all).forEach { (label, r) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f), fontSize = 15.sp)
                        Text("${r.done}/${r.total}", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, style = Tnum)
                        Spacer(Modifier.width(12.dp))
                        Text("${r.percent}%", Modifier.width(48.dp), textAlign = TextAlign.End, fontSize = 15.sp, fontWeight = FontWeight.Bold, style = Tnum)
                    }
                    WavyProgress(r.fraction.toFloat(), color, color.copy(alpha = 0.15f), height = 12.dp, stroke = 4.dp, amplitude = 2.dp)
                }
            }

            val notes = remember(data) { entries.filter { it.value.note.isNotBlank() || it.value.skipped }.toSortedMap(compareByDescending { it }).entries.take(12) }
            if (notes.isNotEmpty()) AppCard {
                BlockTitle("Notes & skips")
                Spacer(Modifier.height(6.dp))
                notes.forEach { (d, e) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { editing = d }.padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                        SettingIcon(if (e.skipped) Icons24.SKIP else Icons24.NOTE, if (e.skipped) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary, size = 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(Format.date(d, today) + if (e.skipped) " · Skipped" else "", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            if (e.note.isNotBlank()) Text(e.note, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            AppCard {
                BlockTitle("Settings")
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoChip(Icons24.CALENDAR, "Started ${Format.date(h.startDate, today)}")
                    InfoChip(timeIcon(h.timeOfDay), h.timeOfDay.label)
                    if (h.reminders.isNotEmpty()) InfoChip(Icons24.BELL, h.reminders.joinToString(", ") { Prefs.time(it) })
                    if (h.stackAfter.isNotBlank()) data.habit(h.stackAfter)?.let { InfoChip(Icons24.LINK, "After ${it.name}") }
                    if (h.isAuto) InfoChip(Icons24.HEALTH, "${h.health.label} from Health Connect")
                    if (h.kind == HabitKind.AMOUNT) InfoChip(Icons24.PLUS, "+${Format.withUnit(h.step, h.unit)} per tap")
                    if (h.goal == Goal.AT_MOST && h.kind == HabitKind.AMOUNT) InfoChip(Icons24.SHIELD, "Stay under the limit")
                }
            }
            BottomSpace()
        }
    }
    editing?.let { d -> DaySheet(vm, h.id, d) { editing = null } }
}

fun strengthWord(s: Double): String = when {
    s >= 0.85 -> "rock solid"
    s >= 0.65 -> "strong"
    s >= 0.4 -> "building"
    s > 0.0 -> "just started"
    else -> "not yet"
}

@Composable
fun InfoChip(icon: String, text: String) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PathIcon(icon, MaterialTheme.colorScheme.onSurfaceVariant, 16.dp, 2f)
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------- quit habits ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuitDetail(vm: AppViewModel, h: Habit, notify: Notify) {
    val data by vm.data.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val zone = vm.zone
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val q = QuitMath.stats(h, data.slips, now, zone)
    val slips = remember(data) { data.slipsOf(h.id).sortedByDescending { it.at } }
    var slip by remember { mutableStateOf(false) }
    var breathe by remember { mutableStateOf(false) }
    var addReason by remember { mutableStateOf(false) }
    val today = rememberToday()
    val color = habitColor(h)
    val days = q.currentMs / HabitMath.DAY_MS
    val hours = (q.currentMs / 3_600_000) % 24
    val minutes = (q.currentMs / 60_000) % 60
    val seconds = (q.currentMs / 1000) % 60
    val next = QuitMath.next(q.currentMs)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        DetailHeader(vm, h, notify) { ShareCard.share(context, h, data, today) }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HabitBadge(h, 56.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(h.name, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        if (q.slips == 0) "Since ${backupDate(q.start)}" else "Clean since ${backupDate(q.runStart)}",
                        fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HeroCard {
                Text("Clean for", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$days", fontSize = 76.sp, lineHeight = 78.sp, fontWeight = FontWeight.Black, style = Tnum)
                    Text(if (days == 1L) " day" else " days", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 12.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(hours to "hours", minutes to "minutes", seconds to "seconds").forEach { (v, l) ->
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.08f)).padding(12.dp),
                        ) {
                            Text(String.format("%02d", v), fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, style = Tnum)
                            Text(l, fontSize = 12.sp)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (h.costPerDay > 0) StatTile("Saved", Format.money(q.moneySaved, Prefs.currency), "at ${Format.money(h.costPerDay, Prefs.currency)}/day", Modifier.weight(1f), highlight = true)
                if (h.unitsPerDay > 0) StatTile("Avoided", Format.number(Math.floor(q.unitsAvoided)), "skipped", Modifier.weight(1f))
                StatTile("Best run", "${q.bestMs / HabitMath.DAY_MS}", "days", Modifier.weight(1f))
                if (h.costPerDay <= 0 && h.unitsPerDay <= 0) StatTile("Slips", "${q.slips}", "logged", Modifier.weight(1f))
            }

            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BlockTitle(next?.let { "Next: ${it.label}" } ?: "Every milestone reached", Modifier.weight(1f))
                    next?.let {
                        val left = it.days * HabitMath.DAY_MS - q.currentMs
                        Text("${Format.duration(left)} to go", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(10.dp))
                WavyProgress(QuitMath.towardNext(q.currentMs).toFloat(), color, color.copy(alpha = 0.15f))
                Spacer(Modifier.height(14.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuitMath.milestones.forEach { m ->
                        val got = q.currentMs >= m.days * HabitMath.DAY_MS
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(44.dp).clip(if (got) SunnyShape else CircleShape)
                                    .background(if (got) color.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHighest),
                                contentAlignment = Alignment.Center,
                            ) { PathIcon(if (got) Icons24.TROPHY else Icons24.LOCK, if (got) color else MaterialTheme.colorScheme.outline, 20.dp, 2f) }
                            Text(m.short, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (got) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BlockTitle("Why I'm quitting", Modifier.weight(1f))
                    TextButton(onClick = { addReason = true }) { Text("Add") }
                }
                if (h.reasons.isEmpty()) Text("Write down your reasons — reading them during a craving really helps.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                h.reasons.forEachIndexed { i, r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                        Spacer(Modifier.width(12.dp))
                        Text(r, Modifier.weight(1f), fontSize = 15.sp)
                        Box(Modifier.size(36.dp).clip(CircleShape).clickable { vm.save(h.copy(reasons = h.reasons.filterIndexed { k, _ -> k != i })) }, contentAlignment = Alignment.Center) {
                            PathIcon(Icons24.CLOSE, MaterialTheme.colorScheme.onSurfaceVariant, 16.dp, 2f)
                        }
                    }
                }
            }

            AppCard {
                BlockTitle("Slip history")
                Spacer(Modifier.height(6.dp))
                if (slips.isEmpty()) Text("No slips. Every day so far has been clean.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                var prev = now
                slips.forEach { s ->
                    val run = prev - s.at
                    prev = s.at
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(backupDate(s.at), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Then clean for ${Format.duration(run)}" + if (s.note.isNotBlank()) " · ${s.note}" else "",
                                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Box(Modifier.size(40.dp).clip(CircleShape).clickable {
                            val before = vm.snapshot()
                            vm.removeSlip(s.id)
                            notify("Slip removed") { vm.undo(before) }
                        }, contentAlignment = Alignment.Center) { PathIcon(Icons24.TRASH, MaterialTheme.colorScheme.onSurfaceVariant, 18.dp, 1.8f) }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { slip = true }, Modifier.weight(1f).height(56.dp)) { Text("I slipped", color = MaterialTheme.colorScheme.error) }
                Button(onClick = { breathe = true }, Modifier.weight(1f).height(56.dp), colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = onColorOf(color))) {
                    Text("Craving? Breathe")
                }
            }
            BottomSpace()
        }
    }
    if (slip) SlipDialog(LocalDate.now(), onLog = { at, n -> vm.slip(h, at, n); slip = false; notify("Logged. Your best run (${q.bestMs / HabitMath.DAY_MS} days) stays on record.", null) }, onDismiss = { slip = false })
    if (breathe) BreathingDialog(h.reasons) { breathe = false }
    if (addReason) TextDialog("Add a reason", "", "e.g. Sleep better", { r -> if (r.isNotBlank()) vm.save(h.copy(reasons = h.reasons + r)); addReason = false }, { addReason = false })
}

/** One minute of slow breathing (in 4s, out 6s) to ride out a craving, with the person's own reasons. */
@Composable
fun BreathingDialog(reasons: List<String>, onClose: () -> Unit) {
    var secondsLeft by remember { mutableStateOf(60) }
    LaunchedEffect(Unit) { while (secondsLeft > 0) { delay(1000); secondsLeft-- } }
    val t = rememberInfiniteTransition(label = "breath")
    val s by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(5000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "size")
    val breathingIn = ((60 - secondsLeft) % 10) < 5
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(if (secondsLeft == 0) "I'm good" else "Close") } },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(200.dp).scale(s).clip(CookieShape).background(MaterialTheme.colorScheme.primaryContainer))
                    Text(if (secondsLeft == 0) "Well done" else if (breathingIn) "Breathe in" else "Breathe out", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Spacer(Modifier.height(12.dp))
                Text(if (secondsLeft > 0) "$secondsLeft s" else "The craving passes. You didn't.", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (reasons.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("Remember: " + reasons.joinToString(" · "), fontSize = 14.sp, textAlign = TextAlign.Center)
                }
            }
        },
    )
}
