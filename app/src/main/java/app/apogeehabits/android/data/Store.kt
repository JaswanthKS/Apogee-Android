package app.apogeehabits.android.data

import android.content.Context
import android.util.Log
import app.apogeehabits.android.health.Health
import app.apogeehabits.android.wear.WearSync
import app.apogeehabits.android.widget.Widgets
import app.apogeehabits.core.AppData
import app.apogeehabits.core.Codec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * The one place the person's habits live on this phone: a JSON file in the app's private storage,
 * kept in memory as [data]. Every change goes through [update], which saves the file right away and
 * then (a moment later, once a burst of taps settles) refreshes the widgets, the watch and the reminders,
 * and marks the Drive backup as due.
 */
object Store {
    private const val TAG = "Store"
    private const val FILE = "habits.json"

    private lateinit var app: Context
    private val _data = MutableStateFlow(AppData())
    val data: StateFlow<AppData> = _data
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready

    private val lock = Mutex()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sideEffects: Job? = null
    @Volatile private var started = false

    private fun file() = File(app.filesDir, FILE)

    /** Call once from the Application. Reading the file is quick, but it happens off the main thread. */
    fun init(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        scope.launch {
            lock.withLock {
                _data.value = readFile() ?: AppData()
                _ready.value = true
            }
        }
    }

    /** For receivers and widgets that may run before the app's screen: waits until the file is read. */
    suspend fun awaitReady(context: Context) {
        init(context)
        while (!_ready.value) delay(20)
    }

    private fun readFile(): AppData? {
        val f = file()
        if (!f.exists()) return null
        return try {
            Codec.decode(f.readText())
        } catch (t: Throwable) {
            // never throw the person's data away: keep the unreadable file next to the new one
            Log.e(TAG, "Couldn't read $FILE", t)
            runCatching { f.copyTo(File(app.filesDir, "habits-unreadable-${System.currentTimeMillis()}.json"), overwrite = true) }
            null
        }
    }

    /** Writes to a temporary file first and then swaps it in, so a crash mid-write never leaves half a file. */
    private fun writeFile(d: AppData) {
        val tmp = File(app.filesDir, "$FILE.tmp")
        tmp.writeText(Codec.encode(d))
        if (!tmp.renameTo(file())) {
            tmp.copyTo(file(), overwrite = true)
            tmp.delete()
        }
    }

    /** Applies [change] and saves. Returns the new data. */
    suspend fun update(change: (AppData) -> AppData): AppData {
        var before = AppData()
        var changed = false
        val next = lock.withLock {
            if (!_ready.value) _data.value = readFile() ?: AppData()
            _ready.value = true
            val old = _data.value
            val n = change(old)
            if (n !== old) {
                changed = true
                before = old
                _data.value = n
                runCatching { writeFile(n) }.onFailure { Log.e(TAG, "Save failed", it) }
            }
            n
        }
        if (!changed) return next
        // habit stacking: finishing one habit can remind about the next one right away
        runCatching { Reminders.checkStacks(app, before, next) }
        afterChange()
        return next
    }

    /** Fire-and-forget version for button taps. */
    fun launch(change: (AppData) -> AppData) {
        scope.launch { update(change) }
    }

    /** Replaces everything (restoring a backup). */
    suspend fun replaceAll(d: AppData) = update { d }

    private fun afterChange() {
        sideEffects?.cancel()
        sideEffects = scope.launch {
            delay(700)
            val d = _data.value
            runCatching { Widgets.refreshAll(app) }
            runCatching { WearSync.publish(app, d) }
            runCatching { Reminders.scheduleAll(app, d) }
            runCatching { DriveBackup.markDirty(app) }
            runCatching { Health.pushWater(app) }
        }
    }
}
