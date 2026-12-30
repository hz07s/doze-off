package app.dozeoff.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.dozeoff.core.Actions
import app.dozeoff.core.AppClosing
import app.dozeoff.core.CloseMode
import app.dozeoff.core.Dnd
import app.dozeoff.core.Dozeoff
import app.dozeoff.core.Feature
import app.dozeoff.core.Goal
import app.dozeoff.core.Profile
import app.dozeoff.core.ProfileIcon
import app.dozeoff.core.Restore
import app.dozeoff.core.Saved
import app.dozeoff.core.Session
import app.dozeoff.core.Volume
import app.dozeoff.core.Warning
import app.dozeoff.core.WarningAlert
import app.dozeoff.ui.R
import app.dozeoff.ui.parts.ActionButton
import app.dozeoff.ui.parts.ActionKind
import app.dozeoff.ui.parts.Card
import app.dozeoff.ui.parts.Chip
import app.dozeoff.ui.parts.DurationChooser
import app.dozeoff.ui.parts.Glyph
import app.dozeoff.ui.parts.GoalChooser
import app.dozeoff.ui.parts.HourChooser
import app.dozeoff.ui.parts.Line
import app.dozeoff.ui.parts.Notice
import app.dozeoff.ui.parts.NoticeKind
import app.dozeoff.ui.parts.OpenRow
import app.dozeoff.ui.parts.Page
import app.dozeoff.ui.parts.PercentSlider
import app.dozeoff.ui.parts.RadioRow
import app.dozeoff.ui.parts.SectionTitle
import app.dozeoff.ui.parts.Segmented
import app.dozeoff.ui.parts.Sheet
import app.dozeoff.ui.parts.StepperRow
import app.dozeoff.ui.parts.SwitchRow
import app.dozeoff.ui.text.Ladder
import app.dozeoff.ui.text.Phrase
import app.dozeoff.ui.text.atClock
import app.dozeoff.ui.text.duration
import app.dozeoff.ui.text.label
import app.dozeoff.ui.text.phrase
import app.dozeoff.ui.text.reason
import app.dozeoff.ui.text.seconds
import app.dozeoff.ui.text.spokenDuration
import app.dozeoff.ui.text.text
import app.dozeoff.ui.theme.LocalClock24
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Shapes
import app.dozeoff.ui.theme.Type
import kotlinx.serialization.json.Json

private val ProfileSaver = Saver<Profile, String>(
    { Json.encodeToString(Profile.serializer(), it) }, { Json.decodeFromString(Profile.serializer(), it) },
)

/** What is open over the editor. */
private enum class Over { NONE, GOAL, LEAD, FADE, CLOSING, DND, TIMEOUT, RESTORE_AFTER, RESTORE_AT, LEAVING, CHOSEN_APPS, KEPT_APPS }

private const val MAX_LEAD = 60
private const val MAX_FADE = 60
private val EXTEND_CHOICES = listOf(5, 10, 15, 20, 30, 45, 60, 90)
private val TIMEOUTS = listOf(15, 30, 60, 120, 300, 600)

