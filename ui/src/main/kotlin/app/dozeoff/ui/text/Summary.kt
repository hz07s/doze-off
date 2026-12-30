package app.dozeoff.ui.text

import app.dozeoff.core.Access
import app.dozeoff.core.AccessState
import app.dozeoff.core.Actions
import app.dozeoff.core.CloseMode
import app.dozeoff.core.Dnd
import app.dozeoff.core.Feature
import app.dozeoff.core.Goal
import app.dozeoff.core.HOUR
import app.dozeoff.core.Profile
import app.dozeoff.core.Restore
import app.dozeoff.core.Volume
import app.dozeoff.core.Warning
import app.dozeoff.core.WarningAlert
import app.dozeoff.core.nextTime
import app.dozeoff.core.requiredAccess
import app.dozeoff.ui.R
import java.time.ZoneId

val Volume.label: Int
    get() = when (this) {
        Volume.MEDIA -> R.string.volume_media
        Volume.RING -> R.string.volume_ring
        Volume.NOTIFICATION -> R.string.volume_notification
        Volume.SYSTEM -> R.string.volume_system
        Volume.ALARM -> R.string.volume_alarm
    }

val Dnd.label: Int
    get() = when (this) {
        Dnd.LEAVE -> R.string.leave
        Dnd.PRIORITY -> R.string.dnd_priority
        Dnd.ALARMS_ONLY -> R.string.dnd_alarms
        Dnd.SILENCE -> R.string.dnd_silence
    }

val Access.label: Int
    get() = when (this) {
        Access.NOTIFICATIONS -> R.string.access_notifications
        Access.DND -> R.string.access_dnd
        Access.WRITE_SETTINGS -> R.string.access_write_settings
        Access.ACCESSIBILITY -> R.string.access_accessibility
        Access.BATTERY -> R.string.access_battery
        Access.AUTOSTART -> R.string.access_autostart
    }

fun Goal.label(h24: Boolean): Phrase = when (this) {
    is Goal.After -> duration(minutes)
    is Goal.At -> atClock(hour, minute, h24)
}

/** What a profile does, in the order it happens: "detiene lo que suena", "apaga Wi-Fi y Bluetooth"... */
fun actionPhrases(actions: Actions): List<Phrase> = buildList {
    if (actions.stopMedia) add(phrase(R.string.does_stop_media))
    val volumes = actions.volumes.entries.sortedBy { it.key }
    val silent = volumes.filter { it.value == 0 }
    if (silent.isNotEmpty()) add(phrase(R.string.does_silence, Phrase.Listed(silent.map { phrase(it.key.label) })))
    volumes.filter { it.value > 0 }.forEach { add(phrase(R.string.does_volume, phrase(it.key.label), it.value)) }
    actions.brightness?.let { add(phrase(R.string.does_brightness, it)) }
    actions.screenTimeoutSeconds?.let { add(phrase(R.string.does_timeout, seconds(it))) }
    if (actions.dnd != Dnd.LEAVE) add(phrase(R.string.does_dnd, phrase(actions.dnd.label)))
    val off = listOfNotNull(
        phrase(R.string.wifi).takeIf { actions.wifiOff },
        phrase(R.string.bluetooth).takeIf { actions.bluetoothOff },
        phrase(R.string.does_off_sync).takeIf { actions.syncOff },
    )
    if (off.isNotEmpty()) add(phrase(R.string.does_off, Phrase.Listed(off)))
    when (actions.closing.mode) {
        CloseMode.NONE -> Unit
        CloseMode.ON_SCREEN -> add(phrase(R.string.does_close_on_screen))
        CloseMode.USED -> add(phrase(if (actions.closing.keepMessaging) R.string.does_close_used_but_messaging else R.string.does_close_used))
        CloseMode.CHOSEN -> if (actions.closing.packages.isNotEmpty()) add(Phrase.Many(R.plurals.does_close_chosen, actions.closing.packages.size))
    }
    if (actions.goHome) add(phrase(R.string.does_home))
    if (actions.lockScreen) add(phrase(R.string.does_lock))
}

fun actionsSummary(actions: Actions): Phrase {
    val does = actionPhrases(actions)
    return if (does.isEmpty()) phrase(R.string.does_nothing) else Phrase.Sentence(Phrase.Listed(does))
}

/** Why it is not available. */
val Feature.reason: Int
    get() = when (this) {
        Feature.WIFI -> R.string.no_wifi
        Feature.BLUETOOTH -> R.string.no_bluetooth
        Feature.VIBRATION -> R.string.no_vibration
        Feature.VOLUME -> R.string.no_volume
        Feature.LOCK_SCREEN -> R.string.needs_android_9
    }

