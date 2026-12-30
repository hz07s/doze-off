package app.dozeoff.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dozeoff.core.Access
import app.dozeoff.core.AccessState
import app.dozeoff.core.CloseMode
import app.dozeoff.core.Dozeoff
import app.dozeoff.core.Goal
import app.dozeoff.core.MissedCause
import app.dozeoff.core.Profile
import app.dozeoff.core.Session
import app.dozeoff.ui.Place
import app.dozeoff.ui.R
import app.dozeoff.ui.parts.ActionButton
import app.dozeoff.ui.parts.ActionKind
import app.dozeoff.ui.parts.Card
import app.dozeoff.ui.parts.ConfirmSheet
import app.dozeoff.ui.parts.Countdown
import app.dozeoff.ui.parts.Dock
import app.dozeoff.ui.parts.EvenGrid
import app.dozeoff.ui.parts.Frame
import app.dozeoff.ui.parts.Glyph
import app.dozeoff.ui.parts.GlyphButton
import app.dozeoff.ui.parts.GoalChooser
import app.dozeoff.ui.parts.Line
import app.dozeoff.ui.parts.Notice
import app.dozeoff.ui.parts.NoticeKind
import app.dozeoff.ui.parts.Panel
import app.dozeoff.ui.parts.Sheet
import app.dozeoff.ui.parts.TimeRuler
import app.dozeoff.ui.parts.TopBar
import app.dozeoff.ui.parts.rememberNow
import app.dozeoff.ui.text.Phrase
import app.dozeoff.ui.text.ReportRow
import app.dozeoff.ui.text.actionsSummary
import app.dozeoff.ui.text.alarmRisk
import app.dozeoff.ui.text.atClock
import app.dozeoff.ui.text.duration
import app.dozeoff.ui.text.minutesLeft
import app.dozeoff.ui.text.phrase
import app.dozeoff.ui.text.reportRows
import app.dozeoff.ui.text.restoreProblem
import app.dozeoff.ui.text.spokenDuration
import app.dozeoff.ui.text.text
import app.dozeoff.ui.text.within
import app.dozeoff.ui.theme.LocalClock24
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Type
import java.time.ZoneId

@Composable
private fun HomeBar(go: (String) -> Unit) = TopBar(stringResource(R.string.brand_name)) {
    GlyphButton(R.drawable.ic_sliders_horizontal, stringResource(R.string.profiles), { go(Place.PROFILES) })
    GlyphButton(R.drawable.ic_settings, stringResource(R.string.settings), { go(Place.SETTINGS) })
}

/** One pane, or two when the phone lies down. */
@Composable
private fun TwoPanes(bar: @Composable () -> Unit, main: @Composable ColumnScope.() -> Unit, more: @Composable ColumnScope.() -> Unit, dock: @Composable ColumnScope.() -> Unit) {
    if (isWide()) {
        Frame(maxWidth = 1000.dp) {
            Row(Modifier.fillMaxSize()) {
                Panel(Modifier.weight(1f).padding(vertical = 8.dp)) { Scrolling(main) }
                Column(Modifier.weight(1f)) {
                    bar()
                    Panel(Modifier.weight(1f)) { Scrolling(more) }
                    Dock(WIDE_DOCK, dock)
                }
            }
        }
    } else {
        Frame {
            bar()
            Panel(Modifier.weight(1f)) { Scrolling { main(); more() } }
            Dock(content = dock)
        }
    }
}

