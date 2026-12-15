package app.apogeehabits.android.ui

import android.content.Context
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark"), BLACK("Black") }

/** Preset accents: a deeper shade for light backgrounds and a brighter one for dark ones. */
enum class Accent(val label: String, val light: Color, val dark: Color) {
    TEAL("Teal", Color(0xFF0F6E62), Color(0xFF5FD3BF)),
    VIOLET("Violet", Color(0xFF6C5CE7), Color(0xFF9D90FF)),
    SKY("Sky blue", Color(0xFF1F6FD0), Color(0xFF6BB0FF)),
    FOREST("Forest", Color(0xFF2E7D32), Color(0xFF7CD283)),
    GOLD("Gold", Color(0xFF9A6A0B), Color(0xFFF5B83D)),
    CORAL("Coral", Color(0xFFC2410C), Color(0xFFFF8A5B)),
    PINK("Pink", Color(0xFFC2185B), Color(0xFFFF6FA5)),
    SLATE("Slate", Color(0xFF475569), Color(0xFFA8B6CC)),
}

/** The look chosen on this phone (Settings → Appearance). */
object Appearance {
    private const val PREFS = "appearance"
    var mode by mutableStateOf(ThemeMode.SYSTEM); private set
    var accent by mutableStateOf(Accent.TEAL); private set
    /** Material You: colors from the wallpaper (Android 12+). On by default. */
    var dynamic by mutableStateOf(true); private set

    val dynamicAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        mode = runCatching { ThemeMode.valueOf(p.getString("mode", null)!!) }.getOrDefault(ThemeMode.SYSTEM)
        accent = runCatching { Accent.valueOf(p.getString("accent", null)!!) }.getOrDefault(Accent.TEAL)
        dynamic = dynamicAvailable && p.getBoolean("dynamic", true)
    }

    fun set(context: Context, mode: ThemeMode = this.mode, accent: Accent = this.accent, dynamic: Boolean = this.dynamic) {
        this.mode = mode
        this.accent = accent
        this.dynamic = dynamic && dynamicAvailable
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("mode", mode.name).putString("accent", accent.name).putBoolean("dynamic", this.dynamic).apply()
    }

    /** The bright accent, for widgets drawn outside Compose. */
    fun widgetAccent(context: Context): Color {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && p.getBoolean("dynamic", true)) {
            return Color(context.getColor(android.R.color.system_accent1_200))
        }
        return (runCatching { Accent.valueOf(p.getString("accent", null)!!) }.getOrDefault(Accent.TEAL)).dark
    }
}

private val White = Color.White
private val Black = Color.Black

private fun onColor(c: Color) = if (c.luminance() > 0.42f) Color(0xFF111111) else White

private fun hsvOf(c: Color): FloatArray = FloatArray(3).also { android.graphics.Color.colorToHSV(c.toArgb(), it) }

/** A second accent (the hue turned a little), so the + button and chips aren't the same color as everything else. */
private fun tertiaryOf(p: Color, dark: Boolean): Color {
    val hsv = hsvOf(p)
    val h = (hsv[0] + 50f) % 360f
    return if (dark) Color.hsv(h, hsv[1].coerceIn(0.35f, 0.7f), hsv[2].coerceAtLeast(0.8f))
    else Color.hsv(h, hsv[1].coerceIn(0.45f, 0.85f), hsv[2].coerceIn(0.35f, 0.6f))
}

private fun lightScheme(p: Color): ColorScheme {
    val bg = lerp(Color(0xFFF5F6F7), p, 0.03f)
    val t = tertiaryOf(p, false)
    return lightColorScheme(
        primary = p, onPrimary = onColor(p),
        primaryContainer = lerp(bg, p, 0.16f), onPrimaryContainer = lerp(p, Black, 0.55f),
        secondary = lerp(p, Color(0xFF555555), 0.4f), onSecondary = White,
        secondaryContainer = lerp(bg, p, 0.26f), onSecondaryContainer = lerp(p, Black, 0.6f),
        tertiary = t, onTertiary = onColor(t),
        tertiaryContainer = lerp(bg, t, 0.20f), onTertiaryContainer = lerp(t, Black, 0.6f),
        background = bg, surface = bg, onBackground = Color(0xFF141617), onSurface = Color(0xFF141617),
        surfaceVariant = Color(0xFFE7EAEA), onSurfaceVariant = Color(0xFF55595C),
        surfaceContainerLowest = White, surfaceContainerLow = Color(0xFFFAFBFB), surfaceContainer = Color(0xFFF0F2F2),
        surfaceContainerHigh = Color(0xFFEBEDED), surfaceContainerHighest = Color(0xFFE4E7E7),
        error = Color(0xFFBA1A1A), outline = Color(0xFFB4B9BA), outlineVariant = Color(0xFFDEE2E2),
    )
}

private fun darkScheme(p: Color, black: Boolean): ColorScheme {
    val bg = if (black) Black else Color(0xFF111414)
    fun up(step: Float) = lerp(bg, White, step)
    val t = tertiaryOf(p, true)
    return darkColorScheme(
        primary = p, onPrimary = onColor(p),
        primaryContainer = lerp(bg, p, if (black) 0.22f else 0.26f), onPrimaryContainer = White,
        secondary = lerp(p, White, 0.3f), onSecondary = Black,
        secondaryContainer = lerp(bg, p, 0.34f), onSecondaryContainer = White,
        tertiary = t, onTertiary = onColor(t),
        tertiaryContainer = lerp(bg, t, 0.30f), onTertiaryContainer = White,
        background = bg, surface = bg, onBackground = Color(0xFFECEEEE), onSurface = Color(0xFFECEEEE),
        surfaceVariant = up(0.08f), onSurfaceVariant = Color(0xFFA3A8AA),
        surfaceContainerLowest = bg, surfaceContainerLow = up(0.03f), surfaceContainer = up(0.05f),
        surfaceContainerHigh = up(0.08f), surfaceContainerHighest = up(0.11f),
        error = Color(0xFFFFB4AB), outline = up(0.30f), outlineVariant = up(0.12f),
    )
}

@Composable
fun isDarkAppearance(): Boolean = when (Appearance.mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.BLACK -> true
}

@Composable
fun HabitsTheme(content: @Composable () -> Unit) {
    val dark = isDarkAppearance()
    val context = LocalContext.current
    val primary by animateColorAsState(if (dark) Appearance.accent.dark else Appearance.accent.light, tween(380), label = "accent")
    val scheme = if (Appearance.dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (!dark) dynamicLightColorScheme(context)
        else dynamicDarkColorScheme(context).let { d ->
            if (Appearance.mode == ThemeMode.BLACK) d.copy(
                background = Black, surface = Black, surfaceContainerLowest = Black,
                surfaceContainerLow = lerp(Black, d.surfaceContainerLow, 0.6f),
            ) else d
        }
    } else if (dark) darkScheme(primary, Appearance.mode == ThemeMode.BLACK) else lightScheme(primary)
    // plain Text outside a Surface (sheets, dialogs) would otherwise default to black, unreadable on dark themes
    CompositionLocalProvider(LocalContentColor provides scheme.onBackground) {
        MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
    }
}