/** What it will really do on this phone. Nothing is promised that it cannot do. */
fun Profile.within(unsupported: Set<Feature>): Profile {
    val fixed = Feature.VOLUME in unsupported
    return copy(
        warning = if (warning.alert == WarningAlert.VIBRATE && Feature.VIBRATION in unsupported) warning.copy(alert = WarningAlert.SILENT) else warning,
        fadeMinutes = if (fixed) 0 else fadeMinutes,
        actions = actions.copy(
            wifiOff = actions.wifiOff && Feature.WIFI !in unsupported,
            bluetoothOff = actions.bluetoothOff && Feature.BLUETOOTH !in unsupported,
            lockScreen = actions.lockScreen && Feature.LOCK_SCREEN !in unsupported,
            volumes = if (fixed) emptyMap() else actions.volumes,
        ),
    )
}

/** Something that can leave the person without an alarm clock is said wherever the profile is summed up. */
fun alarmRisk(actions: Actions): Phrase? = when {
    actions.dnd == Dnd.SILENCE -> phrase(R.string.risk_silence)
    actions.volumes[Volume.ALARM] == 0 -> phrase(R.string.risk_alarm)
    else -> null
}

/** "Pregunta 10 min antes, con vibración." With `total` minutes of timer, the notice comes halfway at the earliest, like in `Engine`. */
fun warningSummary(warning: Warning, total: Int = Goal.MAX_MINUTES): Phrase =
    if (warning.leadMinutes <= 0) phrase(R.string.warning_none)
    else phrase(
        when (warning.alert) {
            WarningAlert.SILENT -> R.string.warning_silent
            WarningAlert.VIBRATE -> R.string.warning_vibrate
            WarningAlert.SOUND -> R.string.warning_sound
        },
        duration(minOf(warning.leadMinutes, (total + 1) / 2).coerceAtLeast(1)),
    )

/** `end`: when the timer finishes. A nap that ends after the hour to restore waits until the next day, and it has to be said. */
fun restoreSummary(restore: Restore, end: Long, now: Long, zone: ZoneId, h24: Boolean): Phrase = when (restore) {
    Restore.ByHand -> phrase(R.string.restore_summary_by_hand)
    is Restore.After -> phrase(R.string.restore_summary_after, duration(restore.minutes))
    is Restore.At -> phrase(R.string.restore_summary_at, onDay(nextTime(restore.hour, restore.minute, end, zone), now, zone, h24))
}

private const val TOO_LONG = 12

/** A night is short; more than this is an hour thought for another moment of the day. The rounded hours it would last, or null. */
fun longRestore(restore: Restore, end: Long, zone: ZoneId): Int? =
    (restore as? Restore.At)?.let { ((nextTime(it.hour, it.minute, end, zone) - end) / HOUR).toInt() }?.takeIf { it >= TOO_LONG }

/** Whether there is anything that can be put back afterwards. */
fun Actions.changesSomething(): Boolean =
    wifiOff || bluetoothOff || syncOff || dnd != Dnd.LEAVE || volumes.isNotEmpty() || brightness != null || screenTimeoutSeconds != null

/** "30 s", "2 min". */
fun seconds(value: Int): Phrase = if (value < 60) phrase(R.string.duration_seconds, value) else duration(value / 60)

/** The permissions this profile needs and does not have. What the system cannot tell is not counted. */
fun missingAccess(profile: Profile, access: Map<Access, AccessState>): List<Access> =
    profile.requiredAccess().filter { access[it] == AccessState.MISSING }.sorted()

/** The question could not be seen, and the app would act on somebody who is awake (D6). It is the only permission that stops the start. */
fun cannotAsk(profile: Profile, access: Map<Access, AccessState>): Boolean =
    profile.warning.leadMinutes > 0 && access[Access.NOTIFICATIONS] == AccessState.MISSING

/** What will not work without these permissions: "cerrar apps y bloquear la pantalla". */
fun lostWithout(missing: List<Access>, profile: Profile): Phrase {
    val actions = profile.actions
    return Phrase.Listed(missing.flatMap { access ->
        when (access) {
            Access.NOTIFICATIONS -> listOf(phrase(if (profile.warning.leadMinutes > 0) R.string.lost_warning else R.string.lost_countdown))
            Access.DND -> listOfNotNull(
                phrase(R.string.lost_dnd).takeIf { actions.dnd != Dnd.LEAVE },
                phrase(R.string.lost_silence).takeIf { actions.volumes.any { (volume, percent) -> percent == 0 && volume != Volume.MEDIA && volume != Volume.ALARM } },
            )
            Access.WRITE_SETTINGS -> listOfNotNull(
                phrase(R.string.lost_brightness).takeIf { actions.brightness != null },
                phrase(R.string.lost_timeout).takeIf { actions.screenTimeoutSeconds != null },
            )
            Access.ACCESSIBILITY -> listOfNotNull(
                phrase(R.string.lost_close).takeIf { actions.closing.mode != CloseMode.NONE },
                phrase(R.string.lost_home).takeIf { actions.goHome },
                phrase(R.string.lost_lock).takeIf { actions.lockScreen },
            )
            Access.BATTERY -> listOf(phrase(R.string.lost_battery))
            Access.AUTOSTART -> listOf(phrase(R.string.lost_autostart))
        }
    })
}
