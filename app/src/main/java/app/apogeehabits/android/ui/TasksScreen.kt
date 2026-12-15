package app.apogeehabits.android.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.apogeehabits.android.AppViewModel
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.android.data.Reminders
import app.apogeehabits.core.Format
import app.apogeehabits.core.Priority
import app.apogeehabits.core.SubTask
import app.apogeehabits.core.Task
import app.apogeehabits.core.TaskMath
import app.apogeehabits.core.TaskRepeat
import app.apogeehabits.core.newId
import java.time.LocalDate

@Composable
fun TasksScreen(vm: AppViewModel, notify: Notify, editTask: (Task?) -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val today = rememberToday()
    val now = System.currentTimeMillis()
    val dueNow = remember(data, today) { TaskMath.forDay(data.tasks, today, today) }
    val upcoming = remember(data, today) { TaskMath.upcoming(data.tasks, today) }
    val someday = remember(data) { TaskMath.someday(data.tasks) }
    val done = remember(data) { TaskMath.recentlyDone(data.tasks, now) }
    var showDone by remember { mutableStateOf(false) }
    val toggle: (Task) -> Unit = { t ->
        if (t.done) vm.reopenTask(t.id) else {
            vm.completeTask(t.id)
            notify("Done: ${t.title}" + if (t.repeat != TaskRepeat.NONE) " · next one added" else "") { vm.reopenTask(t.id) }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp)) {
        item {
            Column(Modifier.padding(top = 12.dp, bottom = 12.dp)) {
                Text("${dueNow.size + upcoming.size + someday.size} open", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PageTitle("Tasks")
            }
        }
        if (dueNow.isEmpty() && upcoming.isEmpty() && someday.isEmpty()) item {
            EmptyState(Icons24.TASKS, "Nothing on your list", "Add one-off to-dos and errands here. They show on Today when they're due.")
        }
        fun section(title: String, list: List<Task>) {
            if (list.isEmpty()) return
            item(key = "h-$title") { Text(title, Modifier.padding(top = 8.dp, bottom = 8.dp), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item(key = "s-$title") {
                Segmented(list.size) { i, shape -> TaskRow(list[i], today, shape, onToggle = { toggle(list[i]) }, onOpen = { editTask(list[i]) }) }
                Spacer(Modifier.height(10.dp))
            }
        }
        section("Today", dueNow)
        section("Tomorrow", upcoming.filter { it.due == today.plusDays(1) })
        section("Next 7 days", upcoming.filter { val d = it.due; d != null && d.isAfter(today.plusDays(1)) && !d.isAfter(today.plusDays(7)) })
        section("Later", upcoming.filter { val d = it.due; d != null && d.isAfter(today.plusDays(7)) })
        section("Someday", someday)
        if (done.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { showDone = !showDone }) { Text(if (showDone) "Hide done" else "Done this week (${done.size})") }
                    Spacer(Modifier.weight(1f))
                    if (showDone) TextButton(onClick = {
                        val before = vm.snapshot()
                        vm.clearDoneTasks()
                        notify("Cleared done tasks") { vm.undo(before) }
                    }) { Text("Clear") }
                }
            }
            if (showDone) item {
                Segmented(done.size) { i, shape -> TaskRow(done[i], today, shape, onToggle = { toggle(done[i]) }, onOpen = { editTask(done[i]) }) }
            }
        }
        item { BottomSpace() }
    }
}

