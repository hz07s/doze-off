package app.dozeoff.ui.text

import app.dozeoff.core.Access
import app.dozeoff.core.Actions
import app.dozeoff.core.AppResult
import app.dozeoff.core.DeviceSetting
import app.dozeoff.core.Feature
import app.dozeoff.core.Outcome
import app.dozeoff.core.Session
import app.dozeoff.core.Step
import app.dozeoff.core.StepResult
import app.dozeoff.core.Volume
import app.dozeoff.ui.R

/** A line of the report. `fix`: the permission that would have avoided the failure. */
data class ReportRow(val icon: Int, val title: Phrase, val detail: Phrase, val ok: Boolean, val fix: Access? = null)

fun reportRows(finished: Session.Finished, appName: (String) -> String): List<ReportRow> {
    val actions = finished.profile.actions
    return finished.report
        // The automatic brightness only matters if it is what went wrong.
        .filterNot { it.setting == DeviceSetting.AUTO_BRIGHTNESS && it.outcome.isGood }
        .map { row(it, actions, appName) }
}

val Outcome.isGood: Boolean get() = this == Outcome.DONE || this == Outcome.ALREADY

private fun row(result: StepResult, actions: Actions, appName: (String) -> String): ReportRow {
    val access = accessFor(result.step, result.setting)
    val detail = when {
        result.step == Step.CLOSE_APPS -> closedApps(result, appName)
        else -> when (result.outcome) {
            Outcome.DONE -> done(result, actions)
            Outcome.ALREADY -> phrase(if (result.step == Step.STOP_MEDIA) R.string.report_nothing_playing else R.string.report_already)
            Outcome.NO_ACCESS -> if (access == null) phrase(R.string.report_failed) else phrase(R.string.report_no_access, phrase(access.label))
            Outcome.LOCKED -> phrase(R.string.report_locked)
            Outcome.UNSUPPORTED -> phrase(featureOf(result)?.reason ?: R.string.report_unsupported)
            Outcome.OTHER_OUTPUT -> phrase(R.string.report_other_output)
            // Only apps are protected, and they are told about one by one.
            Outcome.PROTECTED, Outcome.FAILED -> phrase(if (result.setting == DeviceSetting.WIFI || result.setting == DeviceSetting.BLUETOOTH) R.string.report_failed_radio else R.string.report_failed)
        }
    }
    // What was left open on purpose is not a failure.
    return ReportRow(icon(result), phrase(title(result)), detail, result.outcome.isGood || result.outcome == Outcome.PROTECTED, access.takeIf { result.outcome == Outcome.NO_ACCESS })
}

fun accessFor(step: Step, setting: DeviceSetting?): Access? = when (step) {
    Step.CLOSE_APPS, Step.GO_HOME, Step.LOCK_SCREEN -> Access.ACCESSIBILITY
    Step.STOP_MEDIA -> null
    Step.SETTING -> when (setting) {
        DeviceSetting.DND, DeviceSetting.VOLUME_RING, DeviceSetting.VOLUME_NOTIFICATION, DeviceSetting.VOLUME_SYSTEM, DeviceSetting.VOLUME_MEDIA, DeviceSetting.VOLUME_ALARM -> Access.DND
        DeviceSetting.BRIGHTNESS, DeviceSetting.AUTO_BRIGHTNESS, DeviceSetting.SCREEN_TIMEOUT -> Access.WRITE_SETTINGS
        else -> null
    }
}