@Composable
internal fun RunningContent(dozeoff: Dozeoff, running: Session.Running, go: (String) -> Unit) {
    val now by rememberNow()
    val zone = ZoneId.systemDefault()
    val h24 = LocalClock24.current
    var changing by rememberSaveable { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(false) }

    TwoPanes(
        bar = { HomeBar(go) },
        main = {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                Glyph(running.profile.icon.drawable, tint = Look.colors.text2)
                Text(running.profile.name, color = Look.colors.text2, style = Type.section)
            }
            Countdown(now, running.endAt, alone = isWide())
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(phrase(R.string.ends, atClock(running.endAt, zone, h24)).text(), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.section, textAlign = TextAlign.Center)
                ActionButton(stringResource(R.string.change), { changing = true }, kind = ActionKind.QUIET, height = 48.dp, description = stringResource(R.string.change_end))
            }
            TimeRuler(running, now, Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
        },
        more = {
            Card(padding = PaddingValues(16.dp)) {
                val asks = running.warnAt?.let { phrase(R.string.will_ask, atClock(it, zone, h24)) }
                    ?: phrase(if (running.profile.warning.leadMinutes > 0) R.string.already_asked else R.string.warning_none)
                Plan(running.profile.within(dozeoff.unsupported), minutesLeft(running.startedAt, running.endAt), running.endAt, now, warning = asks)
            }
        },
        dock = {
            ExtendButtons(running.profile.warning.extendOptions) { dozeoff.extend(it) }
            AnswerRow(onCancel = { dozeoff.cancel() }, cancel = stringResource(R.string.cancel), onFinish = { confirming = true })
        },
    )

    if (changing) ChangeEnd(running, onClosed = { changing = false }) { dozeoff.moveEnd(it) }
    if (confirming) ConfirmFinish(running.profile.within(dozeoff.unsupported), onClosed = { confirming = false }) { dozeoff.finishNow() }
}

