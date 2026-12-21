package app.apogeehabits.android.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.apogeehabits.android.AppViewModel
import app.apogeehabits.android.Route
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.android.data.Reminders
import app.apogeehabits.android.health.Health
import app.apogeehabits.core.Actions
import app.apogeehabits.core.Category
import app.apogeehabits.core.ChecklistItem
import app.apogeehabits.core.Format
import app.apogeehabits.core.Goal
import app.apogeehabits.core.Habit
import app.apogeehabits.core.HabitKind
import app.apogeehabits.core.HealthSource
import app.apogeehabits.core.Repeat
import app.apogeehabits.core.Templates
import app.apogeehabits.core.TimeOfDay
import app.apogeehabits.core.newId
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
private fun Section(title: String, sub: String? = null, content: @Composable () -> Unit) {
    AppCard {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (sub != null) Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(12.dp))
        content()
    }
}

/** − value + with the number in the middle. */
@Composable
fun Stepper(value: Int, range: IntRange, label: String, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(Icons24.MINUS, "Fewer", { onChange((value - 1).coerceIn(range)) })
        Text("$value $label", Modifier.padding(horizontal = 16.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        RoundIconButton(Icons24.PLUS, "More", { onChange((value + 1).coerceIn(range)) })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditHabitScreen(vm: AppViewModel, id: String?, template: Int, notify: Notify) {
    val data by vm.data.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val now = System.currentTimeMillis()
    val original = remember(id) {
        id?.let { data.habit(it) }
            ?: Templates.all.getOrNull(template)?.toHabit(today, now, 0)
            ?: Habit(id = newId(), name = "", startDate = today, color = HabitColors.random(), icon = "check")
    }
    val isNew = id == null
    var h by remember(id) { mutableStateOf(original) }
    val steps = remember(id) { mutableStateListOf<ChecklistItem>().apply { addAll(original.checklist) } }
    var typedTarget by remember(id) { mutableStateOf(false) }
    var targetText by remember(id) { mutableStateOf(Format.number(original.target).replace(",", "")) }
    var stepText by remember(id) { mutableStateOf(Format.number(original.step).replace(",", "")) }
    var costText by remember(id) { mutableStateOf(if (original.costPerDay > 0) Format.number(original.costPerDay).replace(",", "") else "") }
    var unitsText by remember(id) { mutableStateOf(if (original.unitsPerDay > 0) Format.number(original.unitsPerDay).replace(",", "") else "") }
    var newStep by remember { mutableStateOf("") }
    var iconPicker by remember { mutableStateOf(false) }
    var addTime by remember { mutableStateOf(false) }
    var pickStart by remember { mutableStateOf(false) }
    var pickQuitDate by remember { mutableStateOf(false) }
    var pickQuitTime by remember { mutableStateOf(false) }
    var newCategory by remember { mutableStateOf(false) }
    var healthMenu by remember { mutableStateOf(false) }
    var stackMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val color = habitColor(h.color)

    val healthPermission = rememberLauncherForActivityResult(Health.requestContract()) { }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun close() {
        while (vm.routes.lastOrNull().let { it is Route.Edit || it == Route.Templates }) vm.back()
    }

    fun save() {
        val target = targetText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: h.target
        val step = stepText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: h.step
        val final = h.copy(
            name = h.name.trim().ifBlank { "New habit" },
            description = h.description.trim(),
            target = if (h.kind == HabitKind.CHECK || h.kind == HabitKind.QUIT) 1.0 else target,
            step = step,
            checklist = if (h.kind == HabitKind.CHECKLIST) steps.toList() else h.checklist,
            costPerDay = costText.replace(',', '.').toDoubleOrNull() ?: 0.0,
            unitsPerDay = unitsText.replace(',', '.').toDoubleOrNull() ?: 0.0,
            health = if (h.kind == HabitKind.AMOUNT) h.health else HealthSource.NONE,
            quitSince = if (h.kind == HabitKind.QUIT && h.quitSince == 0L) System.currentTimeMillis() else h.quitSince,
        )
        fun done() {
            notify(if (isNew) "${final.name} added" else "Saved", null)
            close()
        }
        if (!final.isAuto) { vm.save(final); done() }
        else {
            vm.saveAndSync(final)
            Prefs.setHealthOn(context, true)
            Health.schedule(context)
            val perm = Health.permissionFor(final.health)
            // Ask before this page closes: closing it first could cancel the question
            scope.launch {
                if (Health.status(context) == Health.Status.READY && perm != null && perm !in Health.granted(context)) {
                    runCatching { healthPermission.launch(setOf(perm, Health.BACKGROUND)) }
                }
                done()
            }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons24.CLOSE, "Close without saving", { vm.back() })
            Text(if (isNew) "New habit" else "Edit habit", Modifier.weight(1f).padding(start = 12.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Button(onClick = ::save, enabled = h.name.isNotBlank()) { Text("Save") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // name, icon and color
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clip(CircleShape).clickable { iconPicker = !iconPicker }) { HabitBadge(h.icon, h.color, h.id, 60.dp) }
                    Spacer(Modifier.width(14.dp))
                    OutlinedTextField(
                        h.name, { h = h.copy(name = it.take(60)) }, Modifier.weight(1f), label = { Text("Name") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), shape = RoundedCornerShape(16.dp),
                    )
                }
                if (iconPicker) {
                    Spacer(Modifier.height(12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HabitIcons.all.keys.forEach { k ->
                            val sel = k == h.icon
                            Box(
                                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                                    .background(if (sel) color.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable { h = h.copy(icon = k) },
                                contentAlignment = Alignment.Center,
                            ) { PathIcon(HabitIcons.path(k), if (sel) color else MaterialTheme.colorScheme.onSurfaceVariant, 22.dp, 2f) }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HabitColors.forEach { c ->
                        val sel = c == h.color
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(habitColor(c))
                                .border(if (sel) 3.dp else 0.dp, if (sel) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                                .clickable { h = h.copy(color = c) },
                            contentAlignment = Alignment.Center,
                        ) { if (sel) PathIcon(Icons24.CHECK, onColorOf(habitColor(c)), 16.dp, 3f) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    h.description, { h = h.copy(description = it.take(200)) }, Modifier.fillMaxWidth(),
                    label = { Text("Why or how (optional)") }, shape = RoundedCornerShape(16.dp),
                )
            }

            Section("Type", if (isNew) null else "Changing the type keeps the history, but old days may count differently.") {
                ConnectedButtonGroup(
                    listOf("Yes / no", "Amount", "Steps", "Quit"),
                    when (h.kind) { HabitKind.CHECK -> 0; HabitKind.AMOUNT -> 1; HabitKind.CHECKLIST -> 2; HabitKind.QUIT -> 3 },
                    { i ->
                        val k = listOf(HabitKind.CHECK, HabitKind.AMOUNT, HabitKind.CHECKLIST, HabitKind.QUIT)[i]
                        h = h.copy(kind = k, quitSince = if (k == HabitKind.QUIT && h.quitSince == 0L) System.currentTimeMillis() else h.quitSince,
                            remindOnlyIfOpen = k != HabitKind.QUIT)
                    },
                    fontSize = 13,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    when (h.kind) {
                        HabitKind.CHECK -> "Tap once when it's done."
                        HabitKind.AMOUNT -> "Count toward a number: glasses, pages, minutes, steps…"
                        HabitKind.CHECKLIST -> "A short routine of steps, ticked one by one."
                        HabitKind.QUIT -> "Something to stop. Counts your clean time and money saved."
                    },
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            when (h.kind) {
                HabitKind.AMOUNT -> Section("Goal") {
                    ConnectedButtonGroup(listOf("At least", "At most"), if (h.goal == Goal.AT_LEAST) 0 else 1, { h = h.copy(goal = if (it == 0) Goal.AT_LEAST else Goal.AT_MOST) })
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            targetText, { typedTarget = true; targetText = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(9) }, Modifier.weight(1f),
                            label = { Text(if (h.goal == Goal.AT_LEAST) "Target a day" else "Limit a day") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(16.dp),
                        )
                        OutlinedTextField(
                            h.unit, { h = h.copy(unit = it.take(16)) }, Modifier.weight(1f), label = { Text("Unit") },
                            placeholder = { Text("glasses") }, singleLine = true, shape = RoundedCornerShape(16.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        stepText, { stepText = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(9) }, Modifier.fillMaxWidth(),
                        label = { Text("Each tap of + adds") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(16.dp),
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SettingIcon(Icons24.HEALTH, MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Fill in from Health Connect", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("Pixel Watch, Fitbit, Samsung Health and others", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box {
                            TextButton(onClick = { healthMenu = true }) { Text(h.health.label) }
                            DropdownMenu(healthMenu, { healthMenu = false }) {
                                HealthSource.values().forEach { s ->
                                    DropdownMenuItem(text = { Text(s.label) }, onClick = {
                                        healthMenu = false
                                        if (s != HealthSource.NONE && s != h.health) {
                                            val typed = targetText.replace(',', '.').toDoubleOrNull()?.takeIf { typedTarget }
                                            targetText = Format.number(Actions.targetFor(h.name, s, typed)).replace(",", "")
                                            stepText = Format.number(s.step).replace(",", "")
                                        }
                                        h = h.copy(health = s, unit = if (s != HealthSource.NONE) s.unit else h.unit, goal = if (s != HealthSource.NONE) (if (s.atMost) Goal.AT_MOST else Goal.AT_LEAST) else h.goal)
                                    })
                                }
                            }
                        }
                    }
                    if (h.health != HealthSource.NONE && Health.status(context) != Health.Status.READY) {
                        Spacer(Modifier.height(8.dp))
                        Text("Health Connect isn't set up on this phone yet.", fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
                        if (Health.status(context) == Health.Status.NOT_INSTALLED || Health.status(context) == Health.Status.NEEDS_UPDATE) {
                            TextButton(onClick = { runCatching { context.startActivity(Health.installIntent()) } }) { Text("Get Health Connect") }
                        }
                    }
                }
                HabitKind.CHECKLIST -> Section("Steps", "Done when every step is ticked.") {
                    steps.forEachIndexed { i, s ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}.", Modifier.width(28.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedTextField(s.text, { t -> steps[i] = s.copy(text = t.take(80)) }, Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(14.dp))
                            if (i > 0) Box(Modifier.size(40.dp).clip(CircleShape).clickable { val x = steps.removeAt(i); steps.add(i - 1, x) }, contentAlignment = Alignment.Center) {
                                PathIcon("M6 15l6-6 6 6", MaterialTheme.colorScheme.onSurfaceVariant, 18.dp, 2f)
                            }
                            Box(Modifier.size(40.dp).clip(CircleShape).clickable { steps.removeAt(i) }, contentAlignment = Alignment.Center) {
                                PathIcon(Icons24.CLOSE, MaterialTheme.colorScheme.onSurfaceVariant, 16.dp, 2f)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(newStep, { newStep = it.take(80) }, Modifier.weight(1f), placeholder = { Text("Add a step") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                        TextButton(onClick = { if (newStep.isNotBlank()) { steps.add(ChecklistItem(newId(), newStep.trim())); newStep = "" } }) { Text("Add") }
                    }
                }
                HabitKind.QUIT -> Section("Quitting", "Clean time counts from here. You can log slips later.") {
                    val start = Instant.ofEpochMilli(h.quitSince.takeIf { it > 0 } ?: System.currentTimeMillis()).atZone(ZoneId.systemDefault())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { pickQuitDate = true }, Modifier.weight(1f)) { Text(Format.date(start.toLocalDate(), today)) }
                        OutlinedButton(onClick = { pickQuitTime = true }, Modifier.weight(1f)) { Text(Prefs.time(start.hour * 60 + start.minute)) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            costText, { costText = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(8) }, Modifier.weight(1f),
                            label = { Text("Cost a day") }, prefix = { Text(Prefs.currency) }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(16.dp),
                        )
                        OutlinedTextField(
                            unitsText, { unitsText = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(6) }, Modifier.weight(1f),
                            label = { Text("How many a day") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(16.dp),
                        )
                    }
                }
                HabitKind.CHECK -> Unit
            }

            if (h.kind != HabitKind.QUIT) Section("How often") {
                ConnectedButtonGroup(
                    listOf("Daily", "Days", "Week", "Month", "Every"),
                    h.schedule.repeat.ordinal,
                    { i -> h = h.copy(schedule = h.schedule.copy(repeat = Repeat.values()[i])) },
                    fontSize = 12,
                )
                Spacer(Modifier.height(12.dp))
                when (h.schedule.repeat) {
                    Repeat.DAILY -> Text("Every day.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Repeat.WEEKDAYS -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Format.orderedDays(Prefs.weekStart).forEach { d ->
                            val on = d in h.schedule.days
                            FilterChip(on, onClick = {
                                val next = if (on) h.schedule.days - d else h.schedule.days + d
                                if (next.isNotEmpty()) h = h.copy(schedule = h.schedule.copy(days = next))
                            }, label = { Text(Format.dayShort(d)) })
                        }
                    }
                    Repeat.PER_WEEK -> Stepper(h.schedule.times, 1..7, if (h.schedule.times == 1) "time a week" else "times a week") { h = h.copy(schedule = h.schedule.copy(times = it)) }
                    Repeat.PER_MONTH -> Stepper(h.schedule.times, 1..31, if (h.schedule.times == 1) "time a month" else "times a month") { h = h.copy(schedule = h.schedule.copy(times = it)) }
                    Repeat.EVERY_N_DAYS -> Stepper(h.schedule.every, 2..60, "days apart") { h = h.copy(schedule = h.schedule.copy(every = it)) }
                }
                Spacer(Modifier.height(12.dp))
                Text("Part of the day", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                ConnectedButtonGroup(TimeOfDay.values().map { it.label }, h.timeOfDay.ordinal, { h = h.copy(timeOfDay = TimeOfDay.values()[it]) }, fontSize = 12)
            }

            Section("Reminders", if (h.kind == HabitKind.QUIT) "A daily word of encouragement." else "With Done and +1 buttons right on the notification.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    h.reminders.forEach { m ->
                        FilterChip(true, onClick = { h = h.copy(reminders = h.reminders - m) }, label = { Text(Prefs.time(m)) },
                            trailingIcon = { PathIcon(Icons24.CLOSE, MaterialTheme.colorScheme.onSurface, 14.dp, 2f) })
                    }
                    FilterChip(false, onClick = {
                        if (Build.VERSION.SDK_INT >= 33 && !Reminders.canNotify(context)) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        addTime = true
                    }, label = { Text("Add time") }, leadingIcon = { PathIcon(Icons24.PLUS, MaterialTheme.colorScheme.onSurface, 14.dp, 2f) })
                }
                if (h.reminders.isNotEmpty() && h.kind != HabitKind.QUIT) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Only if it isn't done yet", Modifier.weight(1f), fontSize = 15.sp)
                        Switch(h.remindOnlyIfOpen, { h = h.copy(remindOnlyIfOpen = it) })
                    }
                }
                if (h.reminders.isNotEmpty() && !Reminders.exactAllowed(context) && Build.VERSION.SDK_INT >= 31) {
                    Text("Reminders may come a few minutes late.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) }
                    }) { Text("Allow exact times") }
                }
                if (h.kind != HabitKind.QUIT) {
                    Spacer(Modifier.height(10.dp))
                    val others = data.activeHabits.filter { it.id != h.id && !it.isQuit }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SettingIcon(Icons24.LINK, MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Habit stacking", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("Remind me right after I finish…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box {
                            TextButton(onClick = { stackMenu = true }, enabled = others.isNotEmpty()) {
                                Text(data.habit(h.stackAfter)?.name ?: "Off", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            DropdownMenu(stackMenu, { stackMenu = false }) {
                                DropdownMenuItem(text = { Text("Off") }, onClick = { stackMenu = false; h = h.copy(stackAfter = "") })
                                others.forEach { o -> DropdownMenuItem(text = { Text(o.name) }, onClick = { stackMenu = false; h = h.copy(stackAfter = o.id) }) }
                            }
                        }
                    }
                }
            }

            Section("Category") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(h.category.isBlank(), onClick = { h = h.copy(category = "") }, label = { Text("None") })
                    data.categories.forEach { c ->
                        FilterChip(h.category == c.name, onClick = { h = h.copy(category = c.name) }, label = { Text(c.name) },
                            leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(habitColor(c.color))) })
                    }
                    FilterChip(false, onClick = { newCategory = true }, label = { Text("New") }, leadingIcon = { PathIcon(Icons24.PLUS, MaterialTheme.colorScheme.onSurface, 14.dp, 2f) })
                }
            }

            if (h.kind != HabitKind.QUIT) Section("Start date", "Days before this aren't counted.") {
                OutlinedButton(onClick = { pickStart = true }) { Text(Format.date(h.startDate, today)) }
            }

            if (!isNew) OutlinedButton(onClick = { confirmDelete = true }, Modifier.fillMaxWidth().height(52.dp)) {
                Text("Delete habit", color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(40.dp))
        }
    }

    if (addTime) TimeDialog(h.reminders.lastOrNull()?.plus(60)?.coerceAtMost(23 * 60) ?: when (h.timeOfDay) {
        TimeOfDay.MORNING -> 8 * 60; TimeOfDay.AFTERNOON -> 13 * 60; TimeOfDay.EVENING -> 20 * 60; TimeOfDay.ANYTIME -> 9 * 60
    }, { m -> h = h.copy(reminders = (h.reminders + m).distinct().sorted()); addTime = false }, { addTime = false })
    if (pickStart) DateDialog(h.startDate, { h = h.copy(startDate = it); pickStart = false }, { pickStart = false }, max = today)
    if (pickQuitDate || pickQuitTime) {
        val zone = ZoneId.systemDefault()
        val cur = Instant.ofEpochMilli(h.quitSince.takeIf { it > 0 } ?: System.currentTimeMillis()).atZone(zone).toLocalDateTime()
        if (pickQuitDate) DateDialog(cur.toLocalDate(), { d ->
            h = h.copy(quitSince = minOf(d.atTime(cur.toLocalTime()).atZone(zone).toInstant().toEpochMilli(), System.currentTimeMillis()), startDate = d)
            pickQuitDate = false
        }, { pickQuitDate = false }, max = today)
        if (pickQuitTime) TimeDialog(cur.hour * 60 + cur.minute, { m ->
            h = h.copy(quitSince = minOf(cur.toLocalDate().atStartOfDay().plusMinutes(m.toLong()).atZone(zone).toInstant().toEpochMilli(), System.currentTimeMillis()))
            pickQuitTime = false
        }, { pickQuitTime = false })
    }
    if (newCategory) TextDialog("New category", "", "e.g. Fitness", { name ->
        if (name.isNotBlank()) {
            if (data.categories.none { it.name.equals(name, true) }) vm.saveCategory(Category(newId(), name, HabitColors.random()))
            h = h.copy(category = data.categories.firstOrNull { it.name.equals(name, true) }?.name ?: name)
        }
        newCategory = false
    }, { newCategory = false })
    if (confirmDelete) ConfirmDialog("Delete ${h.name}?", "Its whole history goes too. To keep it, archive the habit instead.", "Delete", {
        confirmDelete = false
        val before = vm.snapshot()
        vm.delete(h.id)
        vm.closeAll()
        notify("${h.name} deleted") { vm.undo(before) }
    }, { confirmDelete = false })
}

/** Pick a ready-made habit, or start from scratch. */
@Composable
fun TemplatesScreen(vm: AppViewModel) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons24.BACK, "Back", { vm.back() })
            Text("New habit", Modifier.padding(start = 12.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable(role = Role.Button) { vm.open(Route.Edit(null, -1)) }.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(48.dp).clip(CookieShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    PathIcon(Icons24.PLUS, MaterialTheme.colorScheme.onPrimary, 24.dp, 2.4f)
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Make your own", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text("Any habit, routine or thing to quit", fontSize = 13.sp, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                }
            }
            Templates.groups.forEach { g ->
                Text(g, Modifier.padding(top = 10.dp), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val list = Templates.all.withIndex().filter { it.value.group == g }
                Segmented(list.size) { i, shape ->
                    val (index, t) = list[i]
                    Row(
                        Modifier.fillMaxWidth().clip(shape).background(cardColor()).clickable { vm.open(Route.Edit(null, index)) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HabitBadge(t.icon, t.color, t.name, 42.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                buildList {
                                    add(Format.schedule(t.schedule, Prefs.weekStart))
                                    if (t.kind == HabitKind.AMOUNT) add((if (t.goal == Goal.AT_MOST) "max " else "") + Format.withUnit(t.target, t.unit))
                                    if (t.kind == HabitKind.CHECKLIST) add("${t.checklist.size} steps")
                                    if (t.kind == HabitKind.QUIT) add("clean-time counter")
                                    if (t.health != HealthSource.NONE) add("auto from Health Connect")
                                }.joinToString(" · "),
                                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        PathIcon(Icons24.CHEVRON, MaterialTheme.colorScheme.onSurfaceVariant, 18.dp, 2f)
                    }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
fun ArchivedScreen(vm: AppViewModel, notify: Notify) {
    val data by vm.data.collectAsStateWithLifecycle()
    val archived = data.habits.filter { it.archived }
    var deleting by remember { mutableStateOf<Habit?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons24.BACK, "Back", { vm.back() })
            Text("Archived habits", Modifier.padding(start = 12.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (archived.isEmpty()) EmptyState(Icons24.ARCHIVE, "Nothing archived", "Archive a habit you've finished with to hide it but keep its history.")
            Segmented(archived.size) { i, shape ->
                val h = archived[i]
                Row(Modifier.fillMaxWidth().clip(shape).background(cardColor()).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    HabitBadge(h, 42.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(h.name, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { vm.archive(h.id, false); notify("${h.name} is back", null) }) { Text("Restore") }
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable { deleting = h }, contentAlignment = Alignment.Center) {
                        PathIcon(Icons24.TRASH, MaterialTheme.colorScheme.error, 18.dp, 1.8f)
                    }
                }
            }
        }
    }
    deleting?.let { h ->
        ConfirmDialog("Delete ${h.name}?", "Its whole history goes too.", "Delete", {
            val before = vm.snapshot()
            vm.delete(h.id)
            deleting = null
            notify("${h.name} deleted") { vm.undo(before) }
        }, { deleting = null })
    }
}
