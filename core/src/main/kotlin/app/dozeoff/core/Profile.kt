package app.dozeoff.core

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val MINUTE = 60_000L
const val HOUR = 60 * MINUTE

/** When a profile finishes: after a while, or at an hour of the clock. */
@Serializable
sealed interface Goal {
    @Serializable
    @SerialName("after")
    data class After(val minutes: Int) : Goal

    @Serializable
    @SerialName("at")
    data class At(val hour: Int, val minute: Int) : Goal

    /** An hour that already passed today means tomorrow. */
    fun endFrom(now: Long, zone: ZoneId): Long = when (this) {
        is After -> now + minutes.coerceIn(1, MAX_MINUTES) * MINUTE
        is At -> nextTime(hour, minute, now, zone)
    }

    companion object {
        const val MAX_MINUTES = 24 * 60
    }
}

/** The next time the clock shows this hour, always after `now`. The night the clock goes back, some hours come twice. */
fun nextTime(hour: Int, minute: Int, now: Long, zone: ZoneId): Long {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val time = LocalTime.of(hour, minute)
    return (0L..1L).map { today.plusDays(it).atTime(time).atZone(zone) }
        .flatMap { listOf(it.withEarlierOffsetAtOverlap(), it.withLaterOffsetAtOverlap()) }
        .map { it.toInstant().toEpochMilli() }.first { it > now }
}

enum class WarningAlert { SILENT, VIBRATE, SOUND }

/** The question before finishing. Without an answer, the person is asleep and the profile goes ahead. */
@Serializable
data class Warning(
    /** 0: no warning. */
    val leadMinutes: Int = 10,
    val alert: WarningAlert = WarningAlert.VIBRATE,
    /** Minutes offered by the buttons to extend. The first two fit in the notification. */
    val extendOptions: List<Int> = listOf(15, 30, 60),
)

enum class CloseMode {
    NONE,

    /** The one on screen when the time comes. */
    ON_SCREEN,

    /** All the ones opened since the timer started, and the one that was open then. */
    USED,

    /** Only the ones in `packages`. */
    CHOSEN,
}

@Serializable
data class AppClosing(
    val mode: CloseMode = CloseMode.NONE,
    val packages: Set<String> = emptySet(),
    /** Never closed, whatever the mode: an alarm clock, a sleep tracker. */
    val keep: Set<String> = emptySet(),
    /**
     * Messaging and calling apps stay open: a closed app receives nothing until it is opened again.
     * It does not apply to the ones chosen by hand in `packages`.
     */
    val keepMessaging: Boolean = true,
)

enum class Dnd { LEAVE, PRIORITY, ALARMS_ONLY, SILENCE }

enum class Volume { MEDIA, RING, NOTIFICATION, SYSTEM, ALARM }

/** What to do when the time comes. A null, a false or `LEAVE` means not touching it. */
@Serializable
data class Actions(
    val stopMedia: Boolean = true,
    val closing: AppClosing = AppClosing(),
    val wifiOff: Boolean = false,
    val bluetoothOff: Boolean = false,
    val syncOff: Boolean = false,
    val dnd: Dnd = Dnd.LEAVE,
    /** Percentage. A volume that is not here is not touched. */
    val volumes: Map<Volume, Int> = emptyMap(),
    /** Percentage. */
    val brightness: Int? = null,
    val screenTimeoutSeconds: Int? = null,
    val goHome: Boolean = true,
    val lockScreen: Boolean = false,
)

/** Whether what was changed goes back to how it was. By hand it is always possible. */
@Serializable
sealed interface Restore {
    @Serializable
    @SerialName("byHand")
    data object ByHand : Restore

    @Serializable
    @SerialName("after")
    data class After(val minutes: Int) : Restore

    @Serializable
    @SerialName("at")
    data class At(val hour: Int, val minute: Int) : Restore

    fun timeFrom(now: Long, zone: ZoneId): Long? = when (this) {
        ByHand -> null
        is After -> now + minutes.coerceAtLeast(1) * MINUTE
        is At -> nextTime(hour, minute, now, zone)
    }
}

enum class ProfileIcon { MOON, BED, FILM, MUSIC, BOOK, HEADPHONES, SOFA, LEAF, BOLT, STAR }

@Serializable
data class Profile(
    val id: String,
    val name: String,
    val icon: ProfileIcon = ProfileIcon.MOON,
    /** The time proposed when choosing it. It can be changed for one night without changing the profile. */
    val goal: Goal = Goal.After(45),
    val warning: Warning = Warning(),
    /** The media volume goes down little by little during these last minutes. 0: it does not. */
    val fadeMinutes: Int = 0,
    val actions: Actions = Actions(),
    val restore: Restore = Restore.ByHand,
)

object Profiles {
    /** The ones of the first use. They can be edited and deleted like any other. */
    fun initial(): List<Profile> = listOf(
        Profile(
            id = "sleep", name = "Dormir", icon = ProfileIcon.MOON, goal = Goal.After(45), fadeMinutes = 5,
            actions = Actions(
                closing = AppClosing(CloseMode.USED), wifiOff = true, bluetoothOff = true, dnd = Dnd.ALARMS_ONLY,
                volumes = mapOf(Volume.MEDIA to 0), lockScreen = true,
            ),
            restore = Restore.At(7, 0),
        ),
        Profile(
            id = "movie", name = "Película", icon = ProfileIcon.FILM, goal = Goal.After(120),
            warning = Warning(extendOptions = listOf(15, 30, 60)),
            actions = Actions(closing = AppClosing(CloseMode.ON_SCREEN), dnd = Dnd.ALARMS_ONLY, lockScreen = true),
            restore = Restore.At(7, 0),
        ),
        Profile(
            id = "music", name = "Música", icon = ProfileIcon.HEADPHONES, goal = Goal.After(30), fadeMinutes = 10,
            warning = Warning(leadMinutes = 5, alert = WarningAlert.SILENT),
            actions = Actions(bluetoothOff = true, goHome = false),
        ),
    )
}