@Composable
private fun ExtendButtons(options: List<Int>, onExtend: (Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val labels = options.map { phrase(R.string.plus, duration(it)).text() }
    EvenGrid(labels) { index, cell ->
        ActionButton(
            labels[index], { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onExtend(options[index]) },
            cell, height = 56.dp, description = phrase(R.string.extend_spoken, spokenDuration(options[index])).text(), padding = 6.dp,
        )
    }
}

@Composable
private fun AnswerRow(onCancel: () -> Unit, cancel: String, onFinish: () -> Unit) {
    val finish = stringResource(R.string.finish_now)
    EvenGrid(listOf(cancel, finish), around = 52.dp) { index, cell ->
        if (index == 0) ActionButton(cancel, onCancel, cell, ActionKind.QUIET, padding = 6.dp)
        else ActionButton(finish, onFinish, cell, icon = R.drawable.ic_power, padding = 6.dp)
    }
}

@Composable
private fun ConfirmFinish(profile: Profile, onClosed: () -> Unit, onConfirm: () -> Unit) = ConfirmSheet(
    stringResource(R.string.finish_now_title), actionsSummary(profile.actions).text(), stringResource(R.string.finish_now_confirm), onConfirm, onClosed,
)

@Composable
private fun ChangeEnd(running: Session.Running, onClosed: () -> Unit, onChange: (Goal) -> Unit) {
    var goal by rememberSaveable(stateSaver = GoalSaver) { mutableStateOf<Goal?>(Goal.After(minutesLeft(System.currentTimeMillis(), running.endAt).coerceAtLeast(1))) }
    Sheet(stringResource(R.string.change_end), onClosed) { close ->
        val now by rememberNow()
        val chosen = goal ?: return@Sheet
        GoalChooser(chosen, { System.currentTimeMillis() }, { goal = it })
        Text(phrase(R.string.will_end, atClock(chosen.endFrom(now, ZoneId.systemDefault()), ZoneId.systemDefault(), LocalClock24.current)).text(), Modifier.fillMaxWidth(), style = Type.section, textAlign = TextAlign.Center)
        ActionButton(stringResource(R.string.change), { close { onChange(chosen) } }, Modifier.fillMaxWidth(), ActionKind.MAIN, enabled = chosen !is Goal.After || chosen.minutes > 0, height = 60.dp, style = Type.action)
    }
}

/** The question. What is most likely to be wanted by somebody who answers, more time, is the big button. */
@Composable
internal fun QuestionContent(dozeoff: Dozeoff, running: Session.Running) {
    val now by rememberNow()
    var confirming by rememberSaveable { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val end = atClock(running.endAt, ZoneId.systemDefault(), LocalClock24.current)
    TwoPanes(
        bar = { TopBar(phrase(R.string.question_bar, running.profile.name).text()) },
        main = {
            Text(stringResource(R.string.question), Modifier.fillMaxWidth().padding(top = 8.dp).semantics { heading(); liveRegion = LiveRegionMode.Assertive }, style = Type.display, textAlign = TextAlign.Center)
            Countdown(now, running.endAt, alone = isWide())
            Text(phrase(R.string.question_explained, end).text(), Modifier.fillMaxWidth(), style = Type.section, textAlign = TextAlign.Center)
        },
        more = {
            Card(padding = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PlanLine(running.profile.icon.drawable, actionsSummary(running.profile.within(dozeoff.unsupported).actions))
                    alarmRisk(running.profile.actions)?.let { PlanLine(R.drawable.ic_triangle_alert, it, Look.colors.warn) }
                }
            }
        },
        dock = {
            val options = running.profile.warning.extendOptions
            options.firstOrNull()?.let { first ->
                ActionButton(
                    phrase(R.string.keep_going, duration(first)).text(), { haptics.performHapticFeedback(HapticFeedbackType.Confirm); dozeoff.extend(first) },
                    Modifier.fillMaxWidth(), ActionKind.MAIN, height = 68.dp, style = Type.action,
                    description = phrase(R.string.extend_spoken, spokenDuration(first)).text(),
                )
            }
            if (options.size > 1) ExtendButtons(options.drop(1)) { dozeoff.extend(it) }
            AnswerRow(onCancel = { dozeoff.cancel() }, cancel = stringResource(R.string.cancel_tonight), onFinish = { confirming = true })
        },
    )
    if (confirming) ConfirmFinish(running.profile.within(dozeoff.unsupported), onClosed = { confirming = false }) { dozeoff.finishNow() }
}

@Composable
internal fun ExecutingContent(dozeoff: Dozeoff, session: Session.Executing) = Frame {
    TopBar(stringResource(R.string.brand_name))
    Panel(Modifier.weight(1f)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Glyph(session.running.profile.icon.drawable, tint = Look.colors.text2, size = 32.dp)
            Text(stringResource(R.string.executing), style = Type.display, textAlign = TextAlign.Center)
            if (session.running.profile.actions.closing.mode != CloseMode.NONE) Text(stringResource(R.string.executing_apps), color = Look.colors.text2, textAlign = TextAlign.Center)
            Text(stringResource(R.string.executing_explained), color = Look.colors.text2, textAlign = TextAlign.Center)
        }
    }
    Dock {
        // Whoever reads this is awake: going on is the likely answer.
        session.running.profile.warning.extendOptions.firstOrNull()?.let { minutes ->
            ActionButton(phrase(R.string.keep_going, duration(minutes)).text(), { dozeoff.extend(minutes) }, Modifier.fillMaxWidth(), ActionKind.MAIN, height = 64.dp, style = Type.action)
        }
        ActionButton(stringResource(R.string.stop), { dozeoff.cancel() }, Modifier.fillMaxWidth(), height = 56.dp)
    }
}

