package app.apogeehabits.android.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.apogeehabits.android.MainActivity
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.android.data.Reminders
import app.apogeehabits.android.data.Store
import app.apogeehabits.android.ui.Appearance
import app.apogeehabits.core.Actions
import app.apogeehabits.core.AppData
import app.apogeehabits.core.HabitKind
import app.apogeehabits.core.HabitMath
import app.apogeehabits.core.WearItem
import app.apogeehabits.core.WearSnapshot
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** All four home-screen widgets. They read today's list from [WearSnapshot] (also meant for a future watch app). */
object Widgets {
    suspend fun refreshAll(context: Context) {
        TodayWidget().updateAll(context)
        HabitWidget().updateAll(context)
        GridWidget().updateAll(context)
        WeekWidget().updateAll(context)
    }

    fun refreshSoon(context: Context) {
        Store.scope.launch { runCatching { refreshAll(context.applicationContext) } }
    }

    suspend fun snapshot(context: Context): Pair<AppData, WearSnapshot> {
        Prefs.load(context)
        Store.awaitReady(context)
        val d = Store.data.value
        return d to WearSnapshot.build(d, LocalDate.now(), Prefs.weekStart, ZoneId.systemDefault(), System.currentTimeMillis())
    }

    fun openApp(context: Context, habit: String? = null): Intent =
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .apply { if (habit != null) putExtra(Reminders.EXTRA_OPEN_HABIT, habit) }
}

internal val KeyHabit = ActionParameters.Key<String>("habit")

/** Tap on a habit in a widget: done / not done, or +1 for amounts. */
class LogFromWidget : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[KeyHabit] ?: return
        Store.awaitReady(context)
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        Store.update { d ->
            val h = d.habit(id) ?: return@update d
            when (h.kind) {
                HabitKind.QUIT -> d
                HabitKind.CHECKLIST -> if (h.checklist.isEmpty()) Actions.tap(d, h, today, now) else {
                    val done = HabitMath.isComplete(h, d.entry(h.id, today))
                    h.checklist.fold(d) { acc, s ->
                        val on = s.id in (acc.entry(h.id, today)?.checked ?: emptySet())
                        if (on == !done) acc else Actions.toggleStep(acc, h, today, s.id, now)
                    }
                }
                else -> Actions.tap(d, h, today, now)
            }
        }
        Widgets.refreshAll(context)
    }
}

private fun c(color: Long) = ColorProvider(Color(color.toInt()))

@Composable
private fun CheckCircle(item: WearItem, size: Int = 30) {
    val color = Color(item.color.toInt())
    val mod = GlanceModifier.size(size.dp).cornerRadius((size / 2).dp)
    val tap = if (item.kind == HabitKind.QUIT || item.measured) GlanceModifier else GlanceModifier.clickable(actionRunCallback<LogFromWidget>(actionParametersOf(KeyHabit to item.id)))
    Box(mod.background(if (item.done) ColorProvider(color) else ColorProvider(color.copy(alpha = 0.18f))).then(tap), contentAlignment = Alignment.Center) {
        Text(
            when {
                item.done -> "✓"
                item.kind == HabitKind.AMOUNT -> if (item.measured) "" else "+"
                item.kind == HabitKind.QUIT -> "${item.quitDays}"
                else -> ""
            },
            style = TextStyle(color = if (item.done) ColorProvider(Color.White) else ColorProvider(color), fontSize = 15.sp, fontWeight = FontWeight.Bold),
        )
    }
}