/** "Se cerraron 2 apps. No se pudo cerrar YouTube: el celular estaba bloqueado." */
private fun closedApps(result: StepResult, appName: (String) -> String): Phrase {
    val apps = result.apps
    if (apps.isEmpty()) {
        return when (result.outcome) {
            Outcome.DONE, Outcome.ALREADY -> phrase(R.string.report_no_apps)
            Outcome.NO_ACCESS -> phrase(R.string.report_no_access, phrase(R.string.access_accessibility))
            Outcome.LOCKED -> phrase(R.string.report_locked_apps)
            Outcome.UNSUPPORTED -> phrase(R.string.report_unsupported)
            else -> phrase(R.string.report_failed)
        }
    }
    fun names(list: List<AppResult>) = Phrase.Listed(list.map { Phrase.Raw(appName(it.packageName)) })
    val closed = apps.filter { it.outcome.isGood }
    return Phrase.Paragraph(buildList {
        if (closed.isNotEmpty()) add(Phrase.Many(R.plurals.report_closed, closed.size, listOf(closed.size, names(closed))))
        val left = apps.groupBy { it.outcome }
        left[Outcome.LOCKED]?.let { add(phrase(R.string.report_apps_locked, names(it))) }
        left[Outcome.NO_ACCESS]?.let { add(phrase(R.string.report_apps_no_access, names(it))) }
        left[Outcome.FAILED]?.let { add(phrase(R.string.report_apps_failed, names(it))) }
        left[Outcome.PROTECTED]?.let { add(phrase(R.string.report_apps_protected, names(it))) }
    })
}

private fun featureOf(result: StepResult): Feature? = when {
    result.step == Step.LOCK_SCREEN -> Feature.LOCK_SCREEN
    result.setting == DeviceSetting.WIFI -> Feature.WIFI
    result.setting == DeviceSetting.BLUETOOTH -> Feature.BLUETOOTH
    volumeOf(result.setting) != null -> Feature.VOLUME
    else -> null
}

private fun done(result: StepResult, actions: Actions): Phrase = when (result.step) {
    Step.STOP_MEDIA -> phrase(R.string.report_done_media)
    Step.GO_HOME -> phrase(R.string.report_done_home)
    Step.LOCK_SCREEN -> phrase(R.string.report_done_lock)
    Step.CLOSE_APPS -> phrase(R.string.report_no_apps)
    Step.SETTING -> when (val setting = result.setting) {
        DeviceSetting.WIFI, DeviceSetting.BLUETOOTH, null -> phrase(R.string.report_done_off)
        DeviceSetting.SYNC, DeviceSetting.AUTO_BRIGHTNESS -> phrase(R.string.report_done_paused)
        DeviceSetting.DND -> phrase(R.string.report_done_dnd, phrase(actions.dnd.label))
        DeviceSetting.BRIGHTNESS -> phrase(R.string.report_done_percent, actions.brightness ?: 0)
        DeviceSetting.SCREEN_TIMEOUT -> phrase(R.string.report_done_timeout, seconds(actions.screenTimeoutSeconds ?: 0))
        else -> phrase(R.string.report_done_percent, volumeOf(setting)?.let { actions.volumes[it] } ?: 0)
    }
}

private fun volumeOf(setting: DeviceSetting?): Volume? = when (setting) {
    DeviceSetting.VOLUME_MEDIA -> Volume.MEDIA
    DeviceSetting.VOLUME_RING -> Volume.RING
    DeviceSetting.VOLUME_NOTIFICATION -> Volume.NOTIFICATION
    DeviceSetting.VOLUME_SYSTEM -> Volume.SYSTEM
    DeviceSetting.VOLUME_ALARM -> Volume.ALARM
    else -> null
}