@Composable
internal fun EditorScreen(dozeoff: Dozeoff, saved: Saved, editedId: String?, newId: String?, onTestWarning: ((WarningAlert) -> Unit)?, back: () -> Unit) {
    val newName = stringResource(R.string.new_profile)
    val original = saved.profiles.firstOrNull { it.id == editedId }
    val first = remember { original ?: Profile(id = newId ?: editedId.orEmpty(), name = newName) }
    var draft by rememberSaveable(stateSaver = ProfileSaver) { mutableStateOf(first) }
    var over by rememberSaveable { mutableStateOf(Over.NONE) }
    val changed = draft != (original ?: Profile(id = draft.id, name = newName))
    val apps by produceState(emptyMap(), dozeoff) { value = dozeoff.installedApps().associate { it.packageName to it.label } }

    fun save() {
        dozeoff.saveProfile(draft.copy(name = draft.name.trim().ifEmpty { newName }))
        back()
    }
    fun leave() { if (changed) over = Over.LEAVING else back() }
    BackHandler(changed && over == Over.NONE) { over = Over.LEAVING }

    if (over == Over.CHOSEN_APPS || over == Over.KEPT_APPS) {
        val keeping = over == Over.KEPT_APPS
        AppPicker(
            dozeoff, stringResource(if (keeping) R.string.keep_apps else R.string.chosen_apps), stringResource(if (keeping) R.string.keep_apps_explained else R.string.chosen_apps_explained),
            draft.actions.closing.let { if (keeping) it.keep else it.packages },
            { set -> draft = draft.closing { if (keeping) it.copy(keep = set) else it.copy(packages = set) } }, keeping,
        ) { over = Over.NONE }
        return
    }

    Page(
        stringResource(if (original == null) R.string.new_profile else R.string.edit_profile), ::leave,
        dock = { ActionButton(stringResource(R.string.save), ::save, Modifier.fillMaxWidth(), ActionKind.MAIN, enabled = changed || original == null, height = 60.dp, style = Type.action) },
    ) {
        if ((saved.session as? Session.Running)?.profile?.id == draft.id) Notice(stringResource(R.string.editing_running))
        NameAndIcon(draft) { draft = it }
        TimeAndWarning(draft, dozeoff.unsupported, onTestWarning, { draft = it }) { over = it }
        WhatToDo(draft, dozeoff.unsupported, apps, { draft = draft.copy(actions = it) }) { over = it }
        RestoreSection(draft, { draft = draft.copy(restore = it) }) { over = it }
    }
    EditorSheets(over, draft, { draft = it }, ::save, back) { over = Over.NONE }
}

private fun Profile.closing(change: (AppClosing) -> AppClosing) = copy(actions = actions.copy(closing = change(actions.closing)))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NameAndIcon(draft: Profile, onChange: (Profile) -> Unit) {
    val name = rememberTextFieldState(draft.name)
    val current by rememberUpdatedState(draft)
    val change by rememberUpdatedState(onChange)
    LaunchedEffect(name) { snapshotFlow { name.text.toString() }.collect { if (it != current.name) change(current.copy(name = it)) } }
    SectionTitle(stringResource(R.string.section_name))
    Field(name, stringResource(R.string.name))
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(4.dp), Arrangement.spacedBy(4.dp)) {
        ProfileIcon.entries.forEach { icon ->
            val chosen = icon == draft.icon
            val label = stringResource(icon.label)
            val p = Look.colors
            Box(
                Modifier.size(52.dp).then(if (chosen) Modifier.background(p.accentSoft, Shapes.control).border(1.5.dp, p.accentText, Shapes.control) else Modifier).clip(Shapes.control)
                    .selectable(chosen, role = Role.RadioButton) { onChange(draft.copy(icon = icon)) }.semantics { contentDescription = label },
                Alignment.Center,
            ) { Glyph(icon.drawable, tint = if (chosen) p.accentText else p.text2, size = 22.dp) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimeAndWarning(draft: Profile, unsupported: Set<Feature>, onTestWarning: ((WarningAlert) -> Unit)?, onChange: (Profile) -> Unit, open: (Over) -> Unit) {
    val warning = draft.warning
    fun change(next: Warning) = onChange(draft.copy(warning = next))
    SectionTitle(stringResource(R.string.section_time))
    Card { OpenRow(stringResource(R.string.proposed_time), draft.goal.label(LocalClock24.current).text(), { open(Over.GOAL) }, icon = R.drawable.ic_clock) }

    SectionTitle(stringResource(R.string.section_warning))
    Card {
        MinutesStepper(R.string.ask_before, warning.leadMinutes, R.string.no_warning, 0, MAX_LEAD, { change(warning.copy(leadMinutes = it)) }, { open(Over.LEAD) }, stringResource(R.string.ask_before_explained))
        if (warning.leadMinutes > 0) {
            Line()
            Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.alert), style = Type.strong)
                Segmented(
                    listOf(stringResource(R.string.alert_silent), stringResource(R.string.alert_vibrate), stringResource(R.string.alert_sound)),
                    warning.alert.ordinal, { change(warning.copy(alert = WarningAlert.entries[it])) },
                )
                if (Feature.VIBRATION in unsupported && warning.alert == WarningAlert.VIBRATE) Notice(stringResource(Feature.VIBRATION.reason), kind = NoticeKind.WARN)
                if (onTestWarning != null) ActionButton(stringResource(R.string.test_warning), { onTestWarning(warning.alert) }, Modifier.align(Alignment.End), ActionKind.QUIET, R.drawable.ic_bell, height = 48.dp)
            }
            Line()
            Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                Explained(stringResource(R.string.extend_options), stringResource(R.string.extend_options_explained))
                FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                    (EXTEND_CHOICES + warning.extendOptions).distinct().sorted().forEach { minutes ->
                        val on = minutes in warning.extendOptions
                        Chip(duration(minutes).text(), on, {
                            val next = if (on) warning.extendOptions - minutes else (warning.extendOptions + minutes).sorted()
                            // One at least, or there would be nothing to answer with; and no more than what fits.
                            if (next.size in 1..4) change(warning.copy(extendOptions = next))
                        }, description = spokenDuration(minutes).text(), role = Role.Checkbox)
                    }
                }
            }
        }
    }
    if (warning.leadMinutes == 0) Notice(stringResource(R.string.no_warning_explained), kind = NoticeKind.WARN)

    if (Feature.VOLUME in unsupported) return
    SectionTitle(stringResource(R.string.section_fade))
    Card { MinutesStepper(R.string.fade, draft.fadeMinutes, R.string.no_fade, 0, MAX_FADE, { onChange(draft.copy(fadeMinutes = it)) }, { open(Over.FADE) }, stringResource(R.string.fade_explained)) }
}

