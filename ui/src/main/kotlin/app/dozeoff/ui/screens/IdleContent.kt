package app.dozeoff.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dozeoff.core.Access
import app.dozeoff.core.Dozeoff
import app.dozeoff.core.Goal
import app.dozeoff.core.Profile
import app.dozeoff.core.Saved
import app.dozeoff.core.Session
import app.dozeoff.ui.Place
import app.dozeoff.ui.R
import app.dozeoff.ui.parts.ActionButton
import app.dozeoff.ui.parts.ActionKind
import app.dozeoff.ui.parts.Card
import app.dozeoff.ui.parts.Dock
import app.dozeoff.ui.parts.Frame
import app.dozeoff.ui.parts.Glyph
import app.dozeoff.ui.parts.GlyphButton
import app.dozeoff.ui.parts.GoalChooser
import app.dozeoff.ui.parts.Notice
import app.dozeoff.ui.parts.NoticeKind
import app.dozeoff.ui.parts.Panel
import app.dozeoff.ui.parts.TopBar
import app.dozeoff.ui.parts.rememberNow
import app.dozeoff.ui.text.Phrase
import app.dozeoff.ui.text.actionsSummary
import app.dozeoff.ui.text.alarmRisk
import app.dozeoff.ui.text.atClock
import app.dozeoff.ui.text.cannotAsk
import app.dozeoff.ui.text.changesSomething
import app.dozeoff.ui.text.duration
import app.dozeoff.ui.text.longRestore
import app.dozeoff.ui.text.lostWithout
import app.dozeoff.ui.text.minutesLeft
import app.dozeoff.ui.text.missingAccess
import app.dozeoff.ui.text.onDay
import app.dozeoff.ui.text.phrase
import app.dozeoff.ui.text.restoreProblem
import app.dozeoff.ui.text.restoreSummary
import app.dozeoff.ui.text.text
import app.dozeoff.ui.text.warningSummary
import app.dozeoff.ui.text.within
import app.dozeoff.ui.theme.Depth
import app.dozeoff.ui.theme.LocalClock24
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Shapes
import app.dozeoff.ui.theme.Type
import app.dozeoff.ui.theme.depth
import java.time.ZoneId
import kotlinx.serialization.json.Json

internal val GoalSaver = Saver<Goal?, String>(
    { goal -> goal?.let { Json.encodeToString(Goal.serializer(), it) }.orEmpty() },
    { text -> if (text.isEmpty()) null else Json.decodeFromString(Goal.serializer(), text) },
)

/** In two panes the time is on the other side, so the buttons can take more. */
internal const val WIDE_DOCK = .75f

/** Low and wide, like a phone lying down, or a tablet: the time on one side and the rest on the other. */
@Composable
internal fun isWide(): Boolean = with(LocalDensity.current) {
    val size = LocalWindowInfo.current.containerSize
    val (width, height) = size.width.toDp() to size.height.toDp()
    (width >= 560.dp && height < 480.dp) || (width >= 840.dp && width > height)
}

