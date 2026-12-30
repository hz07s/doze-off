package app.dozeoff.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dozeoff.core.Access
import app.dozeoff.core.AccessState
import app.dozeoff.core.Dozeoff
import app.dozeoff.core.Profile
import app.dozeoff.core.Saved
import app.dozeoff.core.WarningAlert
import app.dozeoff.core.requiredAccess
import app.dozeoff.ui.R
import app.dozeoff.ui.parts.ActionButton
import app.dozeoff.ui.parts.ActionKind
import app.dozeoff.ui.parts.Card
import app.dozeoff.ui.parts.Glyph
import app.dozeoff.ui.parts.Line
import app.dozeoff.ui.parts.Notice
import app.dozeoff.ui.parts.Page
import app.dozeoff.ui.parts.SectionTitle
import app.dozeoff.ui.parts.Sheet
import app.dozeoff.ui.text.label
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Type

private val Access.icon: Int
    get() = when (this) {
        Access.NOTIFICATIONS -> R.drawable.ic_bell
        Access.DND -> R.drawable.ic_bell_off
        Access.WRITE_SETTINGS -> R.drawable.ic_sun
        Access.ACCESSIBILITY -> R.drawable.ic_accessibility
        Access.BATTERY -> R.drawable.ic_battery
        Access.AUTOSTART -> R.drawable.ic_rocket
    }

private val Access.purpose: Int
    get() = when (this) {
        Access.NOTIFICATIONS -> R.string.purpose_notifications
        Access.DND -> R.string.purpose_dnd
        Access.WRITE_SETTINGS -> R.string.purpose_write_settings
        Access.ACCESSIBILITY -> R.string.purpose_accessibility
        Access.BATTERY -> R.string.purpose_battery
        Access.AUTOSTART -> R.string.purpose_autostart
    }

@Composable
internal fun AccessScreen(dozeoff: Dozeoff, saved: Saved, onTestWarning: ((WarningAlert) -> Unit)?, back: () -> Unit) {
    val access by dozeoff.access.collectAsStateWithLifecycle()
    // It is written for the state of the phone: it is read again when a permission changes.
    val guide = remember(dozeoff, access) { dozeoff.brandGuide() }
    Page(stringResource(R.string.access), back) {
        Text(stringResource(R.string.access_intro), Modifier.padding(horizontal = 4.dp), Look.colors.text2)
        AccessCard(dozeoff, Access.entries.filter { access[it] != null && access[it] != AccessState.NOT_NEEDED }, access, saved.profiles)
        if (onTestWarning != null) {
            // The way of the profile that is used, which is the one that has to be noticed.
            val used = saved.profiles.firstOrNull { it.id == saved.settings.lastProfileId } ?: saved.profiles.firstOrNull()
            SectionTitle(stringResource(R.string.test_warning))
            Notice(stringResource(R.string.test_warning_explained)) {
                ActionButton(stringResource(R.string.test_warning), { onTestWarning(used?.warning?.alert ?: WarningAlert.VIBRATE) }, kind = ActionKind.QUIET, icon = R.drawable.ic_bell, height = 48.dp)
            }
        }
        if (guide.isNotEmpty()) {
            SectionTitle(stringResource(R.string.brand_guide))
            Text(stringResource(R.string.brand_guide_explained), Modifier.padding(horizontal = 4.dp), Look.colors.text2)
            Card {
                guide.forEachIndexed { index, step ->
                    if (index > 0) Line()
                    Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = if (step.canOpen) 0.dp else 12.dp)) {
                        Row(Modifier.padding(end = 12.dp), Arrangement.spacedBy(14.dp)) {
                            Text("${index + 1}", color = Look.colors.text3, style = Type.strong)
                            Text(step.text, Modifier.weight(1f))
                        }
                        if (step.canOpen) ActionButton(stringResource(R.string.open), { dozeoff.openGuide(index) }, Modifier.align(Alignment.End), ActionKind.QUIET, height = 48.dp)
                    }
                }
            }
        }
    }
}

