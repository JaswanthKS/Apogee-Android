package app.apogeehabits.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.apogeehabits.android.AppViewModel
import app.apogeehabits.android.Route
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.core.DayState
import app.apogeehabits.core.Format
import app.apogeehabits.core.HabitMath
import app.apogeehabits.core.Insights
import java.time.YearMonth

private val insightIcons = mapOf(
    "trend_up" to "M3 17l6-6 4 4 8-8 M15 7h6v6", "trend_down" to "M3 7l6 6 4-4 8 8 M15 17h6v-6",
    "star" to "M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8-5.2-2.7-5.2 2.7 1-5.8-4.3-4.1 5.9-.9z",
    "lightbulb" to "M9 18h6 M10 21h4 M12 3a6 6 0 0 0-4 10.5c.8.8 1 1.5 1 2.5h6c0-1 .2-1.7 1-2.5A6 6 0 0 0 12 3z",
    "calendar" to Icons24.CALENDAR, "flame" to Icons24.FLAME, "shield" to Icons24.SHIELD, "sun" to Icons24.SUN,
    "trophy" to Icons24.TROPHY, "check" to Icons24.CHECK,
)

@Composable
fun InsightsScreen(vm: AppViewModel) {
    val data by vm.data.collectAsStateWithLifecycle()
    val today = rememberToday()
    val zone = vm.zone
    val ws = Prefs.weekStart
    var mode by remember { mutableIntStateOf(0) } // 0 week, 1 month
    var back by remember { mutableIntStateOf(0) } // how many periods back
    val (from, to) = remember(mode, back, today, ws) {
        if (mode == 0) HabitMath.weekStart(today, ws).minusWeeks(back.toLong()).let { it to it.plusDays(6) }
        else YearMonth.from(today).minusMonths(back.toLong()).let { it.atDay(1) to it.atEndOfMonth() }
    }
    val report = remember(data, from, to, today) { Insights.report(data, from, to, today, ws, zone) }
    val cards = remember(data, today) { Insights.cards(data, today, ws, zone) }
    val weekdays = remember(data, today) { Insights.weekdayRates(data, today, ws, zone) }
    val weeks = 26
    val dates = remember(today, ws) { gridDates(today, weeks, ws) }
    val overall = remember(data, today) {
        dates.map { d ->
            val s = HabitMath.daySummary(data, d, today, ws, zone)
            Cell(d, s.fraction.toFloat(), when {
                d.isAfter(today) -> DayState.FUTURE
                s.total == 0 -> DayState.NOT_DUE
                s.done == s.total -> DayState.DONE
                s.done > 0 -> DayState.PARTIAL
                else -> DayState.MISSED
            })
        }
    }
    val color = MaterialTheme.colorScheme.primary

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.padding(top = 12.dp)) {
            Text("How it's going", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PageTitle("Insights")
        }
        if (data.activeHabits.isEmpty()) {
            EmptyState(Icons24.BARS, "Nothing to show yet", "Track a few habits for a week and your patterns show up here.")
            BottomSpace()
            return@Column
        }
        ConnectedButtonGroup(listOf("Week", "Month"), mode, { mode = it; back = 0 })
        HeroCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton("M15 6l-6 6 6 6", "Earlier", { back++ })
                Text(
                    if (back == 0) (if (mode == 0) "This week" else "This month")
                    else if (mode == 0) "${Format.date(from, today)} – ${Format.date(to, today)}" else monthName(YearMonth.from(from)),
                    Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                )
                RoundIconButton(Icons24.CHEVRON, "Later", { if (back > 0) back-- })
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${report.rate.percent}%", fontSize = 56.sp, fontWeight = FontWeight.Black, style = Tnum)
                Spacer(Modifier.width(10.dp))
                val diff = report.rate.percent - report.previous.percent
                if (report.previous.total > 0) Text(
                    (if (diff >= 0) "▲ $diff" else "▼ ${-diff}") + " vs before", Modifier.padding(bottom = 12.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            Text("${report.rate.done} of ${report.rate.total} habit check-ins", fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))
            WavyProgress(report.rate.fraction.toFloat(), color, MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f))
            Spacer(Modifier.height(10.dp))
            Text(
                "${report.perfectDays} perfect ${if (report.perfectDays == 1) "day" else "days"} · ${report.tasksDone} ${if (report.tasksDone == 1) "task" else "tasks"} done",
                fontSize = 14.sp,
            )
        }
        AppCard {
            BlockTitle("Day by day")
            Spacer(Modifier.height(12.dp))
            val values = report.days.map { it.second.fraction.toFloat() }
            if (mode == 0) Bars(values, report.days.map { Format.dayNarrow(it.first.dayOfWeek) }, color, highlight = report.days.indexOfFirst { it.first == today })
            else Bars(values, report.days.map { if (it.first.dayOfMonth == 1 || it.first.dayOfMonth % 7 == 0) "${it.first.dayOfMonth}" else "" }, color, height = 90.dp, showPercent = false)
        }
        if (back == 0) cards.forEach { c ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cardColor()).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                SettingIcon(insightIcons[c.icon] ?: Icons24.SPARK, MaterialTheme.colorScheme.tertiary, CookieShape, 44.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(c.title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(c.body, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        AppCard {
            BlockTitle("By habit")
            Spacer(Modifier.height(6.dp))
            report.habits.filter { !it.habit.isQuit }.sortedByDescending { it.rate.fraction }.forEach { r ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { vm.open(Route.HabitPage(r.habit.id)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    HabitBadge(r.habit, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.habit.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        WavyProgress(r.rate.fraction.toFloat(), habitColor(r.habit), habitColor(r.habit).copy(alpha = 0.15f), height = 10.dp, stroke = 4.dp, amplitude = 1.5.dp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text("${r.rate.percent}%", Modifier.width(44.dp), textAlign = TextAlign.End, fontSize = 15.sp, fontWeight = FontWeight.Bold, style = Tnum)
                }
            }
        }
        AppCard {
            BlockTitle("Your week, on average")
            Text("Last 8 weeks", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            val order = Format.orderedDays(ws)
            val vals = order.map { weekdays.getValue(it).fraction.toFloat() }
            Bars(vals, order.map { Format.dayNarrow(it) }, color, highlight = vals.indices.maxByOrNull { vals[it] } ?: -1)
        }
        AppCard {
            BlockTitle("Last 6 months")
            Text("Darker = more of the day's habits done", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            DayGrid(overall, weeks, color, today, gap = 2.5.dp, onTap = { d -> vm.day = d; vm.tab = app.apogeehabits.android.Tab.TODAY })
        }
        BottomSpace()
    }
}