@Composable
internal fun IdleContent(dozeoff: Dozeoff, saved: Saved, report: Session.Finished?, go: (String) -> Unit, onOpenReport: () -> Unit) {
    val now by rememberNow()
    val zone = ZoneId.systemDefault()
    val haptics = LocalHapticFeedback.current
    var chosenId by rememberSaveable { mutableStateOf(saved.settings.lastProfileId) }
    val profile = saved.profiles.firstOrNull { it.id == chosenId } ?: saved.profiles.firstOrNull()
    val here = profile?.within(dozeoff.unsupported)
    // Only for tonight: the profile keeps its own time. null: the one of the profile.
    var tonight by rememberSaveable(stateSaver = GoalSaver) { mutableStateOf<Goal?>(null) }
    val goal = tonight ?: profile?.goal ?: Goal.After(45)
    val possible = goal !is Goal.After || goal.minutes > 0
    val access by dozeoff.access.collectAsStateWithLifecycle()
    val mute = profile != null && cannotAsk(profile, access)

    val lastSession: @Composable () -> Unit = { if (report != null) LastSession(dozeoff, report, onOpenReport) }
    val profiles: @Composable () -> Unit = {
        ProfileStrip(saved.profiles, profile?.id, { chosenId = it.id; tonight = null }) { go(Place.PROFILES) }
        // The button is below, in the place of the one that starts.
        if (mute) Notice(stringResource(R.string.cannot_ask), kind = NoticeKind.WARN)
    }
    val chooser: @Composable () -> Unit = { GoalChooser(goal, { System.currentTimeMillis() }, { tonight = it }) }
    val summary: @Composable () -> Unit = {
        if (here != null) {
            val missing = missingAccess(here, access).filterNot { mute && it == Access.NOTIFICATIONS }
            if (missing.isNotEmpty()) {
                Notice(phrase(R.string.missing_access, lostWithout(missing, here)).text(), kind = NoticeKind.WARN) {
                    ActionButton(
                        stringResource(if (missing.size == 1) R.string.give_access else R.string.see_access),
                        { if (missing.size == 1) dozeoff.requestAccessOrExplain(missing.first(), go) else go(Place.ACCESS) }, kind = ActionKind.QUIET, height = 48.dp,
                    )
                }
            }
            val total = if (goal is Goal.After) goal.minutes else minutesLeft(now, goal.endFrom(now, zone))
            LongRestore(here, goal, now)
            ProfileSummary(here, total, goal.endFrom(now, zone), now) { go(Place.edit(here.id)) }
        }
    }
    val dock: @Composable ColumnScope.() -> Unit = {
        val end = goal.endFrom(now, zone)
        val line = when {
            profile == null -> phrase(R.string.no_profiles)
            mute -> phrase(R.string.allow_first)
            !possible -> phrase(R.string.choose_a_minute)
            goal is Goal.After -> phrase(R.string.will_end, atClock(end, zone, LocalClock24.current))
            else -> phrase(R.string.will_end_in, duration(minutesLeft(now, end)))
        }
        Text(line.text(), Modifier.fillMaxWidth(), style = Type.section, textAlign = TextAlign.Center)
        if (profile == null) {
            ActionButton(stringResource(R.string.create_profile), { go(Place.new()) }, Modifier.fillMaxWidth(), ActionKind.MAIN, height = 64.dp, style = Type.action)
        } else if (mute) {
            ActionButton(stringResource(R.string.allow_notifications), { dozeoff.requestAccess(Access.NOTIFICATIONS) }, Modifier.fillMaxWidth(), ActionKind.MAIN, height = 64.dp, style = Type.action)
        } else {
            ActionButton(
                stringResource(R.string.start),
                { haptics.performHapticFeedback(HapticFeedbackType.Confirm); tonight = null; dozeoff.start(profile, goal) },
                Modifier.fillMaxWidth(), ActionKind.MAIN, enabled = possible, height = 64.dp, style = Type.action,
            )
        }
    }
    val bar: @Composable () -> Unit = {
        TopBar(stringResource(R.string.brand_name)) { GlyphButton(R.drawable.ic_settings, stringResource(R.string.settings), { go(Place.SETTINGS) }) }
    }

    if (isWide()) {
        Frame(maxWidth = 1000.dp) {
            Row(Modifier.fillMaxSize()) {
                Panel(Modifier.weight(1f).padding(top = 8.dp, bottom = 8.dp)) { Scrolling { chooser() } }
                Column(Modifier.weight(1f)) {
                    bar()
                    Panel(Modifier.weight(1f)) { Scrolling { lastSession(); profiles(); summary() } }
                    Dock(WIDE_DOCK, dock)
                }
            }
        }
    } else {
        Frame {
            bar()
            Panel(Modifier.weight(1f)) { Scrolling { lastSession(); profiles(); chooser(); summary() } }
            Dock(content = dock)
        }
    }
}

@Composable
internal fun Scrolling(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp, horizontal = 12.dp), Arrangement.spacedBy(14.dp), content = content)

@Composable
private fun ProfileStrip(profiles: List<Profile>, chosen: String?, onChoose: (Profile) -> Unit, onManage: () -> Unit) {
    val list = rememberLazyListState((profiles.indexOfFirst { it.id == chosen } - 1).coerceAtLeast(0))
    // Up to the edge of the panel, so that it is clear that there is more.
    LazyRow(Modifier.bleed(12.dp), list, PaddingValues(horizontal = 12.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(profiles, key = { it.id }) { profile ->
            val selected = profile.id == chosen
            Tile(profile.icon.drawable, profile.name, selected, Modifier.selectable(selected, role = Role.RadioButton) { onChoose(profile) })
        }
        item(key = "manage") { Tile(R.drawable.ic_sliders_horizontal, stringResource(R.string.profiles), null, Modifier.clickable(role = Role.Button, onClick = onManage)) }
    }
}

private fun Modifier.bleed(by: Dp) = layout { measurable, constraints ->
    val extra = by.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-by.roundToPx(), 0) }
}

/** `selected` null: it is not a profile but the way to all of them. */
@Composable
private fun Tile(icon: Int, name: String, selected: Boolean?, press: Modifier) {
    val p = Look.colors
    val look = when (selected) {
        true -> Modifier.background(p.accentSoft, Shapes.card).border(1.5.dp, p.accentText, Shapes.card)
        false -> Modifier.depth(Depth.LIFT, Shapes.card)
        null -> Modifier.border(1.dp, p.line, Shapes.card)
    }
    Column(
        look.clip(Shapes.card).then(press).widthIn(min = 88.dp, max = 168.dp).heightIn(min = 76.dp).padding(horizontal = 14.dp, vertical = 12.dp),
        Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Glyph(icon, tint = if (selected == true) p.accentText else p.text2, size = 22.dp)
        Text(name, color = if (selected == null) p.text2 else p.text, style = Type.label, maxLines = 2)
    }
}

