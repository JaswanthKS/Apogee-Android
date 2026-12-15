package app.apogeehabits.android.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import app.apogeehabits.core.HabitKind
import app.apogeehabits.core.WearItem
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Today's habits on the Pixel Watch: tap to tick one off (or +1 for amounts). */
class WearActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WatchData.load(this)
        setContent { MaterialTheme { TodayList() } }
    }
}

@Composable
private fun TodayList() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap by WatchData.snap.collectAsStateWithLifecycle()
    val state = rememberScalingLazyListState()

    // get the newest list now, ask the phone to send a fresh one, and listen for changes while open
    LaunchedEffect(Unit) {
        WatchData.fetch(context)
        WatchData.send(context, WatchData.PATH_REFRESH)
    }
    DisposableEffect(Unit) {
        val client = Wearable.getDataClient(context)
        val listener = DataClient.OnDataChangedListener { events -> WatchData.handle(context, events) }
        client.addListener(listener)
        onDispose { client.removeListener(listener) }
    }

    val s = snap
    val stale = s != null && s.date != LocalDate.now()
    Box(Modifier.fillMaxSize()) {
        ScalingLazyColumn(Modifier.fillMaxSize(), state = state) {
            item {
                ListHeader {
                    Text(
                        when {
                            s == null -> "Apogee"
                            stale -> "Updating…"
                            s.total == 0 -> "Today"
                            else -> "Today · ${s.done}/${s.total}"
                        },
                    )
                }
            }
            if (s == null) item {
                Text(
                    "Open Apogee on your phone to see your list here.",
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp), textAlign = TextAlign.Center,
                )
            } else if (s.items.isEmpty()) item {
                Text("Nothing due today.", Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            } else items(s.items, key = { it.id }) { item ->
                HabitButton(item) {
                    val add = item.kind == HabitKind.AMOUNT
                    WatchData.optimistic(item.id, add)
                    scope.launch { WatchData.send(context, if (add) WatchData.PATH_ADD else WatchData.PATH_TAP, item.id) }
                }
            }
        }
        TimeText()
    }
}

@Composable
private fun HabitButton(item: WearItem, onTap: () -> Unit) {
    val color = Color(item.color.toInt()).let { androidx.compose.ui.graphics.lerp(it, Color.White, 0.3f) }
    Button(
        onClick = { if (item.kind != HabitKind.QUIT) onTap() },
        modifier = Modifier.fillMaxWidth(),
        colors = if (item.done) ButtonDefaults.buttonColors(
            containerColor = color.copy(alpha = 0.35f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            secondaryContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ) else ButtonDefaults.filledTonalButtonColors(),
        icon = { Mark(item, color) },
        secondaryLabel = if (item.subtitle.isNotBlank()) ({ Text(item.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }) else null,
    ) {
        Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A ring that fills as the habit is done, with a check (or + for amounts) inside. */
@Composable
private fun Mark(item: WearItem, color: Color) {
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(28.dp)) {
            val sw = 3.dp.toPx()
            val d = size.minDimension - sw
            val tl = Offset(sw / 2, sw / 2)
            drawArc(color.copy(alpha = 0.3f), 0f, 360f, false, tl, Size(d, d), style = Stroke(sw))
            val f = if (item.done) 1f else item.progress.toFloat().coerceIn(0f, 1f)
            if (f > 0f) drawArc(color, -90f, 360f * f, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
            val s = size.minDimension
            if (item.done) {
                val p = Path().apply { moveTo(s * 0.3f, s * 0.52f); lineTo(s * 0.45f, s * 0.67f); lineTo(s * 0.72f, s * 0.36f) }
                drawPath(p, color, style = Stroke(sw, cap = StrokeCap.Round))
            } else if (item.kind == HabitKind.AMOUNT) {
                drawLine(color, Offset(s * 0.5f, s * 0.32f), Offset(s * 0.5f, s * 0.68f), sw, StrokeCap.Round)
                drawLine(color, Offset(s * 0.32f, s * 0.5f), Offset(s * 0.68f, s * 0.5f), sw, StrokeCap.Round)
            }
        }
    }
}
