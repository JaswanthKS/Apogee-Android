package app.apogeehabits.android.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.core.AppData
import app.apogeehabits.core.Habit
import app.apogeehabits.core.HabitMath
import app.apogeehabits.core.QuitMath
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

private class Piece(val x: Float, val delay: Float, val speed: Float, val drift: Float, val spin: Float, val color: Color, val w: Float, val h: Float)

/** A short burst of confetti when every habit of the day is done. Doesn't block taps. */
@Composable
fun Confetti(onDone: () -> Unit) {
    val colors = listOf(Color(0xFFFFC857), Color(0xFF5FD3BF), Color(0xFFFF6FA5), Color(0xFF6BB0FF), Color(0xFF9D90FF), Color(0xFFFF8A5B))
    val pieces = remember {
        val r = Random(System.nanoTime())
        List(90) { Piece(r.nextFloat(), r.nextFloat() * 0.35f, 0.8f + r.nextFloat() * 0.7f, (r.nextFloat() - 0.5f) * 0.25f, r.nextFloat() * 720f, colors[r.nextInt(colors.size)], 8f + r.nextFloat() * 8f, 12f + r.nextFloat() * 10f) }
    }
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        t.animateTo(1f, tween(2800, easing = LinearEasing))
        onDone()
    }
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val p = t.value
        pieces.forEach { c ->
            val local = ((p - c.delay) / (1f - c.delay)).coerceIn(0f, 1f)
            if (local <= 0f) return@forEach
            val y = -40f + (size.height + 80f) * local * c.speed
            val x = size.width * (c.x + c.drift * local)
            val alpha = if (local > 0.85f) (1f - local) / 0.15f else 1f
            rotate(c.spin * local, Offset(x, y)) {
                drawRect(c.color.copy(alpha = alpha), Offset(x - c.w / 2 * density / 2, y - c.h / 2 * density / 2), Size(c.w * density / 2, c.h * density / 2))
            }
        }
    }
}

/** A picture of a habit's streak and grid, made for sharing (e.g. to Instagram Stories). */
object ShareCard {
    fun share(context: Context, h: Habit, d: AppData, today: LocalDate) {
        runCatching {
            val file = render(context, h, d, today)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            AppLock.outForPicker = true
            context.startActivity(Intent.createChooser(send, "Share ${h.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun render(context: Context, h: Habit, d: AppData, today: LocalDate): File {
        val w = 1080
        val ht = 1920
        val bmp = Bitmap.createBitmap(w, ht, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val base = Color(h.color.toInt())
        val zone = ZoneId.systemDefault()
        c.drawColor(androidx.compose.ui.graphics.lerp(base, Color.Black, 0.55f).toArgb())
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(190, 255, 255, 255) }
        fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, p: Paint = ink) {
            p.textSize = size
            p.typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            c.drawText(s, x, y, p)
        }
        val entries = d.entriesOf(h.id)
        val (big, unit, line) = if (h.isQuit) {
            val q = QuitMath.stats(h, d.slips, System.currentTimeMillis(), zone)
            Triple("${q.currentMs / HabitMath.DAY_MS}", "days clean", if (h.costPerDay > 0) "${app.apogeehabits.core.Format.money(q.moneySaved, Prefs.currency)} saved" else "Best run: ${q.bestMs / HabitMath.DAY_MS} days")
        } else {
            val s = HabitMath.streak(h, entries, d.slips, today, Prefs.weekStart, zone)
            Triple("${s.current}", "${s.unit.many} in a row", "Best: ${s.unit.of(s.best)} · ${HabitMath.totalDone(h, entries)} times in all")
        }
        text("HABITS", 90f, 200f, 44f, true, soft)
        text(h.name, 90f, 420f, if (h.name.length > 16) 84f else 110f, true)
        text(big, 80f, 820f, 360f, true)
        text(unit, 90f, 920f, 64f, false, soft)
        text(line, 90f, 1010f, 48f, false, soft)
        // the last 15 weeks as squares
        val weeks = 15
        val first = HabitMath.weekStart(today, Prefs.weekStart).minusWeeks((weeks - 1).toLong())
        val slips = HabitMath.slipDays(d.slips, h.id, zone)
        val gap = 12f
        val cell = (w - 180f - gap * (weeks - 1)) / weeks
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until weeks * 7) {
            val day = first.plusDays(i.toLong())
            val col = i / 7
            val row = i % 7
            val st = HabitMath.dayState(h, day, entries, slips, today, zone)
            cellPaint.color = when (st) {
                app.apogeehabits.core.DayState.DONE -> androidx.compose.ui.graphics.lerp(base, Color.White, 0.25f).toArgb()
                app.apogeehabits.core.DayState.FUTURE, app.apogeehabits.core.DayState.BEFORE_START -> android.graphics.Color.TRANSPARENT
                else -> android.graphics.Color.argb(40, 255, 255, 255)
            }
            val x = 90f + col * (cell + gap)
            val y = 1160f + row * (cell + gap)
            c.drawRoundRect(RectF(x, y, x + cell, y + cell), cell * 0.28f, cell * 0.28f, cellPaint)
        }
        text("Built one day at a time.", 90f, 1800f, 44f, false, soft)
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "streak.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return f
    }
}
