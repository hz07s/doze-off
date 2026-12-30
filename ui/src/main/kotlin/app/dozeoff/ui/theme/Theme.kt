package app.dozeoff.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dozeoff.core.ClockChoice
import app.dozeoff.core.Settings
import app.dozeoff.core.ThemeChoice
import app.dozeoff.ui.R

/** One radius and the rest in proportion: small inside, big outside. */
object Shapes {
    val small = RoundedCornerShape(6.5.dp)
    val control = RoundedCornerShape(10.dp)
    val card = RoundedCornerShape(15.dp)
    val sheet = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
    val full = RoundedCornerShape(percent = 50)
}

object Motion {
    const val QUICK = 90
    const val OPEN = 170
    const val PAGE = 260
    val ease = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
}

@OptIn(ExperimentalTextApi::class)
private fun archivo(width: Float, vararg weights: Int) = FontFamily(
    weights.map { Font(R.font.archivo, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it), FontVariation.width(width))) },
)

private val Text = archivo(100f, 400, 550, 600, 660, 680)

/** The wide figures of the stopwatch of Daynotch. */
private val Wide = archivo(122f, 450)

private const val FIGURES = "tnum, lnum"

private fun style(size: Int, line: Int, weight: Int, family: FontFamily = Text) =
    TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight), fontFeatureSettings = FIGURES)

object Type {
    val tiny = style(13, 18, 400)
    val body = style(15, 21, 400)
    val label = style(15, 20, 600)
    val strong = style(16, 21, 660)
    val section = style(17, 22, 660)
    /** The paragraph under a big title. */
    val lead = style(17, 25, 400)
    val title = style(20, 25, 680)
    val display = style(28, 34, 680)
    val action = style(18, 23, 660)
    val figures = style(40, 46, 450, Wide)
}

val LocalPalette = staticCompositionLocalOf { Basalto }

/** Whether hours are written up to 24. */
val LocalClock24 = staticCompositionLocalOf { true }

object Look {
    val colors: Palette
        @Composable @ReadOnlyComposable get() = LocalPalette.current
}

fun paletteFor(theme: ThemeChoice, systemDark: Boolean): Palette = when (theme) {
    ThemeChoice.SYSTEM -> if (systemDark) Basalto else Sillar
    ThemeChoice.LIGHT -> Sillar
    ThemeChoice.DARK -> Basalto
    ThemeChoice.BLACK -> Obsidiana
}

/** `night`: always dark, for what appears by itself in a dark room. */
@Composable
fun DozeoffTheme(settings: Settings, night: Boolean = false, content: @Composable () -> Unit) {
    val chosen = paletteFor(settings.theme, isSystemInDarkTheme())
    val palette = if (night && !chosen.dark) Basalto else chosen
    val context = LocalContext.current
    val clock24 = when (settings.clock) {
        ClockChoice.AUTO -> DateFormat.is24HourFormat(context)
        ClockChoice.H12 -> false
        ClockChoice.H24 -> true
    }
    val haptics = LocalHapticFeedback.current
    SystemBars(palette.dark)
    MaterialTheme(colorScheme = remember(palette) { material(palette) }) {
        CompositionLocalProvider(
            LocalPalette provides palette,
            // The texts are only in Spanish, also on a phone in Arabic or Hebrew.
            LocalLayoutDirection provides LayoutDirection.Ltr,
            LocalClock24 provides clock24,
            LocalContentColor provides palette.text,
            LocalTextStyle provides Type.body,
            LocalHapticFeedback provides if (settings.haptics) haptics else NoHaptics,
            content = content,
        )
    }
}

private object NoHaptics : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

/** Draws behind the bars, with their icons in the tone that this theme needs. */
@Composable
private fun SystemBars(dark: Boolean) {
    val activity = LocalContext.current.activity() as? ComponentActivity ?: return
    LaunchedEffect(activity, dark) {
        val clear = Color.Transparent.toArgb()
        // Not `auto`: with three buttons it puts a veil of the system over the bar, and here nothing passes under it.
        val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
        activity.enableEdgeToEdge(style, style)
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** For the few pieces of Material that are used underneath: menus, sheets, ripples. */
private fun material(p: Palette) = (if (p.dark) darkColorScheme() else lightColorScheme()).copy(
    primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.accentSoft, onPrimaryContainer = p.text,
    secondary = p.accent, onSecondary = p.onAccent, secondaryContainer = p.accentSoft, onSecondaryContainer = p.text,
    tertiary = p.accent, onTertiary = p.onAccent,
    background = p.bg, onBackground = p.text, surface = p.surface, onSurface = p.text, onSurfaceVariant = p.text2,
    surfaceContainer = p.raised, surfaceContainerLow = p.surface, surfaceContainerHigh = p.raised, surfaceContainerHighest = p.raised,
    surfaceVariant = p.sunken, surfaceTint = p.raised, outline = p.control, outlineVariant = p.line, error = p.danger, onError = p.onAccent,
)

enum class Depth { PANEL, LIFT, POP }

/** Height: first the tone, then a thin edge of light, and only then a shadow. */
@Composable
fun Modifier.depth(level: Depth, shape: Shape, color: Color = if (level == Depth.PANEL) Look.colors.surface else Look.colors.raised): Modifier {
    val p = Look.colors
    val ink = Color(0xFF16223C)
    val shadow = when {
        !p.dark && level == Depth.PANEL -> Shadow(radius = 24.dp, color = ink.copy(alpha = .05f), offset = DpOffset(0.dp, 8.dp))
        !p.dark && level == Depth.LIFT -> Shadow(radius = 2.dp, color = ink.copy(alpha = .12f), offset = DpOffset(0.dp, 1.dp))
        !p.dark -> Shadow(radius = 32.dp, color = ink.copy(alpha = .18f), offset = DpOffset(0.dp, 12.dp))
        level == Depth.POP -> Shadow(radius = 32.dp, color = Color.Black.copy(alpha = .55f), offset = DpOffset(0.dp, 12.dp))
        else -> null
    }
    val light = if (!p.dark) null else Shadow(radius = 0.dp, color = Color.White.copy(alpha = if (level == Depth.PANEL) .05f else .08f), offset = DpOffset(0.dp, 1.dp))
    return this
        .then(if (shadow != null) Modifier.dropShadow(shape, shadow) else Modifier)
        .background(color, shape)
        .then(if (light != null) Modifier.innerShadow(shape, light) else Modifier)
        .border(1.dp, if (level == Depth.PANEL && p.dark) p.lineSoft else p.line, shape)
}