/** Add or edit a task: title, due day and time, repeat, priority, reminder, sub-tasks, notes. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskSheet(vm: AppViewModel, editing: Task?, notify: Notify, onClose: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val today = LocalDate.now()
    val isNew = editing == null
    var t by remember(editing?.id) { mutableStateOf(editing ?: Task(id = newId(), title = "", due = today)) }
    val subs = remember(editing?.id) { mutableStateListOf<SubTask>().apply { addAll(editing?.subtasks ?: emptyList()) } }
    var newSub by remember { mutableStateOf("") }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var repeatMenu by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun save() {
        if (t.title.isBlank()) { onClose(); return }
        val final = t.copy(title = t.title.trim(), notes = t.notes.trim(), subtasks = subs.toList(), remind = t.remind && t.due != null)
        vm.saveTask(final)
        if (isNew) notify("Task added", null)
        onClose()
    }

    ModalBottomSheet(onDismissRequest = { save() }, sheetState = sheet, containerColor = sheetColor()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                t.title, { t = t.copy(title = it.take(120)) }, Modifier.fillMaxWidth(), placeholder = { Text("What needs doing?") },
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), shape = RoundedCornerShape(16.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(t.due == today, onClick = { t = t.copy(due = today) }, label = { Text("Today") })
                FilterChip(t.due == today.plusDays(1), onClick = { t = t.copy(due = today.plusDays(1)) }, label = { Text("Tomorrow") })
                val other = t.due.let { it != null && it != today && it != today.plusDays(1) }
                FilterChip(other, onClick = { pickDate = true }, label = { Text(if (other) Format.date(t.due!!, today) else "Pick a day") },
                    leadingIcon = { PathIcon(Icons24.CALENDAR, MaterialTheme.colorScheme.onSurface, 14.dp, 2f) })
                FilterChip(t.due == null, onClick = { t = t.copy(due = null, time = null, remind = false) }, label = { Text("Someday") })
            }
            if (t.due != null) Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { pickTime = true }) {
                    PathIcon(Icons24.CLOCK, MaterialTheme.colorScheme.primary, 16.dp, 2f)
                    Spacer(Modifier.width(6.dp))
                    Text(t.time?.let { Prefs.time(it) } ?: "Add a time")
                }
                if (t.time != null) TextButton(onClick = { t = t.copy(time = null) }) { Text("No time") }
                Spacer(Modifier.weight(1f))
                Text("Remind me", fontSize = 14.sp)
                Spacer(Modifier.width(8.dp))
                Switch(t.remind, { on ->
                    if (on && Build.VERSION.SDK_INT >= 33 && !Reminders.canNotify(context)) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    t = t.copy(remind = on)
                })
            }
            if (t.remind && t.due != null && t.time == null) Text("You'll get the reminder at 9:00 AM that day.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Priority", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            ConnectedButtonGroup(Priority.values().map { it.label }, t.priority.ordinal, { t = t.copy(priority = Priority.values()[it]) }, fontSize = 13)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Repeat", Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Box {
                    TextButton(onClick = { repeatMenu = true }) { Text(t.repeat.label) }
                    DropdownMenu(repeatMenu, { repeatMenu = false }) {
                        TaskRepeat.values().forEach { r -> DropdownMenuItem(text = { Text(r.label) }, onClick = { repeatMenu = false; t = t.copy(repeat = r, due = t.due ?: today) }) }
                    }
                }
            }
            Text("Steps", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            subs.forEachIndexed { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(s.done, { subs[i] = s.copy(done = it) })
                    Text(s.text, Modifier.weight(1f), fontSize = 15.sp)
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable { subs.removeAt(i) }, contentAlignment = Alignment.Center) {
                        PathIcon(Icons24.CLOSE, MaterialTheme.colorScheme.onSurfaceVariant, 16.dp, 2f)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(newSub, { newSub = it.take(100) }, Modifier.weight(1f), placeholder = { Text("Add a step") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                TextButton(onClick = { if (newSub.isNotBlank()) { subs.add(SubTask(newId(), newSub.trim())); newSub = "" } }) { Text("Add") }
            }
            if (data.categories.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(t.category.isBlank(), onClick = { t = t.copy(category = "") }, label = { Text("No category") })
                data.categories.forEach { c -> FilterChip(t.category == c.name, onClick = { t = t.copy(category = c.name) }, label = { Text(c.name) }) }
            }
            OutlinedTextField(t.notes, { t = t.copy(notes = it.take(1000)) }, Modifier.fillMaxWidth(), label = { Text("Notes") }, minLines = 2, shape = RoundedCornerShape(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!isNew) OutlinedButton(onClick = {
                    val before = vm.snapshot()
                    vm.deleteTask(t.id)
                    notify("Task deleted") { vm.undo(before) }
                    onClose()
                }, Modifier.weight(1f).height(52.dp)) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                Button(onClick = { save() }, Modifier.weight(1f).height(52.dp), enabled = t.title.isNotBlank()) { Text(if (isNew) "Add task" else "Save") }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (pickDate) DateDialog(t.due ?: today, { t = t.copy(due = it); pickDate = false }, { pickDate = false })
    if (pickTime) TimeDialog(t.time ?: (9 * 60), { t = t.copy(time = it); pickTime = false }, { pickTime = false })
}
