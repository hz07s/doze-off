package app.dozeoff.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.dozeoff.core.ClockChoice
import app.dozeoff.core.Dozeoff
import app.dozeoff.core.Saved
import app.dozeoff.core.ThemeChoice
import app.dozeoff.ui.Place
import app.dozeoff.ui.R
import app.dozeoff.ui.parts.Card
import app.dozeoff.ui.parts.Glyph
import app.dozeoff.ui.parts.Line
import app.dozeoff.ui.parts.OpenRow
import app.dozeoff.ui.parts.Page
import app.dozeoff.ui.parts.SectionTitle
import app.dozeoff.ui.parts.Segmented
import app.dozeoff.ui.parts.Sheet
import app.dozeoff.ui.parts.SwitchRow
import app.dozeoff.ui.theme.Basalto
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Obsidiana
import app.dozeoff.ui.theme.Palette
import app.dozeoff.ui.theme.Shapes
import app.dozeoff.ui.theme.Sillar
import app.dozeoff.ui.theme.Type

@Composable
internal fun SettingsScreen(dozeoff: Dozeoff, saved: Saved, go: (String) -> Unit, back: () -> Unit) {
    val settings = saved.settings
    Page(stringResource(R.string.settings), back) {
        SectionTitle(stringResource(R.string.theme))
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            ThemeChoice.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { theme -> ThemeTile(theme, theme == settings.theme, Modifier.weight(1f)) { dozeoff.changeSettings { it.copy(theme = theme) } } }
                }
            }
        }
        SectionTitle(stringResource(R.string.clock_format))
        Segmented(
            listOf(stringResource(R.string.clock_auto), stringResource(R.string.clock_12), stringResource(R.string.clock_24)), settings.clock.ordinal,
            { index -> dozeoff.changeSettings { it.copy(clock = ClockChoice.entries[index]) } },
        )
        SectionTitle(stringResource(R.string.general))
        Card {
            SwitchRow(stringResource(R.string.haptics), settings.haptics, { on -> dozeoff.changeSettings { it.copy(haptics = on) } }, detail = stringResource(R.string.haptics_explained))
            Line()
            SwitchRow(stringResource(R.string.show_report), settings.showReport, { on -> dozeoff.changeSettings { it.copy(showReport = on) } }, detail = stringResource(R.string.show_report_explained))
            Line()
            OpenRow(stringResource(R.string.access), stringResource(R.string.access_short), { go(Place.ACCESS) })
            Line()
            OpenRow(stringResource(R.string.about), stringResource(R.string.about_short), { go(Place.ABOUT) })
        }
    }
}

private val ThemeChoice.label: Int
    get() = when (this) {
        ThemeChoice.SYSTEM -> R.string.theme_system
        ThemeChoice.LIGHT -> R.string.theme_light
        ThemeChoice.DARK -> R.string.theme_dark
        ThemeChoice.BLACK -> R.string.theme_black
    }

/** Themes are chosen by how they look, not only by their name. */
@Composable
private fun ThemeTile(theme: ThemeChoice, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = Look.colors
    Column(
        modifier.clip(Shapes.card).border(if (selected) 2.dp else 1.dp, if (selected) p.accentText else p.line, Shapes.card).selectable(selected, role = Role.RadioButton, onClick = onClick).padding(8.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.fillMaxWidth().height(64.dp).clip(Shapes.control)) {
            when (theme) {
                ThemeChoice.SYSTEM -> {
                    clipRect(right = size.width / 2) { sample(Sillar) }
                    clipRect(left = size.width / 2) { sample(Basalto) }
                }
                ThemeChoice.LIGHT -> sample(Sillar)
                ThemeChoice.DARK -> sample(Basalto)
                ThemeChoice.BLACK -> sample(Obsidiana)
            }
        }
        Text(stringResource(theme.label), color = if (selected) p.accentText else p.text, style = Type.label, textAlign = TextAlign.Center)
    }
}

/** The layers of a theme: frame, panel and card, with the colour of now and the one of what can be done. */
private fun DrawScope.sample(p: Palette) {
    fun block(color: Color, x: Float, y: Float, w: Float, h: Float, r: Float) =
        drawRoundRect(color, Offset(x.dp.toPx(), y.dp.toPx()), Size(w, h.dp.toPx()), CornerRadius(r.dp.toPx()))
    drawRect(p.bg)
    val panel = size.width - 16.dp.toPx()
    block(p.surface, 8f, 8f, panel, 64f, 8f)
    block(p.raised, 16f, 16f, panel - 16.dp.toPx(), 18f, 5f)
    block(p.now, 22f, 23f, panel * .3f, 4f, 2f)
    block(p.accent, 16f, 42f, panel - 16.dp.toPx(), 14f, 5f)
}

@Composable
internal fun AboutScreen(back: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() }
    var licence by rememberSaveable { mutableIntStateOf(0) }
    Page(stringResource(R.string.about), back) {
        SectionTitle(stringResource(R.string.not_allowed))
        Text(stringResource(R.string.not_allowed_explained), Modifier.padding(horizontal = 4.dp), Look.colors.text2)
        Card {
            listOf(
                R.string.no_mobile_data to R.string.no_mobile_data_text, R.string.no_airplane to R.string.no_airplane_text,
                R.string.no_location to R.string.no_location_text, R.string.no_battery_saver to R.string.no_battery_saver_text,
            ).forEachIndexed { index, (title, text) ->
                if (index > 0) Line()
                Row(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp)) {
                    Glyph(R.drawable.ic_x, Modifier.padding(top = 2.dp), Look.colors.text3)
                    Explained(stringResource(title), stringResource(text), Modifier.weight(1f))
                }
            }
        }
        SectionTitle(stringResource(R.string.privacy))
        Text(stringResource(R.string.privacy_text), Modifier.padding(horizontal = 4.dp), Look.colors.text2)
        SectionTitle(stringResource(R.string.licences))
        Card {
            OpenRow(stringResource(R.string.licence_font), stringResource(R.string.licence_font_text), { licence = R.raw.archivo_ofl })
            Line()
            OpenRow(stringResource(R.string.licence_icons), stringResource(R.string.licence_icons_text), { licence = R.raw.lucide_isc })
        }
        if (version != null) Text(stringResource(R.string.version, version), Modifier.padding(horizontal = 4.dp), Look.colors.text3, style = Type.tiny)
    }
    if (licence != 0) Sheet(stringResource(R.string.licences), { licence = 0 }) {
        val text = remember { resources.openRawResource(licence).bufferedReader().use { it.readText() } }
        Text(text, Modifier.padding(horizontal = 4.dp), Look.colors.text2, style = Type.tiny)
    }
}
