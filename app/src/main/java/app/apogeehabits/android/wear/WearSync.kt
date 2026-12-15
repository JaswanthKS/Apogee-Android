package app.apogeehabits.android.wear

import android.content.Context
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.android.data.Store
import app.apogeehabits.core.Actions
import app.apogeehabits.core.AppData
import app.apogeehabits.core.HabitKind
import app.apogeehabits.core.HabitMath
import app.apogeehabits.core.WearCodec
import app.apogeehabits.core.WearSnapshot
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.ZoneId

/**
 * Keeps the Pixel Watch app in step: the phone publishes today's list as a Data Layer item,
 * and the watch sends small messages back when a habit is tapped there.
 * (Both apps must share the package name and be signed with the same key.)
 */
object WearSync {
    const val PATH_TODAY = "/habits/today"
    const val PATH_TAP = "/habits/tap"
    const val PATH_ADD = "/habits/add"
    const val PATH_REFRESH = "/habits/refresh"
    private var last: String? = null

    suspend fun publish(context: Context, d: AppData, force: Boolean = false) {
        Prefs.load(context)
        val today = LocalDate.now()
        val snap = WearSnapshot.build(d, today, Prefs.weekStart, ZoneId.systemDefault(), System.currentTimeMillis())
        val json = WearCodec.encode(snap)
        if (!force && json == last) return
        val req = PutDataMapRequest.create(PATH_TODAY).apply {
            dataMap.putString("json", json)
            // a new value every time, so the watch hears about it even when the list looks the same
            dataMap.putLong("at", System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()
        runCatching { Wearable.getDataClient(context).putDataItem(req).await() }.onSuccess { last = json }
    }

    /** Is a watch with the app connected? (For the Settings page.) */
    suspend fun connectedWatches(context: Context): List<String> = runCatching {
        Wearable.getCapabilityClient(context)
            .getCapability("habits_watch_app", com.google.android.gms.wearable.CapabilityClient.FILTER_REACHABLE).await()
            .nodes.map { it.displayName }
    }.getOrDefault(emptyList())
}

/** Taps from the watch. */
class PhoneWearService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val c = applicationContext
        val id = String(event.data, Charsets.UTF_8)
        runBlocking {
            Prefs.load(c)
            Store.awaitReady(c)
            val today = LocalDate.now()
            val now = System.currentTimeMillis()
            when (event.path) {
                WearSync.PATH_TAP -> Store.update { d ->
                    val h = d.habit(id) ?: return@update d
                    when (h.kind) {
                        HabitKind.CHECKLIST -> {
                            // from the watch, a checklist is ticked (or unticked) as a whole
                            val done = HabitMath.isComplete(h, d.entry(h.id, today))
                            if (h.checklist.isEmpty()) Actions.tap(d, h, today, now)
                            else h.checklist.fold(d) { acc, s ->
                                val ticked = s.id in (acc.entry(h.id, today)?.checked ?: emptySet())
                                if (ticked == !done) acc else Actions.toggleStep(acc, h, today, s.id, now)
                            }
                        }
                        HabitKind.QUIT -> d
                        else -> Actions.tap(d, h, today, now)
                    }
                }
                WearSync.PATH_ADD -> Store.update { d -> d.habit(id)?.let { Actions.addAmount(d, it, today, it.step, now) } ?: d }
                WearSync.PATH_REFRESH -> Unit
            }
            WearSync.publish(c, Store.data.value, force = true)
        }
    }
}
