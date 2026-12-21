package app.apogeehabits.android.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.core.DayItem
import app.apogeehabits.core.DayState
import app.apogeehabits.core.Format
import app.apogeehabits.core.Goal
import app.apogeehabits.core.HabitKind
import app.apogeehabits.core.Repeat
import app.apogeehabits.core.Streak

/** A short "tick" on the phone when something is done (if haptics are on). */
@Composable
fun rememberTick(): () -> Unit {
    val view = LocalView.current
    return remember(view) {
        {
            if (Prefs.haptics) view.performHapticFeedback(
                if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
            )
        }
    }
}

/** What to show under a habit's name on a day's list. */
fun subtitle(item: DayItem, streak: Streak?, quitLine: String?, currency: String): String {
    val h = item.habit
    val e = item.entry
    if (item.state == DayState.SKIPPED) return "Skipped" + (e?.note?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
    val base = when {
        h.isQuit -> quitLine ?: "Stay clean today"
        h.schedule.isPeriodic -> "${item.periodDone} of ${item.periodQuota} this ${if (h.schedule.repeat == Repeat.PER_MONTH) "month" else "week"}" +
            if (h.kind == HabitKind.AMOUNT) " · ${Format.number(e?.value ?: 0.0)} / ${Format.withUnit(h.target, h.unit)} today" else ""
        h.kind == HabitKind.AMOUNT && h.goal == Goal.AT_MOST -> "${Format.number(e?.value ?: 0.0)} of max ${Format.withUnit(h.target, h.unit)}"
        h.kind == HabitKind.AMOUNT -> "${Format.number(e?.value ?: 0.0)} / ${Format.withUnit(h.target, h.unit)}"
        h.kind == HabitKind.CHECKLIST && h.checklist.isNotEmpty() -> "${h.checklist.count { it.id in (e?.checked ?: emptySet()) }} of ${h.checklist.size} steps"
        h.description.isNotBlank() -> h.description
        else -> Format.schedule(h.schedule, Prefs.weekStart)
    }
    return base
}

/**
 * One habit on a day's list. Tap the row to open it, long-press to edit that day,
 * and use the button on the right to log it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HabitRow(
    item: DayItem,
    streak: Streak?,
    quitLine: String?,
    shape: Shape,
    onLog: () -> Unit,
    onMinus: () -> Unit,
    onToggleStep: (String) -> Unit,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
) {
    val h = item.habit
    val color = habitColor(h)
    val tick = rememberTick()
    var expanded by remember(h.id) { mutableStateOf(false) }
    val skipped = item.state == DayState.SKIPPED
    val checklist = h.kind == HabitKind.CHECKLIST && h.checklist.isNotEmpty()
    Column(
        Modifier.fillMaxWidth().clip(shape).background(cardColor())
            .combinedClickable(onClick = onOpen, onLongClick = { tick(); onLongPress() }),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HabitBadge(h, 46.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    h.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (skipped) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (streak != null && streak.current >= 2 && !h.isQuit) {
                        PathIcon(Icons24.FLAME, MaterialTheme.colorScheme.tertiary, 14.dp, 2f)
                        Text("${streak.current}", Modifier.padding(start = 2.dp, end = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
                    }
                    Text(
                        subtitle(item, streak, quitLine, Prefs.currency), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (h.kind == HabitKind.AMOUNT && h.goal == Goal.AT_MOST && !item.done) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (h.isAuto) Text(
                    "Auto · Health Connect", Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 8.dp, vertical = 2.dp),
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                h.isQuit -> Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    PathIcon(Icons24.CHEVRON, MaterialTheme.colorScheme.onSurfaceVariant, 20.dp, 2f)
                }
                h.kind == HabitKind.AMOUNT -> AmountButtons(item, color, onAdd = { tick(); onLog() }, onMinus = onMinus)
                checklist && !item.done -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { expanded = !expanded },
                        contentAlignment = Alignment.Center,
                    ) { PathIcon(if (expanded) "M6 15l6-6 6 6" else "M6 9l6 6 6-6", MaterialTheme.colorScheme.onSurfaceVariant, 20.dp, 2f) }
                    CheckButton(item.done, color, skipped) { tick(); onLog() }
                }
                else -> CheckButton(item.done, color, skipped) { tick(); onLog() }
            }
        }
        if (checklist) AnimatedVisibility(visible = expanded && !item.done) {
            Column(Modifier.padding(start = 70.dp, end = 16.dp, bottom = 10.dp)) {
                h.checklist.forEach { s ->
                    val on = s.id in (item.entry?.checked ?: emptySet())
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Checkbox) { tick(); onToggleStep(s.id) }.padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(22.dp).clip(RoundedCornerShape(7.dp))
                                .background(if (on) color else Color.Transparent)
                                .border(2.dp, if (on) color else MaterialTheme.colorScheme.outline, RoundedCornerShape(7.dp)),
                            contentAlignment = Alignment.Center,
                        ) { if (on) PathIcon(Icons24.CHECK, onColorOf(color), 14.dp, 3f) }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            s.text, fontSize = 15.sp, textDecoration = if (on) TextDecoration.LineThrough else null,
                            color = if (on) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

fun onColorOf(c: Color): Color = if (c.luminance() > 0.5f) Color(0xFF111111) else Color.White

/** The square check button: fills with the habit's color, with a little bounce, when done. */
@Composable
fun CheckButton(done: Boolean, color: Color, dim: Boolean = false, onClick: () -> Unit) {
    val bg by animateColorAsState(if (done) color else Color.Transparent, label = "check")
    val pop by animateFloatAsState(if (done) 1f else 0.92f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium), label = "pop")
    val border = if (done) color else MaterialTheme.colorScheme.outline.copy(alpha = if (dim) 0.4f else 1f)
    Box(
        Modifier.size(48.dp).scale(pop).clip(RoundedCornerShape(16.dp)).background(bg)
            .border(2.dp, border, RoundedCornerShape(16.dp)).clickable(role = Role.Checkbox, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        PathIcon(Icons24.CHECK, if (done) onColorOf(color) else MaterialTheme.colorScheme.outline, 24.dp, 2.6f)
    }
}

/** − and + for amount habits, with a ring showing how far along today is. Measured habits (steps, sleep) only show the ring. */
@Composable
fun AmountButtons(item: DayItem, color: Color, onAdd: () -> Unit, onMinus: () -> Unit) {
    val h = item.habit
    val value = item.entry?.value ?: 0.0
    val over = h.goal == Goal.AT_MOST && !item.done
    val ringColor = if (over) MaterialTheme.colorScheme.error else color
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (value > 0 && !h.isAuto) Box(
            Modifier.size(40.dp).clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                .clickable(role = Role.Button, onClick = onMinus),
            contentAlignment = Alignment.Center,
        ) { PathIcon(Icons24.MINUS, MaterialTheme.colorScheme.onSurface, 18.dp, 2.2f) }
        Spacer(Modifier.width(6.dp))
        ProgressRing(
            fraction = item.progress.toFloat().coerceIn(0f, 1f), color = ringColor,
            trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
            modifier = Modifier.size(52.dp), stroke = 4.dp,
        ) {
            val full = item.done && h.goal == Goal.AT_LEAST
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(if (full) color else lerp(cardColor(), color, 0.14f))
                    .let { if (h.isMeasured) it else it.clickable(role = Role.Button, onClick = onAdd) },
                contentAlignment = Alignment.Center,
            ) {
                if (full) PathIcon(Icons24.CHECK, onColorOf(color), 20.dp, 2.6f)
                else if (h.isMeasured) Text("${(item.progress * 100).toInt().coerceIn(0, 999)}%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ringColor, maxLines = 1)
                else PathIcon(Icons24.PLUS, color, 20.dp, 2.4f)
            }
        }
    }
}

/** Rows of a section sit 3 dp apart, with big rounded ends (Material 3 Expressive). */
@Composable
fun Segmented(count: Int, row: @Composable (index: Int, shape: Shape) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
        for (i in 0 until count) row(i, groupShape(i, count))
    }
}