// ---------------- Today's list ----------------

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (_, snap) = Widgets.snapshot(context)
        provideContent { GlanceTheme { TodayContent(context, snap) } }
    }

    @Composable
    private fun TodayContent(context: Context, s: WearSnapshot) {
        Column(
            GlanceModifier.fillMaxSize().appWidgetBackground().background(GlanceTheme.colors.widgetBackground).cornerRadius(24.dp).padding(14.dp),
        ) {
            Row(GlanceModifier.fillMaxWidth().clickable(actionStartActivity(Widgets.openApp(context))), verticalAlignment = Alignment.CenterVertically) {
                Text("Today", style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.defaultWeight())
                Text(
                    if (s.total == 0) "" else "${s.done}/${s.total}" + if (s.tasksLeft > 0) " · ${s.tasksLeft} tasks" else "",
                    style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                )
            }
            Spacer(GlanceModifier.height(8.dp))
            if (s.items.isEmpty()) {
                Text("Nothing due today. Tap to add a habit.", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
                    modifier = GlanceModifier.clickable(actionStartActivity(Widgets.openApp(context))))
            } else LazyColumn {
                items(s.items, itemId = { it.id.hashCode().toLong() }) { item ->
                    Row(GlanceModifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        CheckCircle(item)
                        Spacer(GlanceModifier.width(10.dp))
                        Column(GlanceModifier.defaultWeight().clickable(actionStartActivity(Widgets.openApp(context, item.id)))) {
                            Text(item.name, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium))
                            if (item.subtitle.isNotBlank()) Text(item.subtitle, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                        }
                    }
                }
            }
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

// ---------------- One habit ----------------

class HabitWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (d, snap) = Widgets.snapshot(context)
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val h = d.habit(Prefs.widgetHabit)?.takeIf { !it.archived } ?: d.activeHabits.firstOrNull()
        val item = h?.let { x -> snap.items.firstOrNull { it.id == x.id } }
        val streak = h?.let { HabitMath.streak(it, d.entriesOf(it.id), d.slips, today, Prefs.weekStart, zone) }
        provideContent {
            GlanceTheme {
                Column(
                    GlanceModifier.fillMaxSize().appWidgetBackground().background(GlanceTheme.colors.widgetBackground).cornerRadius(24.dp).padding(14.dp)
                        .clickable(actionStartActivity(Widgets.openApp(context, h?.id))),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (h == null) {
                        Text("Add a habit in the app", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
                    } else {
                        Text(h.name, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
                            Text(
                                if (h.isQuit) "${item?.quitDays ?: 0}" else "${streak?.current ?: 0}",
                                style = TextStyle(color = c(h.color), fontSize = 40.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.defaultWeight(),
                            )
                            if (item != null && !h.isQuit) CheckCircle(item, 40)
                        }
                        Text(
                            if (h.isQuit) "days clean" else (streak?.unit?.many ?: "days") + " streak",
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                        )
                    }
                }
            }
        }
    }
}

class HabitWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitWidget()
}

// ---------------- Grid of the last weeks ----------------

class GridWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (d, _) = Widgets.snapshot(context)
        val accent = Appearance.widgetAccent(context)
        provideContent {
            GlanceTheme {
                val size = LocalSize.current
                val weeks = ((size.width.value - 28) / ((size.height.value - 56) / 7f)).toInt().coerceIn(6, 26)
                Column(
                    GlanceModifier.fillMaxSize().appWidgetBackground().background(GlanceTheme.colors.widgetBackground).cornerRadius(24.dp).padding(14.dp)
                        .clickable(actionStartActivity(Widgets.openApp(context))),
                ) {
                    Text("Last $weeks weeks", style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold))
                    Spacer(GlanceModifier.height(8.dp))
                    Image(ImageProvider(gridBitmap(d, weeks, accent)), contentDescription = "Habit grid", modifier = GlanceModifier.fillMaxWidth().defaultWeight())
                }
            }
        }
    }

    private fun gridBitmap(d: AppData, weeks: Int, accent: Color): Bitmap {
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val cell = 28f
        val gap = 7f
        val w = (weeks * (cell + gap) - gap).toInt()
        val h = (7 * (cell + gap) - gap).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val first = HabitMath.weekStart(today, Prefs.weekStart).minusWeeks((weeks - 1).toLong())
        for (i in 0 until weeks * 7) {
            val day = first.plusDays(i.toLong())
            if (day.isAfter(today)) continue
            val s = HabitMath.daySummary(d, day, today, Prefs.weekStart, zone)
            val f = s.fraction.toFloat()
            p.color = if (s.total == 0 || f == 0f) accent.copy(alpha = 0.14f).toArgb() else accent.copy(alpha = 0.3f + 0.7f * f).toArgb()
            val x = (i / 7) * (cell + gap)
            val y = (i % 7) * (cell + gap)
            cv.drawRoundRect(RectF(x, y, x + cell, y + cell), 8f, 8f, p)
        }
        return bmp
    }
}

class GridWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GridWidget()
}

// ---------------- This week ----------------

class WeekWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (d, _) = Widgets.snapshot(context)
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val start = HabitMath.weekStart(today, Prefs.weekStart)
        val days = (0 until 7).map { start.plusDays(it.toLong()) }
        val sums = days.map { if (it.isAfter(today)) null else HabitMath.daySummary(d, it, today, Prefs.weekStart, zone) }
        val accent = Appearance.widgetAccent(context)
        provideContent {
            GlanceTheme {
                val barMax = (LocalSize.current.height.value - 74).coerceAtLeast(20f)
                Column(
                    GlanceModifier.fillMaxSize().appWidgetBackground().background(GlanceTheme.colors.widgetBackground).cornerRadius(24.dp).padding(14.dp)
                        .clickable(actionStartActivity(Widgets.openApp(context))),
                ) {
                    val total = sums.filterNotNull().fold(0 to 0) { a, r -> (a.first + r.done) to (a.second + r.total) }
                    Text(
                        "This week · " + if (total.second == 0) "—" else "${total.first * 100 / total.second}%",
                        style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    )
                    Spacer(GlanceModifier.height(8.dp))
                    Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.Bottom) {
                        days.forEachIndexed { i, day ->
                            val f = sums[i]?.fraction?.toFloat() ?: 0f
                            Column(GlanceModifier.defaultWeight().fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.Bottom) {
                                Box(
                                    GlanceModifier.width(14.dp).height((barMax * f.coerceAtLeast(0.06f)).dp).cornerRadius(7.dp)
                                        .background(ColorProvider(if (day == today) accent else accent.copy(alpha = if (sums[i] == null) 0.15f else 0.55f))),
                                ) {}
                                Spacer(GlanceModifier.height(4.dp))
                                Text(
                                    app.apogeehabits.core.Format.dayNarrow(day.dayOfWeek),
                                    style = TextStyle(color = if (day == today) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

class WeekWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeekWidget()
}