@Composable
private fun ProfileSummary(profile: Profile, minutes: Int, end: Long, now: Long, onEdit: () -> Unit) {
    Card(padding = PaddingValues(start = 16.dp, top = 4.dp, end = 4.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.when_time_comes), Modifier.weight(1f), style = Type.strong)
            ActionButton(stringResource(R.string.edit), onEdit, kind = ActionKind.QUIET, height = 48.dp, description = stringResource(R.string.edit_named, profile.name))
        }
        Plan(profile, minutes, end, now, Modifier.padding(end = 12.dp))
    }
}

/** A nap with the hour of the mornings would leave the phone changed until the next day. */
@Composable
internal fun LongRestore(profile: Profile, goal: Goal, now: Long) {
    val zone = ZoneId.systemDefault()
    val end = goal.endFrom(now, zone)
    val hours = longRestore(profile.restore, end, zone) ?: return
    if (!profile.actions.changesSomething()) return
    val back = onDay(profile.restore.timeFrom(end, zone) ?: return, now, zone, LocalClock24.current)
    Notice(phrase(R.string.long_restore, duration(hours * 60), back).text(), kind = NoticeKind.WARN)
}

/** What a profile will do, in short lines. */
@Composable
internal fun Plan(profile: Profile, minutes: Int, end: Long, now: Long, modifier: Modifier = Modifier, warning: Phrase? = warningSummary(profile.warning, minutes)) {
    Column(modifier, Arrangement.spacedBy(10.dp)) {
        PlanLine(profile.icon.drawable, actionsSummary(profile.actions))
        alarmRisk(profile.actions)?.let { PlanLine(R.drawable.ic_triangle_alert, it, Look.colors.warn) }
        if (profile.fadeMinutes > 0) PlanLine(R.drawable.ic_volume_1, phrase(R.string.fade_summary, duration(minOf(profile.fadeMinutes, minutes.coerceAtLeast(1)))))
        if (warning != null) PlanLine(if (profile.warning.leadMinutes > 0) R.drawable.ic_bell else R.drawable.ic_bell_off, warning)
        if (profile.actions.changesSomething()) PlanLine(R.drawable.ic_undo_2, restoreSummary(profile.restore, end, now, ZoneId.systemDefault(), LocalClock24.current))
    }
}

@Composable
internal fun PlanLine(icon: Int, text: Phrase, tone: Color = Look.colors.text3) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Glyph(icon, Modifier.padding(top = 1.dp), tone, 18.dp)
        Text(text.text(), color = if (tone == Look.colors.warn) tone else Look.colors.text2)
    }
}

/** The last session, while there is something that can be done about it. */
@Composable
private fun LastSession(dozeoff: Dozeoff, report: Session.Finished, onOpen: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val h24 = LocalClock24.current
    Card(padding = PaddingValues(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 4.dp)) {
        Row {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(phrase(if (report.cutShort) R.string.last_stopped else R.string.last_ended, report.profile.name, atClock(report.finishedAt, zone, h24)).text(), style = Type.strong)
                restoreLine(report, zone, h24)?.let { Text(it.text(), color = Look.colors.text2) }
            }
            if (report.restoreAt == null) GlyphButton(R.drawable.ic_x, stringResource(R.string.forget_last), { dozeoff.dismiss() })
        }
        FlowRow(Modifier.fillMaxWidth(), Arrangement.End) {
            if (!report.cutShort) ActionButton(stringResource(R.string.see_report), onOpen, kind = ActionKind.QUIET, height = 48.dp)
            if (report.canRestore && report.restoringAt == null) ActionButton(stringResource(R.string.restore_now), { dozeoff.restoreNow() }, kind = ActionKind.QUIET, height = 48.dp)
        }
    }
}

/** When what was changed goes back, or when it did. */
internal fun restoreLine(report: Session.Finished, zone: ZoneId, h24: Boolean, now: Long = System.currentTimeMillis()): Phrase? {
    val restoreAt = report.restoreAt
    val restoredAt = report.restoredAt
    val problem = report.restoreProblem()
    return when {
        report.restoringAt != null -> phrase(R.string.restoring)
        problem != null -> problem
        restoredAt != null -> phrase(R.string.restored_at, atClock(restoredAt, zone, h24))
        !report.canRestore -> null
        restoreAt != null -> phrase(R.string.restores_at, onDay(restoreAt, now, zone, h24))
        else -> phrase(R.string.restores_by_hand)
    }
}
