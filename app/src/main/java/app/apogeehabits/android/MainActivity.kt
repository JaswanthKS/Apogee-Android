package app.apogeehabits.android

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.fragment.app.FragmentActivity
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.android.data.Reminders
import app.apogeehabits.android.ui.AppLock
import app.apogeehabits.android.ui.HabitsRoot
import app.apogeehabits.android.ui.HabitsTheme
import app.apogeehabits.android.ui.LockScreen
import app.apogeehabits.android.ui.isDarkAppearance

class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()
    private var stoppedAt = 0L

    override fun onStop() { super.onStop(); stoppedAt = SystemClock.elapsedRealtime() }

    override fun onStart() {
        super.onStart()
        val allowed = if (AppLock.outForPicker) 10 * 60_000L else 30_000L
        AppLock.outForPicker = false
        if (AppLock.enabled && stoppedAt != 0L && SystemClock.elapsedRealtime() - stoppedAt > allowed) AppLock.locked = true
        if (AppLock.locked) AppLock.prompt(this)
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.load(this)
        AppLock.load(this)
        // long-press the app icon: "New habit" and "New task"
        runCatching {
            fun shortcut(id: String, label: String, action: String) = ShortcutInfoCompat.Builder(this, id)
                .setShortLabel(label)
                .setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher))
                .setIntent(Intent(this, MainActivity::class.java).setAction(action))
                .build()
            ShortcutManagerCompat.setDynamicShortcuts(
                this, listOf(shortcut("new_habit", "New habit", ACTION_NEW_HABIT), shortcut("new_task", "New task", ACTION_NEW_TASK)),
            )
        }
        if (savedInstanceState == null) handle(intent)
        enableEdgeToEdge()
        setContent {
            val dark = isDarkAppearance()
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            HabitsTheme { if (AppLock.locked) LockScreen() else HabitsRoot(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** Opened from a notification, a shortcut or a widget. */
    private fun handle(i: Intent?) {
        i ?: return
        i.getStringExtra(Reminders.EXTRA_OPEN_HABIT)?.let { id ->
            vm.closeAll()
            vm.open(Route.HabitPage(id))
        }
        if (i.getBooleanExtra(Reminders.EXTRA_OPEN_TASKS, false)) { vm.closeAll(); vm.tab = Tab.TASKS }
        when (i.action) {
            ACTION_NEW_HABIT -> { vm.closeAll(); vm.open(Route.Templates) }
            ACTION_NEW_TASK -> { vm.closeAll(); vm.tab = Tab.TASKS; QuickTask.pending = true }
        }
    }

    companion object {
        const val ACTION_NEW_HABIT = "app.apogeehabits.android.NEW_HABIT"
        const val ACTION_NEW_TASK = "app.apogeehabits.android.NEW_TASK"
    }
}

/** Set by the "New task" shortcut: the Tasks page opens its editor. */
object QuickTask {
    var pending by mutableStateOf(false)
}
