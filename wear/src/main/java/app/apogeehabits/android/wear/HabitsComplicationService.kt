package app.apogeehabits.android.wear

import android.app.PendingIntent
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import java.time.LocalDate

/** "3/5" on the watch face: today's habits done, with a ring where the face supports one. */
class HabitsComplicationService : SuspendingComplicationDataSourceService() {

    private fun text(s: String) = PlainComplicationText.Builder(s).build()

    private fun build(type: ComplicationType, done: Int, total: Int): ComplicationData? {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, WearActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val label = "$done/$total"
        val description = text("$done of $total habits done today")
        return when (type) {
            ComplicationType.RANGED_VALUE ->
                RangedValueComplicationData.Builder(done.toFloat(), 0f, total.coerceAtLeast(1).toFloat(), description)
                    .setText(text(label)).setTitle(text("Habits")).setTapAction(open).build()
            ComplicationType.SHORT_TEXT ->
                ShortTextComplicationData.Builder(text(label), description).setTitle(text("Habits")).setTapAction(open).build()
            else -> null
        }
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = build(type, 3, 5)

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        WatchData.load(this)
        val s = WatchData.snap.value
        // an old list from yesterday shows as nothing done yet today
        val fresh = s != null && s.date == LocalDate.now()
        return build(request.complicationType, if (fresh) s!!.done else 0, if (fresh) s!!.total else (s?.total ?: 0))
    }
}
