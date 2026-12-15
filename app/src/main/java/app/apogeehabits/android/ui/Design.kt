package app.apogeehabits.android.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.apogeehabits.core.Habit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Digits that line up in columns. */
val Tnum = TextStyle(fontFeatureSettings = "tnum")

/** A small stroke icon drawn from 24x24 SVG path data. */
@Composable
fun PathIcon(path: String, tint: Color, size: Dp = 22.dp, strokeWidth: Float = 1.8f) {
    val p = remember(path) { PathParser().parsePathString(path).toPath() }
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        scale(s, s, pivot = Offset.Zero) {
            drawPath(p, tint, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

object Icons24 {
    const val HOME = "M4 11l8-7 8 7v9H4z M10 20v-6h4v6"
    const val TODAY = "M5 6h14v14H5z M5 10h14 M9 3v4 M15 3v4 M10 15l1.5 1.5L14.5 13"
    const val GRID = "M4 4h6.5v6.5H4z M13.5 4H20v6.5h-6.5z M4 13.5h6.5V20H4z M13.5 13.5H20V20h-6.5z"
    const val TASKS = "M9 6h11 M9 12h11 M9 18h11 M4 6l1 1 2-2 M4 12l1 1 2-2 M4 18l1 1 2-2"
    const val BARS = "M6 20V11 M12 20V5 M18 20v-6"
    const val SLIDERS = "M4 7h10 M18 7h2 M4 17h2 M10 17h10 M16 5v4 M8 15v4"
    const val PLUS = "M12 5v14 M5 12h14"
    const val MINUS = "M5 12h14"
    const val CHEVRON = "M9 6l6 6-6 6"
    const val BACK = "M19 12H5 M11 6l-6 6 6 6"
    const val CLOSE = "M6 6l12 12 M18 6L6 18"
    const val CALENDAR = "M5 6h14v14H5z M5 10h14 M9 3v4 M15 3v4"
    const val CHECK = "M5 12l5 5L20 7"
    const val BELL = "M6 9a6 6 0 0 1 12 0c0 6 2.5 8 2.5 8h-17S6 15 6 9z M10.5 20.5a1.7 1.7 0 0 0 3 0"
    const val LOCK = "M6 11h12v9H6z M8.5 11V8a3.5 3.5 0 0 1 7 0v3"
    const val PALETTE = "M12 21a9 9 0 1 1 9-9c0 2.5-2 3.6-3.6 3.6h-1.8a1.8 1.8 0 0 0-1.3 3A1.6 1.6 0 0 1 12 21z M7.5 11h.01 M12 7.5h.01 M16.5 11h.01"
    const val DOWNLOAD = "M12 4v11 M7.5 10.5L12 15l4.5-4.5 M5 20h14"
    const val UPLOAD = "M12 20V9 M7.5 13.5L12 9l4.5 4.5 M5 4h14"
    const val CLOUD = "M7 18h10a4 4 0 0 0 .6-7.96A6 6 0 0 0 6.2 9.2 4.5 4.5 0 0 0 7 18z"
    const val HELP = "M12 21a9 9 0 1 0 0-18a9 9 0 0 0 0 18z M9.6 9.4a2.5 2.5 0 0 1 4.8.9c0 1.7-2.4 2.2-2.4 3.7 M12 17h.01"
    const val LOGOUT = "M9 20H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1h4 M15.5 16.5L20 12l-4.5-4.5 M20 12H9"
    const val EDIT = "M4 20h4L19 9l-4-4L4 16z M13.5 6.5l4 4"
    const val TRASH = "M5 7h14 M10 4h4 M7 7l1 13h8l1-13 M10 11v6 M14 11v6"
    const val ARCHIVE = "M4 5h16v4H4z M5 9v10h14V9 M10 13h4"
    const val SKIP = "M7 5l10 7-10 7z M18 5v14"
    const val NOTE = "M5 4h14v12l-4 4H5z M9 9h6 M9 13h4"
    const val PAUSE = "M8 5v14 M16 5v14"
    const val PLAY = "M7 5l12 7-12 7z"
    const val SHARE = "M12 4v12 M7.5 8.5L12 4l4.5 4.5 M5 14v6h14v-6"
    const val WATCH = "M8 7h8a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z M9 7l1-4h4l1 4 M9 17l1 4h4l1-4"
    const val HEALTH = "M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z M7 11h2.5l1.5-2.5 2 5 1.5-2.5H17"
    const val WIDGET = "M4 4h7v7H4z M13 4h7v7h-7z M4 13h7v7H4z M16.5 13v7 M13 16.5h7"
    const val SPARK = "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z"
    const val FLAME = "M12 21c-3.9 0-6.5-2.6-6.5-6.2 0-3.4 2.6-5.4 3.8-8.3.9 1.6 2 2.4 3.2 2.6-.2-2.4.6-4.6 2.2-6.1.4 3.7 4.8 6.1 4.8 11.4 0 3.9-3 6.6-7.5 6.6z"
    const val TROPHY = "M8 4h8v5a4 4 0 0 1-8 0z M8 6H5a3 3 0 0 0 3 4 M16 6h3a3 3 0 0 1-3 4 M12 13v4 M9 20h6"
    const val SHIELD = "M12 3l7 3v6c0 4.5-3 7.5-7 9-4-1.5-7-4.5-7-9V6z"
    const val REORDER = "M5 9h14 M5 15h14 M9 5l3-3 3 3 M9 19l3 3 3-3"
    const val TAG = "M4 12V5a1 1 0 0 1 1-1h7l8 8-8 8z M8 8h.01"
    const val LINK = "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1 M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1"
    const val CLOCK = "M12 21a9 9 0 1 0 0-18a9 9 0 0 0 0 18z M12 7v5l3 2"
    const val INFO = "M12 21a9 9 0 1 0 0-18a9 9 0 0 0 0 18z M12 11v6 M12 7.5h.01"
    const val SUN = "M12 16a4 4 0 1 0 0-8a4 4 0 0 0 0 8z M12 2v2 M12 20v2 M4.9 4.9l1.4 1.4 M17.7 17.7l1.4 1.4 M2 12h2 M20 12h2 M4.9 19.1l1.4-1.4 M17.7 6.3l1.4-1.4"
    const val MOON = "M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z"
    const val SUNSET = "M3 18h18 M7 18a5 5 0 0 1 10 0 M12 5v3 M4.9 10.9l1.4 1.4 M19.1 10.9l-1.4 1.4 M8 21h8"
}

/** The icons a habit can wear (key → 24x24 stroke path). Keys are stored with the habit. */
object HabitIcons {
    val all: LinkedHashMap<String, String> = linkedMapOf(
        "check" to "M5 12l5 5L20 7",
        "water" to "M12 3.5c3.5 4.2 6 7.4 6 10.5a6 6 0 0 1-12 0c0-3.1 2.5-6.3 6-10.5z",
        "walk" to "M14.5 4.5a1.5 1.5 0 1 1-3 0a1.5 1.5 0 1 1 3 0z M12 8l-2 5 3 2 1 6 M12 8l3 2 3 1 M10 13l-2 3H5",
        "dumbbell" to "M6 8v8 M18 8v8 M3 10v4 M21 10v4 M6 12h12",
        "bike" to "M6 18a3 3 0 1 0 0-6a3 3 0 0 0 0 6z M18 18a3 3 0 1 0 0-6a3 3 0 0 0 0 6z M6 15l4-7h5l3 7 M10 8l3 7H6 M14 5h2",
        "swim" to "M2 18c2 0 2-1.5 4-1.5s2 1.5 4 1.5 2-1.5 4-1.5 2 1.5 4 1.5 2-1.5 4-1.5 M8 13l4-5 3 3 M17 8.5a1.5 1.5 0 1 0 0-3a1.5 1.5 0 0 0 0 3z",
        "stretch" to "M12 5.5a1.5 1.5 0 1 0 0-3a1.5 1.5 0 1 0 0 3z M5 9l7 1 7-1 M12 10v5 M12 15l-4 6 M12 15l4 6",
        "lotus" to "M12 19c-3.5 0-7-1.5-8.5-5 2.5-.3 5 .6 8.5 3.5 3.5-2.9 6-3.8 8.5-3.5-1.5 3.5-5 5-8.5 5z M12 16.5c-1.8-1.8-2.8-4.2-2.8-7 1.2.2 2.2 1 2.8 2 .6-1 1.6-1.8 2.8-2 0 2.8-1 5.2-2.8 7z",
        "moon" to Icons24.MOON,
        "bed" to "M3 18V7 M3 14h18v4 M21 14v-2a3 3 0 0 0-3-3h-7v5 M7 12.5a1.5 1.5 0 1 0 0-3a1.5 1.5 0 0 0 0 3z",
        "sun" to Icons24.SUN,
        "book" to "M5 4h11a3 3 0 0 1 3 3v13H8a3 3 0 0 1-3-3z M5 17a3 3 0 0 1 3-3h11",
        "pen" to Icons24.EDIT,
        "school" to "M2 9l10-5 10 5-10 5z M6 11v5c2 2 10 2 12 0v-5",
        "globe" to "M12 21a9 9 0 1 0 0-18a9 9 0 0 0 0 18z M3 12h18 M12 3a14 14 0 0 1 0 18 M12 3a14 14 0 0 0 0 18",
        "code" to "M8 7l-5 5 5 5 M16 7l5 5-5 5 M14 4l-4 16",
        "music" to "M9 18V5l11-2v13 M9 18a3 3 0 1 1-6 0a3 3 0 1 1 6 0z M20 16a3 3 0 1 1-6 0a3 3 0 1 1 6 0z",
        "paint" to "M9 15c-2 0-4 1.5-4 4 0 .5 0 1-.5 1.5 2.5 0 5.5-1 5.5-4 M9 15l2 2 9-9a1.4 1.4 0 0 0-2-2z",
        "camera" to "M4 8h3l2-3h6l2 3h3v11H4z M12 16a3 3 0 1 0 0-6a3 3 0 0 0 0 6z",
        "heart" to "M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z",
        "smile" to "M12 21a9 9 0 1 0 0-18a9 9 0 0 0 0 18z M8.5 14a4 4 0 0 0 7 0 M9 9.5h.01 M15 9.5h.01",
        "pill" to "M10.5 3.5a4.95 4.95 0 0 1 7 7l-7 7a4.95 4.95 0 0 1-7-7z M7 10l7 7",
        "tooth" to "M7 3c-2 0-3.5 1.6-3.5 4 0 3 1.5 4 2 7l1 6c.3 1.5 2 1.5 2.3 0l1-4c.3-1.2 2.1-1.2 2.4 0l1 4c.3 1.5 2 1.5 2.3 0l1-6c.5-3 2-4 2-7 0-2.4-1.5-4-3.5-4-2 0-3 1-5 1S9 3 7 3z",
        "apple" to "M12 7c-1-2-4-2.5-5.5-.5C5 8.5 5.5 13 7 16c1 2 2.5 4 4 3.5.5-.2.7-.5 1-.5s.5.3 1 .5c1.5.5 3-1.5 4-3.5 1.5-3 2-7.5.5-9.5C16 4.5 13 5 12 7z M12 7c0-2 1-3.5 3-4",
        "leaf" to "M5 19c0-9 5-14 15-14 0 10-5 15-14 15 M5 19l7-7",
        "plant" to "M12 20v-8 M12 12c0-4 3-6 7-6 0 4-3 6-7 6z M12 14c0-3-2.5-5-6-5 0 3 2.5 5 6 5z M7 20h10",
        "coffee" to "M5 8h11v6a4 4 0 0 1-4 4H9a4 4 0 0 1-4-4V8z M16 10h2a2 2 0 0 1 0 4h-2 M8 3v2 M12 3v2",
        "phone" to "M7 3h10a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z M11 18h2",
        "phone_call" to "M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z",
        "laptop" to "M5 5h14v10H5z M3 19h18",
        "piggy" to "M3 7h18v10H3z M12 14.5a2.5 2.5 0 1 0 0-5a2.5 2.5 0 0 0 0 5z M6 10v4 M18 10v4",
        "cart" to "M3 4h2l2.4 10h9.2L19 7H6.2 M9 19.5h.01 M16 19.5h.01",
        "broom" to "M14 3l-4 10 M6 13h8l2 8H4z M8 17v4 M12 17v4",
        "home" to Icons24.HOME,
        "paw" to "M12 20c-3 0-5-1.5-5-3.5S9.5 12 12 12s5 2.5 5 4.5-2 3.5-5 3.5z M6 11a1.5 2 0 1 0 0-4a1.5 2 0 0 0 0 4z M10 8a1.5 2 0 1 0 0-4a1.5 2 0 0 0 0 4z M14 8a1.5 2 0 1 0 0-4a1.5 2 0 0 0 0 4z M18 11a1.5 2 0 1 0 0-4a1.5 2 0 0 0 0 4z",
        "mountain" to "M3 19l6-10 4 6 2-3 6 7z",
        "star" to "M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8-5.2-2.7-5.2 2.7 1-5.8-4.3-4.1 5.9-.9z",
        "target" to "M12 21a9 9 0 1 0 0-18a9 9 0 0 0 0 18z M12 16a4 4 0 1 0 0-8a4 4 0 0 0 0 8z M12 12h.01",
        "flame" to Icons24.FLAME,
        "clock" to Icons24.CLOCK,
        "spark" to Icons24.SPARK,
        "soda" to "M8 4h8l-1 2v12l1 2H8l1-2V6z M9 10h6",
        "smoke" to "M2 15h15v3H2z M18 15h2v3h-2 M21 15v3 M18 11c0-2 2-2 2-4 M21 11c0-2 1.5-2 1.5-4",
        "glass" to "M7 3h10l-1 6a4 4 0 0 1-8 0z M12 13v7 M8 21h8",
        "burger" to "M4 11a8 6 0 0 1 16 0z M4 14h16 M5 17h14a2 2 0 0 1-2 3H7a2 2 0 0 1-2-3z",
        "candy" to "M8 8l8 8 M7 12a5 5 0 0 0 5 5 M17 12a5 5 0 0 0-5-5 M5 9L3 7l2-2 2 2 M19 15l2 2-2 2-2-2 M12 17a5 5 0 1 0 0-10a5 5 0 0 0 0 10z",
        "shield" to Icons24.SHIELD,
    )

    fun path(key: String): String = all[key] ?: all.getValue("check")
}

/** Colors offered for habits. */
val HabitColors: List<Long> = listOf(
    0xFF0F6E62, 0xFF2E7D32, 0xFF15803D, 0xFF0891B2, 0xFF2E6DA4, 0xFF4F46E5, 0xFF5B5BD6, 0xFF7A4FC2,
    0xFF9333EA, 0xFFB0306E, 0xFFD6457A, 0xFFDC2626, 0xFFC2410C, 0xFFB45309, 0xFF92400E, 0xFF475569,
)

/** The habit's own color, brightened on dark backgrounds so it stays visible. */
@Composable
fun habitColor(h: Habit): Color = habitColor(h.color)

@Composable
fun habitColor(argb: Long): Color {
    val c = Color(argb.toInt())
    return if (isDarkAppearance()) lerp(c, Color.White, 0.35f) else c
}

/** The habit's icon on a soft, tinted expressive shape. */
@Composable
fun HabitBadge(h: Habit, size: Dp = 44.dp) = HabitBadge(h.icon, h.color, h.id, size)

@Composable
fun HabitBadge(icon: String, color: Long, seed: String, size: Dp = 44.dp) {
    val c = habitColor(color)
    val dark = isDarkAppearance()
    Box(
        Modifier.size(size).clip(shapeFor(seed)).background(c.copy(alpha = if (dark) 0.26f else 0.16f)),
        contentAlignment = Alignment.Center,
    ) { PathIcon(HabitIcons.path(icon), if (dark) c else lerp(c, Color.Black, 0.15f), size * 0.52f, 2f) }
}

/** White cards on a soft grey page in light mode; slightly raised cards in dark mode. */
@Composable
fun cardColor(): Color =
    if (isDarkAppearance()) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLowest

@Composable
fun sheetColor(): Color = cardColor()

@Composable
fun AppCard(modifier: Modifier = Modifier, padding: Dp = 16.dp, color: Color = cardColor(), content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = color) {
        Column(Modifier.padding(padding), content = content)
    }
}

@Composable
fun BlockTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = 18.sp, fontWeight = FontWeight.Bold)
}