@Composable
private fun MinutesStepper(title: Int, value: Int, none: Int, min: Int, max: Int, onChange: (Int) -> Unit, onExact: () -> Unit, detail: String? = null) {
    val off = stringResource(none)
    StepperRow(
        stringResource(title), if (value == 0) off else duration(value).text(), if (value == 0) off else spokenDuration(value).text(),
        onLess = if (value > min) ({ onChange(Ladder.down(value, min)) }) else null, onMore = if (value < max) ({ onChange(Ladder.up(value, max)) }) else null,
        onExact = onExact, detail = detail,
    )
}

private val CloseMode.label: Int
    get() = when (this) {
        CloseMode.NONE -> R.string.close_none
        CloseMode.ON_SCREEN -> R.string.close_on_screen
        CloseMode.USED -> R.string.close_used
        CloseMode.CHOSEN -> R.string.close_chosen
    }

@Composable
private fun appList(packages: Set<String>, apps: Map<String, String>, none: Int): String =
    if (packages.isEmpty()) stringResource(none)
    else Phrase.Listed(packages.map { apps[it] ?: it.substringAfterLast('.') }.sorted().map { Phrase.Raw(it) }).text()

@Composable
private fun WhatToDo(draft: Profile, unsupported: Set<Feature>, apps: Map<String, String>, onChange: (Actions) -> Unit, open: (Over) -> Unit) {
    val actions = draft.actions
    val closing = actions.closing
    SectionTitle(stringResource(R.string.section_sound_apps))
    Card {
        SwitchRow(stringResource(R.string.stop_media), actions.stopMedia, { onChange(actions.copy(stopMedia = it)) }, detail = stringResource(R.string.stop_media_explained), icon = R.drawable.ic_music)
        Line()
        OpenRow(stringResource(R.string.close_apps), stringResource(closing.mode.label), { open(Over.CLOSING) }, icon = R.drawable.ic_layout_grid)
        if (closing.mode == CloseMode.CHOSEN) {
            Line()
            OpenRow(stringResource(R.string.chosen_apps), appList(closing.packages, apps, R.string.none_chosen), { open(Over.CHOSEN_APPS) }, icon = R.drawable.ic_list)
        }
        // Whoever chooses the apps one by one already decides about these.
        if (closing.mode == CloseMode.ON_SCREEN || closing.mode == CloseMode.USED) {
            Line()
            SwitchRow(
                stringResource(R.string.keep_messaging), closing.keepMessaging, { onChange(actions.copy(closing = closing.copy(keepMessaging = it))) },
                detail = stringResource(R.string.keep_messaging_explained), icon = R.drawable.ic_message_circle,
            )
        }
        if (closing.mode != CloseMode.NONE) {
            Line()
            OpenRow(stringResource(R.string.keep_apps), appList(closing.keep, apps, R.string.none_kept), { open(Over.KEPT_APPS) }, icon = R.drawable.ic_shield_check)
        }
    }
    if (closing.mode != CloseMode.NONE) Notice(stringResource(R.string.close_limit))

    SectionTitle(stringResource(R.string.section_connections))
    Card {
        FeatureRow(Feature.WIFI, unsupported, R.string.turn_off_wifi, actions.wifiOff, { onChange(actions.copy(wifiOff = it)) }, null, R.drawable.ic_wifi_off)
        Line()
        FeatureRow(Feature.BLUETOOTH, unsupported, R.string.turn_off_bluetooth, actions.bluetoothOff, { onChange(actions.copy(bluetoothOff = it)) }, R.string.bluetooth_limit, R.drawable.ic_bluetooth_off)
        Line()
        SwitchRow(stringResource(R.string.turn_off_sync), actions.syncOff, { onChange(actions.copy(syncOff = it)) }, detail = stringResource(R.string.sync_explained), icon = R.drawable.ic_refresh_cw_off)
    }
    val bluetooth = actions.bluetoothOff && Feature.BLUETOOTH !in unsupported
    if (bluetooth && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) Notice(phrase(R.string.bluetooth_returns, atClock(5, 0, LocalClock24.current)).text())
    if (bluetooth && !actions.stopMedia) Notice(stringResource(R.string.bluetooth_speaker), kind = NoticeKind.WARN)

    SectionTitle(stringResource(R.string.section_quiet))
    Card { OpenRow(stringResource(R.string.dnd), stringResource(actions.dnd.label), { open(Over.DND) }, icon = R.drawable.ic_bell_off) }
    if (actions.dnd == Dnd.SILENCE) Notice(stringResource(R.string.silence_warning), kind = NoticeKind.DANGER)
    if (Feature.VOLUME in unsupported) Notice(stringResource(Feature.VOLUME.reason))
    else Card {
        Volume.entries.forEachIndexed { index, volume ->
            if (index > 0) Line()
            PercentRow(stringResource(volume.title), actions.volumes[volume], 0, { percent ->
                onChange(actions.copy(volumes = if (percent == null) actions.volumes - volume else actions.volumes + (volume to percent)))
            }, if (volume == Volume.ALARM) R.drawable.ic_clock else R.drawable.ic_volume_2)
        }
    }
    actions.volumes[Volume.ALARM]?.takeIf { Feature.VOLUME !in unsupported }?.let { Notice(stringResource(if (it == 0) R.string.alarm_zero_warning else R.string.alarm_warning), kind = if (it == 0) NoticeKind.DANGER else NoticeKind.WARN) }

    SectionTitle(stringResource(R.string.section_screen))
    Card {
        PercentRow(stringResource(R.string.brightness), actions.brightness, 0, { onChange(actions.copy(brightness = it)) }, R.drawable.ic_sun, stringResource(R.string.brightness_explained))
        Line()
        OpenRow(stringResource(R.string.timeout), actions.screenTimeoutSeconds?.let { seconds(it).text() } ?: stringResource(R.string.leave), { open(Over.TIMEOUT) }, icon = R.drawable.ic_timer_off)
        Line()
        SwitchRow(stringResource(R.string.go_home), actions.goHome, { onChange(actions.copy(goHome = it)) }, detail = stringResource(R.string.go_home_explained), icon = R.drawable.ic_house)
        Line()
        FeatureRow(Feature.LOCK_SCREEN, unsupported, R.string.lock_screen, actions.lockScreen, { onChange(actions.copy(lockScreen = it)) }, R.string.lock_screen_explained, R.drawable.ic_lock)
    }
}

