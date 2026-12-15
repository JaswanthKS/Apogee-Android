package app.apogeehabits.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.apogeehabits.android.AppViewModel
import app.apogeehabits.android.Route
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.core.Format
import app.apogeehabits.core.Habit
import app.apogeehabits.core.HabitMath
import app.apogeehabits.core.QuitMath

@Composable
fun HabitsScreen(vm: AppViewModel, notify: Notify) {
    val data by vm.data.collectAsStateWithLifecycle()
    val today = rememberToday()
    val zone = vm.zone
    val ws = Prefs.weekStart
    var filter by remember { mutableStateOf("") }
    var reorder by remember { mutableStateOf(false) }
    val habits = data.activeHabits.filter { filter.isBlank() || it.category == filter }
    val weeks = 18
    val dates = remember(today, ws) { gridDates(today, weeks, ws) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${data.activeHabits.size} active", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PageTitle("Habits")
                }
                if (data.activeHabits.size > 1) RoundIconButton(if (reorder) Icons24.CHECK else Icons24.REORDER, if (reorder) "Done reordering" else "Reorder", { reorder = !reorder })
                Spacer(Modifier.width(8.dp))
                RoundIconButton(Icons24.ARCHIVE, "Archived habits", { vm.open(Route.Archived) })
            }
        }
        if (data.categories.isNotEmpty()) item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(filter.isBlank(), onClick = { filter = "" }, label = { Text("All") }) }
                items(data.categories) { c ->
                    FilterChip(filter == c.name, onClick = { filter = if (filter == c.name) "" else c.name }, label = { Text(c.name) },
                        leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(habitColor(c.color))) })
                }
            }
        }
        if (data.activeHabits.isEmpty()) item {
            EmptyState(Icons24.GRID, "No habits yet", "Each habit gets its own grid here — one square for every day you show up.")
            Button(onClick = { vm.open(Route.Templates) }, Modifier.fillMaxWidth().height(52.dp)) { Text("Add a habit") }
        }
        items(habits, key = { it.id }) { h ->
            if (reorder) ReorderRow(h, habits.indexOf(h), habits.size,
                onUp = { vm.reorder(data.activeHabits.map { it.id }.toMutableList().apply { val i = indexOf(h.id); if (i > 0) { removeAt(i); add(i - 1, h.id) } }) },
                onDown = { vm.reorder(data.activeHabits.map { it.id }.toMutableList().apply { val i = indexOf(h.id); if (i < lastIndex) { removeAt(i); add(i + 1, h.id) } }) })
            else HabitCard(vm, h, dates, weeks)
        }
        item { BottomSpace() }
    }
}

@Composable
private fun HabitCard(vm: AppViewModel, h: Habit, dates: List<java.time.LocalDate>, weeks: Int) {
    val data by vm.data.collectAsStateWithLifecycle()
    val today = rememberToday()
    val zone = vm.zone
    val entries = data.entriesOf(h.id)
    val slips = remember(data) { HabitMath.slipDays(data.slips, h.id, zone) }
    val cells = remember(data, today) {
        dates.map { d -> Cell(d, HabitMath.progress(h, entries[d]).toFloat(), HabitMath.dayState(h, d, entries, slips, today, zone)) }
    }
    val streak = remember(data, today) { HabitMath.streak(h, entries, data.slips, today, Prefs.weekStart, zone) }
    val item = remember(data, today) { HabitMath.dayItem(data, h, today, today, Prefs.weekStart, zone) }
    val shows = HabitMath.showsOn(h, today, zone)
    val color = habitColor(h)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(cardColor()).clickable { vm.open(Route.HabitPage(h.id)) }.padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HabitBadge(h, 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(h.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = if (h.isQuit) {
                    val q = QuitMath.stats(h, data.slips, System.currentTimeMillis(), zone)
                    "${q.currentMs / HabitMath.DAY_MS} days clean · best ${q.bestMs / HabitMath.DAY_MS}"
                } else Format.schedule(h.schedule, Prefs.weekStart) + " · " + streak.unit.of(streak.current) + " streak"
                Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (shows && !h.isQuit && h.kind != app.apogeehabits.core.HabitKind.AMOUNT) {
                CheckButton(item.done, color) { vm.tap(h, today) }
            } else if (shows && h.kind == app.apogeehabits.core.HabitKind.AMOUNT) {
                AmountButtons(item, color, onAdd = { vm.tap(h, today) }, onMinus = { vm.add(h, today, -h.step) })
            }
        }
        Spacer(Modifier.height(12.dp))
        DayGrid(cells, weeks, color, today, gap = 2.5.dp)
    }
}

@Composable
private fun ReorderRow(h: Habit, index: Int, count: Int, onUp: () -> Unit, onDown: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(groupShape(index, count)).background(cardColor()).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        HabitBadge(h, 40.dp)
        Spacer(Modifier.width(12.dp))
        Text(h.name, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        if (index > 0) RoundIconButton("M6 15l6-6 6 6", "Move up", onUp)
        Spacer(Modifier.width(6.dp))
        if (index < count - 1) RoundIconButton("M6 9l6 6 6-6", "Move down", onDown)
    }
}
