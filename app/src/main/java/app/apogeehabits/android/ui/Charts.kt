package app.apogeehabits.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.apogeehabits.core.DayState
import app.apogeehabits.core.Format
import app.apogeehabits.core.HabitMath
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** How strongly a day is filled in (0..1), and whether it was skipped or paused. */
data class Cell(val date: LocalDate, val level: Float, val state: DayState)

/** Colors for a day's square: done = the full color, partial = lighter, skipped/paused = outlined. */
@Composable
fun cellColor(c: Cell, color: Color, track: Color): Color = when (c.state) {
    DayState.DONE -> color
    DayState.PARTIAL, DayState.OPEN -> if (c.level > 0f) color.copy(alpha = 0.25f + 0.5f * c.level.coerceIn(0f, 1f)) else track
    DayState.MISSED -> track
    DayState.SKIPPED, DayState.PAUSED -> track.copy(alpha = track.alpha * 0.55f)
    DayState.NOT_DUE -> track.copy(alpha = track.alpha * 0.45f)
    // before the habit began: very faint, so a new habit still shows a whole grid
    DayState.BEFORE_START -> track.copy(alpha = track.alpha * 0.4f)
    DayState.FUTURE -> Color.Transparent
}

/**
 * A contribution-style grid: one column per week (oldest left), one square per day.
 * [cells] must cover [weeks] whole weeks, starting on [weekStart]. Tap a square to edit that day.
 */
@Composable
fun DayGrid(
    cells: List<Cell>, weeks: Int, color: Color, today: LocalDate, modifier: Modifier = Modifier,
    gap: Dp = 3.dp, onTap: ((LocalDate) -> Unit)? = null,
) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDarkAppearance()) 0.10f else 0.07f)
    val colors = cells.map { cellColor(it, color, track) }
    val ring = MaterialTheme.colorScheme.onSurface
    val skipMark = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(
        modifier.fillMaxWidth().aspectRatio(weeks / 7f).let { m ->
            if (onTap == null) m else m.pointerInput(cells) {
                detectTapGestures { o ->
                    val gp = gap.toPx()
                    val cw = (size.width - gp * (weeks - 1)) / weeks
                    val col = (o.x / (cw + gp)).toInt().coerceIn(0, weeks - 1)
                    val row = (o.y / (cw + gp)).toInt().coerceIn(0, 6)
                    cells.getOrNull(col * 7 + row)?.let { c -> if (c.state != DayState.FUTURE && c.state != DayState.BEFORE_START) onTap(c.date) }
                }
            }
        },
    ) {
        val gp = gap.toPx()
        val cw = (size.width - gp * (weeks - 1)) / weeks
        val r = CornerRadius(cw * 0.28f)
        cells.forEachIndexed { i, c ->
            val col = i / 7
            val row = i % 7
            val tl = Offset(col * (cw + gp), row * (cw + gp))
            drawRoundRect(colors[i], tl, Size(cw, cw), r)
            if (c.state == DayState.SKIPPED || c.state == DayState.PAUSED) {
                drawLine(skipMark.copy(alpha = 0.6f), Offset(tl.x + cw * 0.28f, tl.y + cw * 0.72f), Offset(tl.x + cw * 0.72f, tl.y + cw * 0.28f), cw * 0.1f, StrokeCap.Round)
            }
            if (c.date == today) drawRoundRect(ring, tl, Size(cw, cw), r, style = Stroke(cw * 0.12f))
        }
    }
}

/** Builds [weeks] whole weeks of [Cell]s ending with the week that holds [today]. */
fun gridDates(today: LocalDate, weeks: Int, weekStart: DayOfWeek): List<LocalDate> {
    val first = HabitMath.weekStart(today, weekStart).minusWeeks((weeks - 1).toLong())
    return (0 until weeks * 7).map { first.plusDays(it.toLong()) }
}

/** A month of days, Monday (or the chosen first day) to Sunday, with each day's square colored. */
@Composable
fun MonthCalendar(
    month: YearMonth, cells: Map<LocalDate, Cell>, color: Color, today: LocalDate, weekStart: DayOfWeek,
    onTap: (LocalDate) -> Unit, modifier: Modifier = Modifier,
) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDarkAppearance()) 0.10f else 0.07f)
    val first = month.atDay(1)
    val lead = ((first.dayOfWeek.value - weekStart.value) + 7) % 7
    val days = month.lengthOfMonth()
    val rows = (lead + days + 6) / 7
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Format.orderedDays(weekStart).forEach {
                Text(Format.dayNarrow(it), Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0 until 7) {
                    val n = r * 7 + c - lead + 1
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (n in 1..days) {
                            val d = month.atDay(n)
                            val cell = cells[d]
                            val bg = cell?.let { cellColor(it, color, track) } ?: Color.Transparent
                            val done = cell?.state == DayState.DONE
                            val ink = if (done) (if (color.luminanceCompat() > 0.5f) Color(0xFF111111) else Color.White) else MaterialTheme.colorScheme.onSurface
                            val tappable = d <= today && cell != null && cell.state != DayState.BEFORE_START
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(bg)
                                    .let { if (tappable) it.clickable { onTap(d) } else it },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "$n", fontSize = 13.sp, fontWeight = if (d == today) FontWeight.ExtraBold else FontWeight.Medium,
                                    color = if (d.isAfter(today)) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else ink,
                                )
                                if (d == today) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(4.dp).clip(CircleShape).background(ink))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Color.luminanceCompat(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** A simple line, with a soft fill below it, for values from 0 to 1 (habit strength). */
@Composable
fun LineChart(values: List<Double>, color: Color, modifier: Modifier = Modifier, labels: List<String> = emptyList()) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            if (values.size < 2) return@Canvas
            val pad = 6.dp.toPx()
            val w = size.width - pad * 2
            val h = size.height - pad * 2
            for (k in 0..2) {
                val y = pad + h * k / 2f
                drawLine(grid, Offset(pad, y), Offset(size.width - pad, y), 1.dp.toPx())
            }
            val pts = values.mapIndexed { i, v -> Offset(pad + w * i / (values.size - 1), pad + h * (1f - v.toFloat().coerceIn(0f, 1f))) }
            val line = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
            val fill = Path().apply { addPath(line); lineTo(pts.last().x, pad + h); lineTo(pts[0].x, pad + h); close() }
            drawPath(fill, color.copy(alpha = 0.16f))
            drawPath(line, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(color, 5.dp.toPx(), pts.last())
        }
        if (labels.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.forEach { Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Vertical bars with a label under each (0..1 values), the [highlight] one in full color. */
@Composable
fun Bars(values: List<Float>, labels: List<String>, color: Color, modifier: Modifier = Modifier, highlight: Int = -1, height: Dp = 120.dp, showPercent: Boolean = true) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        values.forEachIndexed { i, v ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (showPercent) Text("${(v * 100).toInt()}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(10.dp)).background(track), contentAlignment = Alignment.BottomCenter) {
                    val f = v.coerceIn(0f, 1f)
                    if (f > 0f) Box(
                        Modifier.fillMaxWidth().height(height * f).clip(RoundedCornerShape(10.dp))
                            .background(if (highlight < 0 || i == highlight) color else color.copy(alpha = 0.45f)),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(labels.getOrElse(i) { "" }, fontSize = 12.sp, fontWeight = if (i == highlight) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

fun monthName(m: YearMonth): String = m.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + m.year