/** Big rounded ends, small corners between rows (rows sit 3 dp apart, Material 3 Expressive style). */
fun groupShape(i: Int, n: Int): RoundedCornerShape {
    val top = if (i == 0) 24.dp else 6.dp
    val bottom = if (i == n - 1) 24.dp else 6.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

val SegmentGap = 3.dp

@Composable
fun Gap(h: Int = 16) = Spacer(Modifier.height(h.dp))

/** Today's date that rolls over at midnight, even if the app stays open. */
@Composable
fun rememberToday(): LocalDate {
    val today by produceState(LocalDate.now()) {
        while (true) {
            delay(30_000)
            val now = LocalDate.now()
            if (now != value) value = now
        }
    }
    return today
}

/** The Google account photo in a circle, or the first letter of the name. */
@Composable
fun Avatar(photoUrl: String?, letter: Char, size: Dp = 44.dp) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, photoUrl) {
        value = if (photoUrl.isNullOrBlank() || !photoUrl.startsWith("https://")) null else withContext(Dispatchers.IO) {
            runCatching { java.net.URL(photoUrl).openStream().use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
        }
    }
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
        val b = bitmap
        if (b != null) Image(b, contentDescription = "Profile photo", Modifier.size(size), contentScale = ContentScale.Crop)
        else Text(letter.uppercase(), fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimary)
    }
}

/** Friendly placeholder for a list with nothing in it. */
@Composable
fun EmptyState(iconPath: String, title: String, body: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(CookieShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            PathIcon(iconPath, MaterialTheme.colorScheme.primary, 32.dp, 1.9f)
        }
        Gap(14)
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(body, Modifier.padding(top = 4.dp), fontSize = 14.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
