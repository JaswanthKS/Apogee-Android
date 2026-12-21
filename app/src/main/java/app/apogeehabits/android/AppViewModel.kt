package app.apogeehabits.android

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.android.data.Store
import app.apogeehabits.android.health.Health
import app.apogeehabits.core.Actions
import app.apogeehabits.core.AppData
import app.apogeehabits.core.Category
import app.apogeehabits.core.Habit
import app.apogeehabits.core.HabitMath
import app.apogeehabits.core.Task
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Pages that open over the tabs. */
sealed interface Route {
    data class HabitPage(val id: String) : Route
    /** [id] null = a new habit; [template] = index into Templates.all, or -1 for a blank one. */
    data class Edit(val id: String?, val template: Int = -1) : Route
    data object Templates : Route
    data object Archived : Route
}

enum class Tab(val label: String) { TODAY("Today"), HABITS("Habits"), TASKS("Tasks"), INSIGHTS("Insights"), SETTINGS("Settings") }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val data: StateFlow<AppData> = Store.data
    val ready: StateFlow<Boolean> = Store.ready

    var tab by mutableStateOf(Tab.TODAY)
    val routes = mutableStateListOf<Route>()
    /** The day shown on the Today page (tap a day in the strip to fill in a past day). */
    var day by mutableStateOf(LocalDate.now())
    /** Set when every habit of today has just been finished: the confetti shows once. */
    var celebrate by mutableStateOf(false)

    private var wasAllDone: Boolean? = null
    val zone: ZoneId get() = ZoneId.systemDefault()

    init {
        viewModelScope.launch {
            Store.data.collect { d ->
                val today = LocalDate.now()
                val s = HabitMath.daySummary(d, today, today, Prefs.weekStart, zone)
                val all = s.total > 0 && s.done == s.total
                if (wasAllDone == false && all && Prefs.celebrate) celebrate = true
                if (Store.ready.value) wasAllDone = all
            }
        }
    }

    fun open(r: Route) { routes.add(r) }
    fun back(): Boolean = if (routes.isNotEmpty()) { routes.removeAt(routes.lastIndex); true } else false
    fun closeAll() = routes.clear()

    /** Called when the app comes to the front: Health Connect numbers and a new day. */
    fun onResume() {
        val c = getApplication<Application>()
        if (day.isBefore(LocalDate.now().minusDays(60))) day = LocalDate.now()
        viewModelScope.launch {
            Store.awaitReady(c)
            runCatching { Health.sync(c) }
        }
    }

    private fun now() = System.currentTimeMillis()

    // ---------- habits ----------

    fun tap(h: Habit, d: LocalDate) = Store.launch { Actions.tap(it, h, d, now()) }
    fun add(h: Habit, d: LocalDate, delta: Double) = Store.launch { Actions.addAmount(it, h, d, delta, now()) }
    fun setAmount(h: Habit, d: LocalDate, v: Double) = Store.launch { Actions.setAmount(it, h, d, v, now()) }
    fun toggleStep(h: Habit, d: LocalDate, stepId: String) = Store.launch { Actions.toggleStep(it, h, d, stepId, now()) }
    fun skip(h: Habit, d: LocalDate, skipped: Boolean) = Store.launch { Actions.setSkipped(it, h, d, skipped, now()) }
    fun note(h: Habit, d: LocalDate, text: String) = Store.launch { Actions.setNote(it, h, d, text, now()) }
    fun clearDay(h: Habit, d: LocalDate) = Store.launch { Actions.clearDay(it, h, d, now()) }
    fun slip(h: Habit, at: Long, note: String) = Store.launch { Actions.addSlip(it, h, at, note, now()) }
    fun removeSlip(id: String) = Store.launch { Actions.removeSlip(it, id, now()) }
    fun save(h: Habit) = Store.launch { Actions.upsertHabit(it, h, now()) }
    fun followSteps(id: String) = Store.launch { Actions.followSteps(it, id, now()) }
    /** Saves a habit that follows Health Connect and reads its numbers right away. */
    fun saveAndSync(h: Habit) {
        viewModelScope.launch {
            Store.update { Actions.upsertHabit(it, h, now()) }
            runCatching { Health.sync(getApplication<Application>()) }
        }
    }
    fun delete(id: String) = Store.launch { Actions.deleteHabit(it, id, now()) }
    fun archive(id: String, archived: Boolean) = Store.launch { Actions.setArchived(it, id, archived, now()) }
    fun reorder(ids: List<String>) = Store.launch { Actions.reorder(it, ids, now()) }
    fun pause(id: String, from: LocalDate, to: LocalDate?) = Store.launch { Actions.pause(it, id, from, to, now()) }
    fun resume(id: String) = Store.launch { Actions.resume(it, id, LocalDate.now(), now()) }
    fun vacation(from: LocalDate, to: LocalDate) = Store.launch { Actions.vacation(it, from, to, now()) }

    // ---------- tasks ----------

    fun saveTask(t: Task) = Store.launch { Actions.upsertTask(it, t, now()) }
    fun completeTask(id: String) = Store.launch { Actions.completeTask(it, id, LocalDate.now(), now()) }
    fun reopenTask(id: String) = Store.launch { Actions.reopenTask(it, id, now()) }
    fun toggleSubtask(taskId: String, subId: String) = Store.launch { Actions.toggleSubtask(it, taskId, subId, now()) }
    fun deleteTask(id: String) = Store.launch { Actions.deleteTask(it, id, now()) }
    fun clearDoneTasks() = Store.launch { Actions.clearDoneTasks(it, now()) }

    // ---------- categories ----------

    fun saveCategory(c: Category) = Store.launch { Actions.upsertCategory(it, c, now()) }
    fun deleteCategory(id: String) = Store.launch { Actions.deleteCategory(it, id, now()) }

    // ---------- undo ----------

    /** The data as it is now, to put back with [undo]. */
    fun snapshot(): AppData = Store.data.value
    fun undo(to: AppData) = Store.launch { to.copy(savedAt = now()) }
}
