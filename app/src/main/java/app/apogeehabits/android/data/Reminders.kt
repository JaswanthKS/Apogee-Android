package app.apogeehabits.android.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.apogeehabits.android.MainActivity
import app.apogeehabits.android.R
import app.apogeehabits.core.Actions
import app.apogeehabits.core.AppData
import app.apogeehabits.core.Format
import app.apogeehabits.core.Habit
import app.apogeehabits.core.HabitKind
import app.apogeehabits.core.HabitMath
import app.apogeehabits.core.Json
import app.apogeehabits.core.QuitMath
import app.apogeehabits.core.Task
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Every notification the app sends: habit reminders (with Done / +1 / Later buttons), task reminders,
 * the optional evening nudge, quit milestones and habit stacking ("next up").
 *
 * Only one alarm is ever set: the next thing due. When it rings, [fire] sends whatever is due
 * and sets the alarm for the thing after that. This keeps working after a restart (BootReceiver)
 * and needs no list of alarms to keep in step with the habits.
 */
object Reminders {
    const val CH_HABITS = "habit_reminders"
    const val CH_TASKS = "task_reminders"
    const val CH_NUDGE = "evening_nudge"
    const val CH_MILESTONES = "milestones"

    private const val PREFS = "reminders"
    private const val LAST = "lastFired"
    private const val SNOOZES = "snoozes"
    private const val TASK_DEFAULT_MINUTE = 9 * 60
    private const val STALE_MS = 2 * 60 * 60 * 1000L

    const val ACTION_DONE = "app.apogeehabits.android.DONE"
    const val ACTION_ADD = "app.apogeehabits.android.ADD"
    const val ACTION_LATER = "app.apogeehabits.android.LATER"
    const val ACTION_TASK_DONE = "app.apogeehabits.android.TASK_DONE"
    const val ACTION_TASK_LATER = "app.apogeehabits.android.TASK_LATER"
    const val EXTRA_ID = "id"
    const val EXTRA_OPEN_HABIT = "openHabit"
    const val EXTRA_OPEN_TASKS = "openTasks"

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private enum class Kind { HABIT, TASK, NUDGE, MILESTONE }
    private data class Event(val at: Long, val kind: Kind, val id: String, val extra: Int = 0)