/** A switch for something that not every phone has. What the profile asked for is kept, for when it is used on another one. */
@Composable
private fun FeatureRow(feature: Feature, unsupported: Set<Feature>, title: Int, checked: Boolean, onChange: (Boolean) -> Unit, detail: Int?, icon: Int) {
    val missing = feature in unsupported
    SwitchRow(stringResource(title), checked && !missing, onChange, detail = (if (missing) feature.reason else detail)?.let { stringResource(it) }, icon = icon, enabled = !missing)
}

private val Volume.title: Int
    get() = when (this) {
        Volume.MEDIA -> R.string.step_volume_media
        Volume.RING -> R.string.step_volume_ring
        Volume.NOTIFICATION -> R.string.step_volume_notification
        Volume.SYSTEM -> R.string.step_volume_system
        Volume.ALARM -> R.string.step_volume_alarm
    }

/** Not touched, or a percentage. */
@Composable
private fun PercentRow(title: String, value: Int?, initial: Int, onChange: (Int?) -> Unit, icon: Int, detail: String? = null) {
    // Turning it off and on again brings the same number back.
    var last by rememberSaveable { mutableIntStateOf(value ?: initial) }
    SwitchRow(title, value != null, { onChange(if (it) last else null) }, detail = if (value == null) stringResource(R.string.leave) else detail, icon = icon)
    if (value != null) PercentSlider(title, value, { last = it; onChange(it) }, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp))
}