@Composable
internal fun ReportContent(dozeoff: Dozeoff, finished: Session.Finished, go: (String) -> Unit, onRead: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val h24 = LocalClock24.current
    val names by produceState(emptyMap(), finished) { value = dozeoff.installedApps().associate { it.packageName to it.label } }
    val rows = reportRows(finished) { names[it] ?: it.substringAfterLast('.') }
    val failed = rows.count { !it.ok }
    TwoPanes(
        bar = { TopBar(stringResource(R.string.brand_name)) },
        main = {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp)) {
                Text(phrase(R.string.ended, atClock(finished.finishedAt, zone, h24)).text(), Modifier.semantics { heading() }, style = Type.display)
                Text(
                    when {
                        finished.interrupted -> stringResource(R.string.report_interrupted)
                        rows.isEmpty() -> stringResource(R.string.does_nothing_done)
                        failed == 0 -> stringResource(R.string.report_all_good)
                        else -> Phrase.Many(R.plurals.report_some_failed, failed).text()
                    },
                    color = Look.colors.text2,
                )
            }
            restoreLine(finished, zone, h24)?.let { line ->
                Notice(line.text(), kind = if (finished.restoreProblem() == null) NoticeKind.INFO else NoticeKind.WARN) {
                    if (finished.canRestore && finished.restoringAt == null) ActionButton(stringResource(R.string.restore_now), { dozeoff.restoreNow() }, kind = ActionKind.QUIET, height = 48.dp)
                }
            }
        },
        more = {
            if (rows.isNotEmpty()) {
                Card {
                    // What went wrong goes first: it is the only part that asks for something.
                    rows.sortedBy { it.ok }.forEachIndexed { index, row ->
                        if (index > 0) Line()
                        ReportLine(row) { dozeoff.requestAccessOrExplain(it, go) }
                    }
                }
            }
        },
        dock = {
            ActionButton(
                stringResource(R.string.done), {
                    onRead()
                    // What can still be put back by hand stays at hand on the first screen.
                    if (!finished.canRestore) dozeoff.dismiss()
                },
                Modifier.fillMaxWidth(), ActionKind.MAIN, height = 64.dp, style = Type.action,
            )
        },
    )
}

@Composable
private fun ReportLine(row: ReportRow, onFix: (Access) -> Unit) {
    val p = Look.colors
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = if (row.fix == null) 12.dp else 0.dp)) {
        Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp)) {
            Glyph(row.icon, Modifier.padding(top = 2.dp), p.text2)
            Column(Modifier.weight(1f)) {
                Text(row.title.text(), style = Type.strong)
                Text(row.detail.text(), color = p.text2)
            }
            Glyph(if (row.ok) R.drawable.ic_check else R.drawable.ic_triangle_alert, Modifier.padding(top = 2.dp), if (row.ok) p.ok else p.warn)
        }
        if (row.fix != null) {
            Box(Modifier.align(Alignment.End)) { ActionButton(stringResource(R.string.give_access), { onFix(row.fix) }, kind = ActionKind.QUIET, height = 48.dp) }
        }
    }
}

@Composable
internal fun MissedContent(dozeoff: Dozeoff, missed: Session.Missed, go: (String) -> Unit) {
    val couldNotAsk = missed.cause == MissedCause.CANNOT_ASK
    val access by dozeoff.access.collectAsStateWithLifecycle()
    val zone = ZoneId.systemDefault()
    val h24 = LocalClock24.current
    TwoPanes(
        bar = { TopBar(stringResource(R.string.brand_name)) },
        main = {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.missed), Modifier.semantics { heading() }, style = Type.display)
                Text(phrase(if (couldNotAsk) R.string.missed_cannot_ask else R.string.missed_explained, missed.profile.name, atClock(missed.endAt, zone, h24)).text(), color = Look.colors.text2)
            }
        },
        more = {
            if (couldNotAsk) {
                // Once allowed there is nothing left to do here.
                if (access[Access.NOTIFICATIONS] == AccessState.MISSING) Notice(stringResource(R.string.missed_allow), kind = NoticeKind.WARN) {
                    ActionButton(stringResource(R.string.allow_notifications), { dozeoff.requestAccess(Access.NOTIFICATIONS) }, kind = ActionKind.QUIET, height = 48.dp)
                }
            } else Notice(stringResource(R.string.missed_advice)) { ActionButton(stringResource(R.string.see_access), { go(Place.ACCESS) }, kind = ActionKind.QUIET, height = 48.dp) }
            missed.pending?.let { pending -> restoreLine(pending, zone, h24)?.let { Notice(it.text()) { if (pending.canRestore && pending.restoringAt == null) ActionButton(stringResource(R.string.restore_now), { dozeoff.restoreNow() }, kind = ActionKind.QUIET, height = 48.dp) } } }
        },
        dock = { ActionButton(stringResource(R.string.understood), { dozeoff.dismiss() }, Modifier.fillMaxWidth(), ActionKind.MAIN, height = 64.dp, style = Type.action) },
    )
}
