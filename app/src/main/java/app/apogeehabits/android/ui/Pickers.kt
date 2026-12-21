package app.apogeehabits.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.apogeehabits.android.AppViewModel
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.core.Format
import app.apogeehabits.core.Goal
import app.apogeehabits.core.HabitKind
import app.apogeehabits.core.HabitMath
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(initialMinute: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initialMinute / 60, initialMinute % 60, is24Hour = Prefs.use24h)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state) } },
    )
}

/** Picks a day. [max] = latest allowed (today for logging past days), [min] = earliest. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateDialog(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit, min: LocalDate? = null, max: LocalDate? = null) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val d = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                return (min == null || !d.isBefore(min)) && (max == null || !d.isAfter(max))
            }
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } ?: onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(state) }
}

/** Type a number (an exact amount for a day, a target...). */
@Composable
fun NumberDialog(title: String, initial: Double, unit: String, onPick: (Double) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(if (initial == 0.0) "" else Format.number(initial).replace(",", "")) }
    val value = text.replace(',', '.').toDoubleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                text, { text = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(10) },
                singleLine = true, suffix = { if (unit.isNotBlank()) Text(unit) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(enabled = value != null, onClick = { value?.let(onPick) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun TextDialog(title: String, initial: String, hint: String, onPick: (String) -> Unit, onDismiss: () -> Unit, singleLine: Boolean = true) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it.take(500) }, singleLine = singleLine, placeholder = { Text(hint) }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onPick(text.trim()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = true) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirm, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Edit one day of one habit: set the exact amount, tick it, skip it (keeps the streak) or add a note.
 * Opened by long-pressing a habit, or tapping a day on its calendar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DaySheet(vm: AppViewModel, habitId: String, day: LocalDate, onClose: () -> Unit) {
    val data by vm.data.collectAsState()
    val h = data.habit(habitId)
    if (h == null) { LaunchedEffect(habitId) { onClose() }; return }
    val today = LocalDate.now()
    val e = data.entry(h.id, day)
    val item = HabitMath.dayItem(data, h, day, today, Prefs.weekStart, vm.zone)
    var note by remember(habitId, day) { mutableStateOf(e?.note ?: "") }
    var number by remember { mutableStateOf(false) }
    var slip by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val color = habitColor(h)
    val close = {
        if (note.trim() != (e?.note ?: "")) vm.note(h, day, note)
        onClose()
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = sheet, containerColor = sheetColor()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HabitBadge(h, 44.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(h.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(Format.date(day, today), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when (h.kind) {
                HabitKind.CHECK -> ConnectedButtonGroup(listOf("Not done", "Done"), if (item.done) 1 else 0, { i ->
                    if ((i == 1) != item.done) vm.tap(h, day)
                })
                HabitKind.AMOUNT -> Row(verticalAlignment = Alignment.CenterVertically) {
                    // measured days are corrected by tapping the number
                    if (!h.isMeasured) FilledTonalIconButton(onClick = { vm.add(h, day, -h.step) }, modifier = Modifier.size(52.dp)) { PathIcon(Icons24.MINUS, MaterialTheme.colorScheme.onSecondaryContainer, 22.dp, 2.2f) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        TextButton(onClick = { number = true }) {
                            Text(Format.number(e?.value ?: 0.0), fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = color)
                        }
                        Text(
                            (if (h.goal == Goal.AT_MOST) "max " else "of ") + Format.withUnit(h.target, h.unit) + if (e?.auto == true) " · from Health Connect" else "",
                            fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!h.isMeasured) FilledTonalIconButton(onClick = { vm.add(h, day, h.step) }, modifier = Modifier.size(52.dp)) { PathIcon(Icons24.PLUS, MaterialTheme.colorScheme.onSecondaryContainer, 22.dp, 2.2f) }
                }
                HabitKind.CHECKLIST -> if (h.checklist.isEmpty()) {
                    ConnectedButtonGroup(listOf("Not done", "Done"), if (item.done) 1 else 0, { i -> if ((i == 1) != item.done) vm.tap(h, day) })
                } else Column {
                    h.checklist.forEach { s ->
                        val on = s.id in (e?.checked ?: emptySet())
                        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(checked = on, onCheckedChange = { vm.toggleStep(h, day, s.id) })
                            Text(s.text, fontSize = 15.sp)
                        }
                    }
                }
                HabitKind.QUIT -> OutlinedButton(onClick = { slip = true }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(if (item.done) "Log a slip on this day" else "Slipped on this day · log another")
                }
            }
            if (!h.isQuit) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Skip this day", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text("Sick, travelling, rest day… it won't break the streak.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = e?.skipped == true, onCheckedChange = { vm.skip(h, day, it) })
            }
            OutlinedTextField(
                note, { note = it.take(500) }, label = { Text("Note") }, placeholder = { Text("How did it go?") },
                modifier = Modifier.fillMaxWidth(), minLines = 2, shape = RoundedCornerShape(16.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (e != null && !h.isQuit) OutlinedButton(onClick = { vm.clearDay(h, day); note = "" }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Clear day") }
                Button(onClick = close, modifier = Modifier.weight(1f).height(52.dp)) { Text("Done") }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
    if (number) NumberDialog("Amount on ${Format.date(day, today).lowercase()}", e?.value ?: 0.0, h.unit, { vm.setAmount(h, day, it); number = false }, { number = false })
    if (slip) SlipDialog(day, onLog = { at, n -> vm.slip(h, at, n); slip = false }, onDismiss = { slip = false })
}

/** Log a slip on a quit habit: when, and an optional note about what triggered it. */
@Composable
fun SlipDialog(day: LocalDate, onLog: (Long, String) -> Unit, onDismiss: () -> Unit) {
    var note by remember { mutableStateOf("") }
    var minute by remember { mutableStateOf(java.time.LocalTime.now().let { it.hour * 60 + it.minute }) }
    var pickTime by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log a slip") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("It happens. Logging it honestly keeps your record true, and your best run stays on record.", fontSize = 14.sp)
                OutlinedButton(onClick = { pickTime = true }) { Text("${Format.date(day, today)} at ${Prefs.time(minute)}") }
                OutlinedTextField(note, { note = it.take(200) }, placeholder = { Text("What triggered it? (optional)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val at = day.atStartOfDay().plusMinutes(minute.toLong()).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                onLog(minOf(at, System.currentTimeMillis()), note)
            }) { Text("Log slip", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (pickTime) TimeDialog(minute, { minute = it; pickTime = false }, { pickTime = false })
}

/** A small round tinted button with an icon (used in page headers). */
@Composable
fun RoundIconButton(path: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.material3.IconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp).semantics { contentDescription = label },
        colors = androidx.compose.material3.IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) { PathIcon(path, MaterialTheme.colorScheme.onSurface, 22.dp, 2f) }
}
