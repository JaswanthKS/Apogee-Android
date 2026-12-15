package app.apogeehabits.android.wear

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import app.apogeehabits.core.WearCodec
import app.apogeehabits.core.WearSnapshot
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await

/**
 * The watch's copy of today's list. It comes from the phone over the Wear Data Layer, and is kept
 * on the watch too, so the app and the watch-face complication show something right away.
 */
object WatchData {
    const val PATH_TODAY = "/habits/today"
    const val PATH_TAP = "/habits/tap"
    const val PATH_ADD = "/habits/add"
    const val PATH_REFRESH = "/habits/refresh"
    private const val PREFS = "watch"

    private val _snap = MutableStateFlow<WearSnapshot?>(null)
    val snap: StateFlow<WearSnapshot?> = _snap

    fun load(context: Context) {
        if (_snap.value != null) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("json", null)?.let { _snap.value = WearCodec.decode(it) }
    }

    fun store(context: Context, json: String) {
        val s = WearCodec.decode(json) ?: return
        _snap.value = s
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("json", json).apply()
        runCatching {
            ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, HabitsComplicationService::class.java)).requestUpdateAll()
        }
    }

    /** Shows a tap right away; the phone's answer replaces it a moment later. */
    fun optimistic(id: String, add: Boolean) {
        val s = _snap.value ?: return
        _snap.value = s.copy(items = s.items.map { i ->
            if (i.id != id) i
            else if (add) {
                val v = i.value + i.step
                i.copy(value = v, progress = if (i.target > 0) v / i.target else 1.0, done = i.done || (i.target > 0 && v >= i.target))
            } else i.copy(done = !i.done, progress = if (i.done) 0.0 else 1.0)
        }).let { n -> n.copy(done = n.items.count { it.done }) }
    }

    /** Reads the latest list the phone published (used when the app opens). */
    suspend fun fetch(context: Context) {
        runCatching {
            val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(PATH_TODAY).build()
            val items = Wearable.getDataClient(context).getDataItems(uri).await()
            try {
                items.forEach { item -> DataMapItem.fromDataItem(item).dataMap.getString("json")?.let { store(context, it) } }
            } finally {
                items.release()
            }
        }
    }

    /** Sends a tap (or a refresh request) to every connected phone. */
    suspend fun send(context: Context, path: String, id: String = ""): Boolean = runCatching {
        val nodes = Wearable.getNodeClient(context).connectedNodes.await()
        nodes.forEach { n -> Wearable.getMessageClient(context).sendMessage(n.id, path, id.toByteArray(Charsets.UTF_8)).await() }
        nodes.isNotEmpty()
    }.getOrDefault(false)

    fun handle(context: Context, events: DataEventBuffer) {
        events.forEach { e ->
            if (e.type == DataEvent.TYPE_CHANGED && e.dataItem.uri.path == PATH_TODAY) {
                DataMapItem.fromDataItem(e.dataItem).dataMap.getString("json")?.let { store(context, it) }
            }
        }
    }
}

/** New lists from the phone, even while the app is closed. */
class WatchDataService : WearableListenerService() {
    override fun onDataChanged(dataEvents: DataEventBuffer) {
        WatchData.handle(applicationContext, dataEvents)
    }
}