/** `profiles`: to say who uses each one. */
@Composable
internal fun AccessCard(dozeoff: Dozeoff, shown: List<Access>, access: Map<Access, AccessState>, profiles: List<Profile>) {
    var explaining by rememberSaveable { mutableStateOf(false) }
    Card {
        shown.forEachIndexed { index, one ->
            if (index > 0) Line()
            AccessRow(one, access[one] ?: AccessState.UNKNOWN, profiles.filter { one in it.requiredAccess() }, all = profiles.size) {
                if (one == Access.ACCESSIBILITY) explaining = true else dozeoff.requestAccess(one)
            }
        }
    }
    if (explaining) AccessibilitySheet({ explaining = false }) { dozeoff.requestAccess(Access.ACCESSIBILITY) }
}

@Composable
private fun AccessRow(access: Access, state: AccessState, users: List<Profile>, all: Int, onAsk: () -> Unit) {
    val p = Look.colors
    val (icon, tone, word) = when (state) {
        AccessState.GRANTED, AccessState.NOT_NEEDED -> Triple(R.drawable.ic_check, p.ok, R.string.granted)
        AccessState.MISSING -> Triple(R.drawable.ic_triangle_alert, p.warn, R.string.not_granted)
        AccessState.UNKNOWN -> Triple(R.drawable.ic_info, p.text2, R.string.unknown_state)
    }
    val done = state == AccessState.GRANTED
    // A long state, or a large font, leaves no room for both in the same line.
    val below = state == AccessState.UNKNOWN || LocalDensity.current.fontScale > 1.3f
    val button = @Composable { modifier: Modifier ->
        ActionButton(stringResource(if (state == AccessState.UNKNOWN) R.string.open else R.string.give_access), onAsk, modifier, ActionKind.QUIET, height = 48.dp)
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 14.dp, bottom = if (done) 14.dp else 4.dp), Arrangement.spacedBy(14.dp)) {
        Glyph(access.icon, Modifier.padding(top = 2.dp), p.text2)
        Column(Modifier.weight(1f)) {
            Column(Modifier.padding(end = 12.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(2.dp)) {
                Text(stringResource(access.label), style = Type.strong)
                Text(stringResource(access.purpose), color = p.text2)
                if (users.size in 1..<all) Text(stringResource(R.string.used_by, users.joinToString(", ") { it.name }), color = p.text3, style = Type.tiny)
                if (users.isEmpty() && all > 0) Text(stringResource(R.string.used_by_none), color = p.text3, style = Type.tiny)
            }
            Row(Modifier.fillMaxWidth().padding(top = if (done) 6.dp else 0.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Glyph(icon, tint = tone, size = 16.dp)
                Text(stringResource(word), Modifier.weight(1f), tone, style = Type.label)
                if (!done && !below) button(Modifier)
            }
            if (!done && below) button(Modifier.align(Alignment.End))
        }
    }
}

/** What the permission really allows and what this app does with it, before Android shows its own warning. */
@Composable
private fun AccessibilitySheet(onClosed: () -> Unit, onOpen: () -> Unit) = Sheet(stringResource(R.string.accessibility_title), onClosed) { close ->
    Column(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.accessibility_why), color = Look.colors.text2)
        Explained(stringResource(R.string.accessibility_does), stringResource(R.string.accessibility_does_text))
        Explained(stringResource(R.string.accessibility_honest), stringResource(R.string.accessibility_honest_text))
        Explained(stringResource(R.string.accessibility_steps), stringResource(R.string.accessibility_steps_text))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Explained(stringResource(R.string.restricted), stringResource(R.string.restricted_text))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) Explained(stringResource(R.string.advanced_protection), stringResource(R.string.advanced_protection_text))
    }
    ActionButton(stringResource(R.string.open_settings), { close(onOpen) }, Modifier.fillMaxWidth(), ActionKind.MAIN, height = 60.dp, style = Type.action)
    ActionButton(stringResource(R.string.not_now), { close {} }, Modifier.fillMaxWidth(), ActionKind.QUIET)
}