@Composable
private fun RestoreSection(draft: Profile, onChange: (Restore) -> Unit, open: (Over) -> Unit) {
    val restore = draft.restore
    SectionTitle(stringResource(R.string.section_restore))
    Card(Modifier.selectableGroup()) {
        RadioRow(stringResource(R.string.restore_by_hand), restore == Restore.ByHand, { onChange(Restore.ByHand) }, detail = stringResource(R.string.restore_by_hand_explained))
        Line()
        RadioRow(stringResource(R.string.restore_after), restore is Restore.After, { if (restore !is Restore.After) onChange(Restore.After(8 * 60)) })
        if (restore is Restore.After) MinutesStepper(R.string.restore_after_time, restore.minutes, R.string.restore_after, 1, Goal.MAX_MINUTES, { onChange(Restore.After(it)) }, { open(Over.RESTORE_AFTER) })
        Line()
        RadioRow(stringResource(R.string.restore_at), restore is Restore.At, { if (restore !is Restore.At) onChange(Restore.At(7, 0)) })
        if (restore is Restore.At) OpenRow(stringResource(R.string.restore_at_time), atClock(restore.hour, restore.minute, LocalClock24.current).text(), { open(Over.RESTORE_AT) }, icon = R.drawable.ic_clock)
    }
    // With a fixed hour to finish, it is known without starting.
    if (draft.goal is Goal.At) LongRestore(draft, draft.goal, System.currentTimeMillis())
    Notice(stringResource(R.string.restore_explained))
}