private fun title(result: StepResult): Int = when (result.step) {
    Step.STOP_MEDIA -> R.string.step_media
    Step.CLOSE_APPS -> R.string.step_apps
    Step.GO_HOME -> R.string.step_home
    Step.LOCK_SCREEN -> R.string.step_lock
    Step.SETTING -> when (result.setting) {
        DeviceSetting.WIFI -> R.string.wifi
        DeviceSetting.BLUETOOTH -> R.string.bluetooth
        DeviceSetting.SYNC -> R.string.sync
        DeviceSetting.DND, null -> R.string.dnd
        DeviceSetting.VOLUME_MEDIA -> R.string.step_volume_media
        DeviceSetting.VOLUME_RING -> R.string.step_volume_ring
        DeviceSetting.VOLUME_NOTIFICATION -> R.string.step_volume_notification
        DeviceSetting.VOLUME_SYSTEM -> R.string.step_volume_system
        DeviceSetting.VOLUME_ALARM -> R.string.step_volume_alarm
        DeviceSetting.AUTO_BRIGHTNESS -> R.string.step_auto_brightness
        DeviceSetting.BRIGHTNESS -> R.string.brightness
        DeviceSetting.SCREEN_TIMEOUT -> R.string.timeout
    }
}

private fun icon(result: StepResult): Int = when (result.step) {
    Step.STOP_MEDIA -> R.drawable.ic_music
    Step.CLOSE_APPS -> R.drawable.ic_layout_grid
    Step.GO_HOME -> R.drawable.ic_house
    Step.LOCK_SCREEN -> R.drawable.ic_lock
    Step.SETTING -> when (result.setting) {
        DeviceSetting.WIFI -> R.drawable.ic_wifi_off
        DeviceSetting.BLUETOOTH -> R.drawable.ic_bluetooth_off
        DeviceSetting.SYNC -> R.drawable.ic_refresh_cw_off
        DeviceSetting.DND, null -> R.drawable.ic_bell_off
        DeviceSetting.AUTO_BRIGHTNESS, DeviceSetting.BRIGHTNESS -> R.drawable.ic_sun
        DeviceSetting.SCREEN_TIMEOUT -> R.drawable.ic_timer_off
        else -> R.drawable.ic_volume_1
    }
}

/** What could not be put back, with its name. It can be tried again. */
fun Session.Finished.restoreFailures(): List<Phrase> = if (restoredAt != null) emptyList() else namesOf { it != Outcome.OTHER_OUTPUT }

private fun Session.Finished.namesOf(outcome: (Outcome) -> Boolean) = restoreReport.filter { it.failed && outcome(it.outcome) }.map { phrase(title(it)) }.distinct()

/** Why something was not put back, or null. A volume of some headphones waits until they are connected again. */
fun Session.Finished.restoreProblem(): Phrase? {
    val failed = restoreFailures()
    val elsewhere = if (restoredAt != null) emptyList() else namesOf { it == Outcome.OTHER_OUTPUT }
    return Phrase.Paragraph(listOfNotNull(
        phrase(R.string.restore_failed, Phrase.Listed(failed)).takeIf { failed.isNotEmpty() },
        phrase(R.string.restore_other_output, Phrase.Listed(elsewhere)).takeIf { elsewhere.isNotEmpty() },
    )).takeIf { it.sentences.isNotEmpty() }
}

/** What the first screen has to show. */
sealed interface HomeView {
    /** `report`: the last session, when it still has something to say. */
    data class Idle(val report: Session.Finished?) : HomeView
    data class Running(val session: Session.Running) : HomeView
    data class Asking(val session: Session.Running) : HomeView
    data class Executing(val session: Session.Executing) : HomeView
    data class Report(val session: Session.Finished) : HomeView
    data class Missed(val session: Session.Missed) : HomeView
}

/** `seen`: the finish time of the last report that was closed. `opened`: the person asked to see it again. */
fun homeView(session: Session, showReport: Boolean, seen: Long, opened: Boolean): HomeView = when (session) {
    Session.Idle -> HomeView.Idle(null)
    is Session.Running -> if (session.asking) HomeView.Asking(session) else HomeView.Running(session)
    is Session.Executing -> HomeView.Executing(session)
    is Session.Missed -> HomeView.Missed(session)
    is Session.Finished -> if (session.cutShort) HomeView.Idle(session) else if (opened || (showReport && session.finishedAt != seen)) HomeView.Report(session) else HomeView.Idle(session)
}
