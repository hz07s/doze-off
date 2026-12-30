package app.dozeoff.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** The colours of Daynotch, look "Profundidad". The names are the same as there. */
@Immutable
data class Palette(
    val dark: Boolean,
    /** Frame and grooves, the deepest tone. */
    val bg: Color,
    /** Panels that float over the frame. */
    val surface: Color,
    /** What is pressed or read as a unit: cards, buttons, the chosen option. */
    val raised: Color,
    val sunken: Color,
    val line: Color,
    val lineSoft: Color,
    /** Borders of controls, at least 3 to 1. */
    val control: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    /** What can be done. */
    val accent: Color,
    val onAccent: Color,
    val accentText: Color,
    val accentSoft: Color,
    /** The current moment. Here, only the remaining time. */
    val now: Color,
    val ok: Color,
    val warn: Color,
    val danger: Color,
)

val Sillar = Palette(
    dark = false,
    bg = Color(0xFFE8ECF2), surface = Color(0xFFFCFDFE), raised = Color(0xFFFFFFFF), sunken = Color(0xFFF5F6F7),
    line = Color(0xFFE3E4E5), lineSoft = Color(0xFFEEEFF0), control = Color(0xFF7E8591),
    text = Color(0xFF1E2229), text2 = Color(0xFF474D58), text3 = Color(0xFF606673),
    accent = Color(0xFF0B5FD9), onAccent = Color(0xFFFFFFFF), accentText = Color(0xFF0B5FD9), accentSoft = Color(0xFFDDE8F9),
    now = Color(0xFFBF3216), ok = Color(0xFF1D6B36), warn = Color(0xFF7D5A00), danger = Color(0xFFA8321F),
)

val Basalto = Palette(
    dark = true,
    bg = Color(0xFF0A0C10), surface = Color(0xFF14171D), raised = Color(0xFF212630), sunken = Color(0xFF0E1116),
    line = Color(0xFF2D2F35), lineSoft = Color(0xFF212429), control = Color(0xFF6C727C),
    text = Color(0xFFE7EBF3), text2 = Color(0xFFB8BEC9), text3 = Color(0xFF979EA9),
    accent = Color(0xFF5AA8FF), onAccent = Color(0xFF000000), accentText = Color(0xFF5AA8FF), accentSoft = Color(0xFF22344A),
    now = Color(0xFFFF7D61), ok = Color(0xFF7FC08A), warn = Color(0xFFE6BD5A), danger = Color(0xFFF58F7B),
)

val Obsidiana = Palette(
    dark = true,
    bg = Color(0xFF000000), surface = Color(0xFF000000), raised = Color(0xFF17181A), sunken = Color(0xFF080808),
    line = Color(0xFF1B1B1B), lineSoft = Color(0xFF0E0E0E), control = Color(0xFF65676C),
    text = Color(0xFFE9EBEF), text2 = Color(0xFFBBBEC2), text3 = Color(0xFF909297),
    accent = Color(0xFF8FB0F2), onAccent = Color(0xFF000000), accentText = Color(0xFF8FB0F2), accentSoft = Color(0xFF1D2330),
    now = Color(0xFFF0745C), ok = Color(0xFF7FC08A), warn = Color(0xFFE6BD5A), danger = Color(0xFFF58F7B),
)
