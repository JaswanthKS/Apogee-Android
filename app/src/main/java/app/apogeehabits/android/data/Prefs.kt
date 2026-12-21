package app.apogeehabits.android.data

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.DayOfWeek
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Settings of this phone (not part of the habits backup): week start, reminders' quiet hours,
 * backup choices, which habit the one-habit widget shows, and so on.
 * Read from Compose as state, so screens update the moment a setting changes.
 */
object Prefs {
    private const val FILE = "prefs"
    private var loaded = false

    var weekStart by mutableStateOf(DayOfWeek.MONDAY); private set
    var use24h by mutableStateOf(false); private set
    var currency by mutableStateOf("$"); private set

    var quietOn by mutableStateOf(true); private set
    var quietFrom by mutableStateOf(22 * 60); private set
    var quietTo by mutableStateOf(7 * 60); private set

    /** A gentle evening nudge when habits are still open. */
    var nudgeOn by mutableStateOf(false); private set
    var nudgeAt by mutableStateOf(20 * 60 + 30); private set

    var autoBackup by mutableStateOf(true); private set
    var lastBackupAt by mutableStateOf(0L); private set
    var lastBackupProblem by mutableStateOf(""); private set

    var widgetHabit by mutableStateOf(""); private set
    var celebrate by mutableStateOf(true); private set
    var hideDone by mutableStateOf(false); private set
    var haptics by mutableStateOf(true); private set

    /** The person saw the welcome page (signed in or chose to skip). */
    var welcomed by mutableStateOf(false); private set
    var healthOn by mutableStateOf(false); private set
    /** Water logged in the app is also written to Health Connect (off until the person turns it on). */
    var healthWriteWater by mutableStateOf(false); private set

    /** Habits (id:source) whose past 30 days were already read from Health Connect, so it happens once. */
    private var healthFilled = emptySet<String>()
    fun isHealthFilled(key: String) = key in healthFilled

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val localFirst = runCatching { WeekFields.of(Locale.getDefault()).firstDayOfWeek }.getOrDefault(DayOfWeek.MONDAY)
        weekStart = DayOfWeek.of(p.getInt("weekStart", localFirst.value).coerceIn(1, 7))
        use24h = p.getBoolean("use24h", DateFormat.is24HourFormat(context))
        currency = p.getString("currency", null) ?: defaultCurrency()
        quietOn = p.getBoolean("quietOn", true)
        quietFrom = p.getInt("quietFrom", 22 * 60)
        quietTo = p.getInt("quietTo", 7 * 60)
        nudgeOn = p.getBoolean("nudgeOn", false)
        nudgeAt = p.getInt("nudgeAt", 20 * 60 + 30)
        autoBackup = p.getBoolean("autoBackup", true)
        lastBackupAt = p.getLong("lastBackupAt", 0L)
        lastBackupProblem = p.getString("lastBackupProblem", "") ?: ""
        widgetHabit = p.getString("widgetHabit", "") ?: ""
        celebrate = p.getBoolean("celebrate", true)
        hideDone = p.getBoolean("hideDone", false)
        haptics = p.getBoolean("haptics", true)
        welcomed = p.getBoolean("welcomed", false)
        healthOn = p.getBoolean("healthOn", false)
        healthFilled = p.getStringSet("healthFilled", null)?.toSet() ?: emptySet()
        healthWriteWater = p.getBoolean("healthWriteWater", false)
    }

    private fun defaultCurrency(): String = runCatching {
        java.util.Currency.getInstance(Locale.getDefault()).getSymbol(Locale.getDefault())
    }.getOrNull()?.takeIf { it.length <= 3 } ?: "$"

    private fun edit(context: Context, block: android.content.SharedPreferences.Editor.() -> Unit) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().apply(block).apply()
    }

    fun setWeekStart(c: Context, v: DayOfWeek) { weekStart = v; edit(c) { putInt("weekStart", v.value) } }
    fun setUse24h(c: Context, v: Boolean) { use24h = v; edit(c) { putBoolean("use24h", v) } }
    fun setCurrency(c: Context, v: String) { currency = v.trim().take(3).ifBlank { "$" }; edit(c) { putString("currency", currency) } }
    fun setQuiet(c: Context, on: Boolean = quietOn, from: Int = quietFrom, to: Int = quietTo) {
        quietOn = on; quietFrom = from; quietTo = to
        edit(c) { putBoolean("quietOn", on); putInt("quietFrom", from); putInt("quietTo", to) }
    }
    fun setNudge(c: Context, on: Boolean = nudgeOn, at: Int = nudgeAt) {
        nudgeOn = on; nudgeAt = at
        edit(c) { putBoolean("nudgeOn", on); putInt("nudgeAt", at) }
    }
    fun setAutoBackup(c: Context, v: Boolean) { autoBackup = v; edit(c) { putBoolean("autoBackup", v) } }
    fun setBackupResult(c: Context, at: Long, problem: String) {
        if (at > 0) lastBackupAt = at
        lastBackupProblem = problem
        edit(c) { if (at > 0) putLong("lastBackupAt", at); putString("lastBackupProblem", problem) }
    }
    fun setWidgetHabit(c: Context, id: String) { widgetHabit = id; edit(c) { putString("widgetHabit", id) } }
    fun setCelebrate(c: Context, v: Boolean) { celebrate = v; edit(c) { putBoolean("celebrate", v) } }
    fun setHideDone(c: Context, v: Boolean) { hideDone = v; edit(c) { putBoolean("hideDone", v) } }
    fun setHaptics(c: Context, v: Boolean) { haptics = v; edit(c) { putBoolean("haptics", v) } }
    fun setWelcomed(c: Context, v: Boolean) { welcomed = v; edit(c) { putBoolean("welcomed", v) } }
    fun setHealthOn(c: Context, v: Boolean) { healthOn = v; edit(c) { putBoolean("healthOn", v) } }
    fun addHealthFilled(c: Context, keys: Collection<String>) { healthFilled = healthFilled + keys; edit(c) { putStringSet("healthFilled", healthFilled) } }
    fun setHealthWriteWater(c: Context, v: Boolean) { healthWriteWater = v; edit(c) { putBoolean("healthWriteWater", v) } }

    /** Is [minute] (after midnight) inside the quiet hours? Handles hours that cross midnight. */
    fun isQuiet(minute: Int): Boolean {
        if (!quietOn || quietFrom == quietTo) return false
        return if (quietFrom < quietTo) minute in quietFrom until quietTo else minute >= quietFrom || minute < quietTo
    }

    fun time(minutes: Int): String = app.apogeehabits.core.Format.time(minutes, use24h)
}