    private fun zone(): ZoneId = ZoneId.systemDefault()
    private fun millis(d: LocalDate, minute: Int): Long =
        d.atStartOfDay().plusMinutes(minute.toLong()).atZone(zone()).toInstant().toEpochMilli()

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_HABITS, "Habit reminders", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Reminders you set on your habits" },
                NotificationChannel(CH_TASKS, "Task reminders", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Reminders for tasks with a due time" },
                NotificationChannel(CH_NUDGE, "Evening check-in", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "A nudge when habits are still open in the evening" },
                NotificationChannel(CH_MILESTONES, "Milestones", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Celebrations for clean-time milestones" },
            ),
        )
    }

    fun canNotify(context: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun exactAllowed(context: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
        context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    // ---------- what is coming up ----------

    private fun upcoming(context: Context, d: AppData, from: Long, days: Int = 8): List<Event> {
        val out = mutableListOf<Event>()
        val z = zone()
        val start = Instant.ofEpochMilli(from).atZone(z).toLocalDate()
        for (h in d.activeHabits) {
            if (h.reminders.isNotEmpty()) for (k in 0..days) {
                val day = start.plusDays(k.toLong())
                if (!HabitMath.showsOn(h, day, z)) continue
                for (m in h.reminders) {
                    val at = millis(day, m)
                    if (at >= from) out += Event(at, Kind.HABIT, h.id, m)
                }
            }
            if (h.isQuit) {
                val q = QuitMath.stats(h, d.slips, from, z)
                QuitMath.next(q.currentMs)?.let { m ->
                    val at = q.runStart + m.days * HabitMath.DAY_MS
                    if (at >= from) out += Event(at, Kind.MILESTONE, h.id, m.days)
                }
            }
        }
        for (t in d.tasks) {
            if (!t.remind || t.done) continue
            val due = t.due ?: continue
            val at = millis(due, t.time ?: TASK_DEFAULT_MINUTE)
            if (at >= from) out += Event(at, Kind.TASK, t.id)
        }
        if (Prefs.nudgeOn) for (k in 0..1) {
            val at = millis(start.plusDays(k.toLong()), Prefs.nudgeAt)
            if (at >= from) out += Event(at, Kind.NUDGE, "nudge")
        }
        snoozes(context).forEach { (at, kind, id) -> if (at >= from) out += Event(at, kind, id, -1) }
        return out.sortedBy { it.at }
    }

    private fun pendingAlarm(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 7001, Intent(context, ReminderReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Sets the one alarm for the next thing due (or clears it when nothing is). */
    fun scheduleAll(context: Context, d: AppData) {
        val c = context.applicationContext
        Prefs.load(c)
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val now = System.currentTimeMillis()
        val next = upcoming(c, d, now + 1000).firstOrNull()
        if (next == null) { am.cancel(pendingAlarm(c)); return }
        if (exactAllowed(c)) {
            runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pendingAlarm(c)) }
                .onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pendingAlarm(c)) }
        } else {
            // within about ten minutes, without any special permission
            am.setWindow(AlarmManager.RTC_WAKEUP, next.at, 10 * 60_000L, pendingAlarm(c))
        }
    }

    /** The alarm rang: send everything due since last time (but nothing hours old), then set the next alarm. */
    suspend fun fire(context: Context) {
        val c = context.applicationContext
        Prefs.load(c)
        Store.awaitReady(c)
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val from = maxOf(p.getLong(LAST, now - 60_000), now - STALE_MS)
        val d = Store.data.value
        val due = upcoming(c, d, from + 1, days = 1).filter { it.at <= now + 30_000 }
        // fired snoozes are used up
        if (due.any { it.extra == -1 }) {
            val left = snoozes(c).filter { s -> due.none { it.extra == -1 && it.kind == s.second && it.id == s.third && it.at == s.first } }
            saveSnoozes(c, left)
        }
        p.edit().putLong(LAST, now + 30_000).apply()
        for (e in due) runCatching { send(c, d, e) }
        scheduleAll(c, d)
    }

    private fun send(c: Context, d: AppData, e: Event) {
        when (e.kind) {
            Kind.HABIT -> {
                val h = d.habit(e.id) ?: return
                val today = LocalDate.now()
                val item = HabitMath.dayItem(d, h, today, today, Prefs.weekStart, zone())
                // quit habits are "done" all day long, so their reminders always go out
                if (item.done && !h.isQuit && (h.remindOnlyIfOpen || e.extra == -1)) return
                notifyHabit(c, d, h, silent = Prefs.isQuiet(minuteNow()))
            }
            Kind.TASK -> {
                val t = d.tasks.firstOrNull { it.id == e.id && !it.done } ?: return
                notifyTask(c, t)
            }
            Kind.NUDGE -> {
                val today = LocalDate.now()
                val s = HabitMath.daySummary(d, today, today, Prefs.weekStart, zone())
                val left = s.total - s.done
                if (left > 0) post(
                    c, "nudge".hashCode(), CH_NUDGE,
                    "$left ${if (left == 1) "habit" else "habits"} still open today",
                    "${s.done} of ${s.total} done. A few minutes now keeps your streaks going.",
                    openIntent(c), emptyList(), silent = false,
                )
            }
            Kind.MILESTONE -> {
                val h = d.habit(e.id) ?: return
                val m = QuitMath.milestones.firstOrNull { it.days == e.extra } ?: return
                post(
                    c, ("m" + h.id).hashCode(), CH_MILESTONES,
                    "${m.label} without ${h.name.removePrefix("No ").removePrefix("no ").removePrefix("Quit ").lowercase()}!",
                    "A new milestone for “${h.name}”. Keep going.", openIntent(c, habit = h.id), emptyList(), silent = Prefs.isQuiet(minuteNow()),
                )
            }
        }
    }

    private fun minuteNow(): Int = LocalDateTime.now().let { it.hour * 60 + it.minute }

    // ---------- notifications ----------

    private fun openIntent(c: Context, habit: String? = null, tasks: Boolean = false): PendingIntent {
        val i = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (habit != null) i.putExtra(EXTRA_OPEN_HABIT, habit)
        if (tasks) i.putExtra(EXTRA_OPEN_TASKS, true)
        return PendingIntent.getActivity(c, (habit ?: if (tasks) "tasks" else "open").hashCode(), i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun actionIntent(c: Context, action: String, id: String): PendingIntent =
        PendingIntent.getBroadcast(
            c, (action + id).hashCode(),
            Intent(c, ReminderActionReceiver::class.java).setAction(action).putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun habitNotificationId(id: String) = ("h$id").hashCode()
    fun taskNotificationId(id: String) = ("t$id").hashCode()

    private fun post(
        c: Context, id: Int, channel: String, title: String, text: String, open: PendingIntent,
        actions: List<NotificationCompat.Action>, silent: Boolean, color: Int? = null,
    ) {
        if (!canNotify(c)) return
        val b = NotificationCompat.Builder(c, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setSilent(silent)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
        color?.let { b.setColor(it) }
        actions.forEach { b.addAction(it) }
        runCatching { NotificationManagerCompat.from(c).notify(id, b.build()) }
    }

    fun notifyHabit(c: Context, d: AppData, h: Habit, silent: Boolean, stackedAfter: String? = null) {
        val today = LocalDate.now()
        val e = d.entry(h.id, today)
        val text = when {
            stackedAfter != null -> "Next up, right after $stackedAfter."
            h.kind == HabitKind.AMOUNT -> "${Format.number(e?.value ?: 0.0)} of ${Format.withUnit(h.target, h.unit)} so far today."
            h.kind == HabitKind.CHECKLIST && h.checklist.isNotEmpty() ->
                "${h.checklist.count { it.id in (e?.checked ?: emptySet()) }} of ${h.checklist.size} steps: " +
                    h.checklist.filter { it.id !in (e?.checked ?: emptySet()) }.joinToString(", ") { it.text }
            h.isQuit -> "Still going strong. You’ve got this."
            h.description.isNotBlank() -> h.description
            else -> "Time for this one."
        }
        val actions = mutableListOf<NotificationCompat.Action>()
        when (h.kind) {
            HabitKind.AMOUNT -> if (!h.isMeasured) actions += NotificationCompat.Action(0, "+${Format.withUnit(h.step, h.unit)}", actionIntent(c, ACTION_ADD, h.id))
            HabitKind.CHECK, HabitKind.CHECKLIST -> actions += NotificationCompat.Action(0, "Done", actionIntent(c, ACTION_DONE, h.id))
            HabitKind.QUIT -> Unit
        }
        if (!h.isQuit) actions += NotificationCompat.Action(0, "In 30 min", actionIntent(c, ACTION_LATER, h.id))
        post(c, habitNotificationId(h.id), CH_HABITS, h.name, text, openIntent(c, habit = h.id), actions, silent, (h.color and 0xFFFFFFFFL).toInt())
    }

    private fun notifyTask(c: Context, t: Task) {
        val text = buildString {
            append(t.time?.let { "Due ${Prefs.time(it)}" } ?: "Due today")
            if (t.notes.isNotBlank()) append(" · ").append(t.notes.lineSequence().first())
        }
        post(
            c, taskNotificationId(t.id), CH_TASKS, t.title, text, openIntent(c, tasks = true),
            listOf(
                NotificationCompat.Action(0, "Done", actionIntent(c, ACTION_TASK_DONE, t.id)),
                NotificationCompat.Action(0, "In 1 hour", actionIntent(c, ACTION_TASK_LATER, t.id)),
            ),
            silent = Prefs.isQuiet(minuteNow()),
        )
    }

    fun cancel(c: Context, id: Int) = runCatching { NotificationManagerCompat.from(c).cancel(id) }

    // ---------- snoozes ----------

    private fun snoozes(c: Context): List<Triple<Long, Kind, String>> {
        val raw = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(SNOOZES, null) ?: return emptyList()
        return runCatching {
            (Json.parse(raw) as List<*>).mapNotNull { x ->
                val m = x as? Map<*, *> ?: return@mapNotNull null
                val kind = Kind.values().firstOrNull { it.name == m["k"] } ?: return@mapNotNull null
                Triple((m["at"] as Number).toLong(), kind, m["id"] as String)
            }
        }.getOrDefault(emptyList())
    }

    private fun saveSnoozes(c: Context, list: List<Triple<Long, Kind, String>>) {
        val now = System.currentTimeMillis()
        val keep = list.filter { it.first > now - STALE_MS }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(SNOOZES, Json.write(keep.map { mapOf("at" to it.first, "k" to it.second.name, "id" to it.third) })).apply()
    }

    private fun snooze(c: Context, kind: Kind, id: String, minutes: Int) {
        val at = System.currentTimeMillis() + minutes * 60_000L
        saveSnoozes(c, snoozes(c).filterNot { it.second == kind && it.third == id } + Triple(at, kind, id))
        scheduleAll(c, Store.data.value)
    }

    // ---------- buttons on notifications ----------

    suspend fun handleAction(c: Context, action: String, id: String) {
        Prefs.load(c)
        Store.awaitReady(c)
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        when (action) {
            ACTION_DONE -> {
                val h = Store.data.value.habit(id) ?: return
                Store.update { d ->
                    val item = HabitMath.dayItem(d, h, today, today, Prefs.weekStart, zone())
                    if (item.done) d else when (h.kind) {
                        HabitKind.CHECKLIST -> h.checklist.fold(d) { acc, s ->
                            if (s.id in (acc.entry(h.id, today)?.checked ?: emptySet())) acc else Actions.toggleStep(acc, h, today, s.id, now)
                        }.let { if (h.checklist.isEmpty()) Actions.tap(it, h, today, now) else it }
                        else -> Actions.tap(d, h, today, now)
                    }
                }
                cancel(c, habitNotificationId(id))
            }
            ACTION_ADD -> {
                val h = Store.data.value.habit(id) ?: return
                val d = Store.update { Actions.addAmount(it, h, today, h.step, now) }
                val done = HabitMath.dayItem(d, h, today, today, Prefs.weekStart, zone()).done
                // keep the notification (showing the new total) until the goal is reached
                if (done) cancel(c, habitNotificationId(id)) else notifyHabit(c, d, h, silent = true)
            }
            ACTION_LATER -> {
                cancel(c, habitNotificationId(id))
                snooze(c, Kind.HABIT, id, 30)
            }
            ACTION_TASK_DONE -> {
                Store.update { Actions.completeTask(it, id, today, now) }
                cancel(c, taskNotificationId(id))
            }
            ACTION_TASK_LATER -> {
                cancel(c, taskNotificationId(id))
                snooze(c, Kind.TASK, id, 60)
            }
        }
    }

    /**
     * Habit stacking: when a habit was just finished today, remind about the habits set to follow it
     * (if they are due today and not done yet).
     */
    fun checkStacks(c: Context, old: AppData, new: AppData) {
        val followers = new.activeHabits.filter { it.stackAfter.isNotBlank() }
        if (followers.isEmpty()) return
        val today = LocalDate.now()
        val z = zone()
        for (f in followers) {
            val lead = new.habit(f.stackAfter) ?: continue
            val wasDone = old.habit(lead.id)?.let { HabitMath.dayItem(old, it, today, today, Prefs.weekStart, z).done } ?: false
            val isDone = HabitMath.dayItem(new, lead, today, today, Prefs.weekStart, z).done
            if (wasDone || !isDone) continue
            if (!HabitMath.showsOn(f, today, z)) continue
            if (HabitMath.dayItem(new, f, today, today, Prefs.weekStart, z).done) continue
            notifyHabit(c, new, f, silent = Prefs.isQuiet(minuteNow()), stackedAfter = lead.name)
        }
    }
}

/** The single reminder alarm. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Reminders.scope.launch {
            try { Reminders.fire(context) } finally { pending.finish() }
        }
    }
}

/** Done / +1 / Later on a notification. */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val id = intent.getStringExtra(Reminders.EXTRA_ID) ?: return
        val pending = goAsync()
        Reminders.scope.launch {
            try { Reminders.handleAction(context.applicationContext, action, id) } finally { pending.finish() }
        }
    }
}

/** Sets the alarm again after a restart, an app update, a time-zone change or a permission change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Reminders.scope.launch {
            try {
                val c = context.applicationContext
                Prefs.load(c)
                Store.awaitReady(c)
                Reminders.scheduleAll(c, Store.data.value)
            } finally {
                pending.finish()
            }
        }
    }
}