@Composable
private fun EditorSheets(over: Over, draft: Profile, onChange: (Profile) -> Unit, onSave: () -> Unit, onDiscard: () -> Unit, onClosed: () -> Unit) {
    val actions = draft.actions
    when (over) {
        Over.NONE, Over.CHOSEN_APPS, Over.KEPT_APPS -> Unit
        Over.GOAL -> Sheet(stringResource(R.string.proposed_time), onClosed) { close ->
            GoalChooser(draft.goal, { System.currentTimeMillis() }, { onChange(draft.copy(goal = if (it is Goal.After) Goal.After(it.minutes.coerceAtLeast(1)) else it)) })
            DoneButton { close {} }
        }
        Over.LEAD -> MinutesSheet(R.string.ask_before, draft.warning.leadMinutes, 0..MAX_LEAD, { onChange(draft.copy(warning = draft.warning.copy(leadMinutes = it))) }, onClosed)
        Over.FADE -> MinutesSheet(R.string.fade, draft.fadeMinutes, 0..MAX_FADE, { onChange(draft.copy(fadeMinutes = it)) }, onClosed)
        Over.RESTORE_AFTER -> MinutesSheet(R.string.restore_after, (draft.restore as? Restore.After)?.minutes ?: 60, 1..Goal.MAX_MINUTES, { onChange(draft.copy(restore = Restore.After(it))) }, onClosed)
        Over.RESTORE_AT -> Sheet(stringResource(R.string.restore_at), onClosed) { close ->
            val at = draft.restore as? Restore.At ?: Restore.At(7, 0)
            HourChooser(at.hour, at.minute, { h, m -> onChange(draft.copy(restore = Restore.At(h, m))) })
            DoneButton { close {} }
        }
        Over.CLOSING -> ChoiceSheet(stringResource(R.string.close_apps), CloseMode.entries, actions.closing.mode, {
            stringResource(it.label) to when (it) {
                CloseMode.NONE -> null
                CloseMode.ON_SCREEN -> stringResource(R.string.close_on_screen_explained)
                CloseMode.USED -> stringResource(R.string.close_used_explained)
                CloseMode.CHOSEN -> stringResource(R.string.close_chosen_explained)
            }
        }, { mode -> onChange(draft.closing { it.copy(mode = mode) }) }, onClosed)
        Over.DND -> ChoiceSheet(stringResource(R.string.dnd), Dnd.entries, actions.dnd, {
            stringResource(it.label) to when (it) {
                Dnd.LEAVE -> null
                Dnd.PRIORITY -> stringResource(R.string.dnd_priority_explained)
                Dnd.ALARMS_ONLY -> stringResource(R.string.dnd_alarms_explained)
                Dnd.SILENCE -> stringResource(R.string.dnd_silence_explained)
            }
        }, { onChange(draft.copy(actions = actions.copy(dnd = it))) }, onClosed)
        Over.TIMEOUT -> ChoiceSheet(stringResource(R.string.timeout), listOf(null) + TIMEOUTS, actions.screenTimeoutSeconds, {
            (if (it == null) stringResource(R.string.leave) else seconds(it).text()) to null
        }, { onChange(draft.copy(actions = actions.copy(screenTimeoutSeconds = it))) }, onClosed)
        Over.LEAVING -> Sheet(stringResource(R.string.unsaved), onClosed) { close ->
            Text(stringResource(R.string.unsaved_explained), Modifier.padding(horizontal = 4.dp), Look.colors.text2)
            ActionButton(stringResource(R.string.save), { close(onSave) }, Modifier.fillMaxWidth(), ActionKind.MAIN, height = 60.dp, style = Type.action)
            ActionButton(stringResource(R.string.discard), { close(onDiscard) }, Modifier.fillMaxWidth(), ActionKind.DANGER)
            ActionButton(stringResource(R.string.keep_editing), { close {} }, Modifier.fillMaxWidth(), ActionKind.QUIET)
        }
    }
}

@Composable
private fun DoneButton(onClick: () -> Unit) = ActionButton(stringResource(R.string.done), onClick, Modifier.fillMaxWidth(), ActionKind.MAIN, height = 60.dp, style = Type.action)

@Composable
private fun MinutesSheet(title: Int, value: Int, range: IntRange, onChange: (Int) -> Unit, onClosed: () -> Unit) = Sheet(stringResource(title), onClosed) { close ->
    DurationChooser(value, { onChange(it.coerceIn(range)) })
    if (range.last < Goal.MAX_MINUTES) Text(phrase(R.string.at_most, duration(range.last)).text(), Modifier.padding(horizontal = 4.dp), Look.colors.text2)
    DoneButton { close {} }
}

@Composable
private fun <T> ChoiceSheet(title: String, options: List<T>, chosen: T, describe: @Composable (T) -> Pair<String, String?>, onChoose: (T) -> Unit, onClosed: () -> Unit) = Sheet(title, onClosed) { close ->
    Card(Modifier.selectableGroup()) {
        options.forEachIndexed { index, option ->
            if (index > 0) Line()
            val (name, detail) = describe(option)
            RadioRow(name, option == chosen, { onChoose(option); close {} }, detail = detail)
        }
    }
}
