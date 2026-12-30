package app.dozeoff.core

import kotlinx.serialization.Serializable

/**
 * A setting of the phone that can be read, changed and put back. All are whole numbers, in the unit of the system:
 * 0 or 1 for switches, the interruption filter for DND, steps for volumes, 0 to 255 for the brightness,
 * 0 or 1 for the automatic brightness and milliseconds for the timeout.
 */
enum class DeviceSetting {
    WIFI, BLUETOOTH, SYNC, DND,
    VOLUME_MEDIA, VOLUME_RING, VOLUME_NOTIFICATION, VOLUME_SYSTEM, VOLUME_ALARM,
    AUTO_BRIGHTNESS, BRIGHTNESS, SCREEN_TIMEOUT,
}

enum class Outcome {
    DONE,

    /** It was already like that. */
    ALREADY,

    /** The permission is missing. */
    NO_ACCESS,

    /** It needs the phone unlocked, and it was locked. */
    LOCKED,

    /** Android or the brand did not let it. */
    FAILED,

    /** This phone cannot do it, whatever is allowed: it has no Bluetooth, or its Android is too old to lock the screen. */
    UNSUPPORTED,

    /** Only with apps chosen by hand: closing this one would erase the alarms, the messages or an accessibility service. */
    PROTECTED,

    /** Only when putting back: the sound comes out somewhere else now (headphones, loudspeaker), and each one has its own volume. */
    OTHER_OUTPUT,
}

@Serializable
data class AppResult(val packageName: String, val outcome: Outcome)

/** What not every phone has, for the interface to hide it or explain it beforehand. */
enum class Feature {
    WIFI, BLUETOOTH, VIBRATION,

    /** Some tablets, televisions and computers have a fixed volume. */
    VOLUME,

    /** From Android 9 on. */
    LOCK_SCREEN,
}

/** The phone. The only thing between the rules and Android; the tests use a false one. */
interface Device {
    /** null: this phone does not have it, or it cannot be read. */
    suspend fun read(setting: DeviceSetting): Int?

    /** Returns once the change is confirmed or it is clear that it will not happen. Never throws. */
    suspend fun write(setting: DeviceSetting, value: Int): Outcome

    /** The top of a volume or of the brightness. */
    fun max(setting: DeviceSetting): Int

    /** The filter of the system for this choice. Only for choices other than `LEAVE`. */
    fun dndValue(dnd: Dnd): Int

    /** Pauses whatever is playing, of any app. */
    suspend fun stopMedia(): Outcome

    /** The packages to close with this choice, without this app, the launcher, the keyboard, the phone, or `keep`. */
    suspend fun appsToClose(closing: AppClosing, since: Long): List<String>

    /** Why no app at all could be known or closed now. null: nothing prevents it, and an empty `appsToClose` is true. */
    suspend fun closingBarrier(): Outcome? = null

    /** Of the ones chosen by hand, those that `appsToClose` leaves out because closing them does harm. */
    suspend fun protectedApps(closing: AppClosing): List<String> = emptyList()

    /** False: this phone does not have it. */
    fun supports(setting: DeviceSetting): Boolean = true

    /** Where the sound of this volume comes out now, if each place has its own. null: it does not matter, or it is not known. */
    fun output(setting: DeviceSetting): String? = null

    suspend fun closeApps(packages: List<String>): List<AppResult>
    suspend fun goHome(): Outcome
    suspend fun lockScreen(): Outcome
}
