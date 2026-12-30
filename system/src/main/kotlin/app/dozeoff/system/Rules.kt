package app.dozeoff.system

import app.dozeoff.core.AppClosing
import app.dozeoff.core.CloseMode
import app.dozeoff.core.DeviceSetting

/** Whether a notification with the question reaches whoever is looking at the phone. */
internal enum class Reach {
    SEEN,

    /** "Do not disturb" is on. By the rules of Android it goes through, but some brands have their own. */
    PERHAPS,

    /** At most it is in the shade, without a word. */
    HIDDEN,
}

/** The numbers are those of `NotificationManager`. `bypass`: the person or the access to "Do not disturb" lets this channel through. */
internal fun reachOfQuestion(allowed: Boolean, importance: Int, filter: Int, bypass: Boolean, alarmsPass: Boolean): Reach = when {
    // Below high there is no heads-up notice nor full screen.
    !allowed || importance < IMPORTANCE_HIGH -> Reach.HIDDEN
    filter == FILTER_ALL -> Reach.SEEN
    filter == FILTER_PRIORITY && (bypass || alarmsPass) -> Reach.PERHAPS
    // The question goes as "alarm or timer", which is what it is.
    filter == FILTER_ALARMS -> Reach.PERHAPS
    else -> Reach.HIDDEN
}

private const val IMPORTANCE_HIGH = 4
private const val FILTER_ALL = 1
private const val FILTER_PRIORITY = 2
private const val FILTER_ALARMS = 4

/** Whether this change, with a call or an alarm clock ringing, would cut it, move its sound elsewhere or silence it. */
internal fun spoilsCall(setting: DeviceSetting, value: Int, now: Int?): Boolean = when (setting) {
    // Internet calls go through the Wi-Fi.
    DeviceSetting.WIFI, DeviceSetting.BLUETOOTH -> value == 0
    // The system says 1 for "everything sounds": anything else can silence the ringing.
    DeviceSetting.DND -> value != 1
    DeviceSetting.VOLUME_MEDIA, DeviceSetting.VOLUME_RING, DeviceSetting.VOLUME_NOTIFICATION, DeviceSetting.VOLUME_SYSTEM, DeviceSetting.VOLUME_ALARM -> now == null || value < now
    else -> false
}

/**
 * `launchable`: only what the person opens; the pieces of the system that appear on their own are left alone.
 * `messaging`: whether it is one of those that `keepMessaging` leaves open. Choosing one by hand counts for more.
 */
internal fun packagesToClose(
    closing: AppClosing, onScreen: List<String>, used: List<String>, launchable: Set<String>, protected: Set<String>, messaging: (String) -> Boolean,
): List<String> = when (closing.mode) {
    CloseMode.NONE -> emptyList()
    CloseMode.ON_SCREEN -> onScreen
    // What is on screen first: it is what is playing or shining, in case it is stopped halfway.
    CloseMode.USED -> onScreen + used
    CloseMode.CHOSEN -> closing.packages.sorted()
}.distinct().filter { it in launchable && it !in protected && it !in closing.keep }
    .filterNot { closing.mode != CloseMode.CHOSEN && closing.keepMessaging && messaging(it) }

/** Chosen by hand and yet never closed: the report has to say so. */
internal fun protectedAmongChosen(closing: AppClosing, launchable: Set<String>, protected: Set<String>): List<String> =
    if (closing.mode != CloseMode.CHOSEN) emptyList() else closing.packages.sorted().filter { it in launchable && it in protected && it !in closing.keep }

/** The numbers are the types of `AudioDeviceInfo`. Each type keeps its own volume, and nothing outside means the loudspeaker. */
internal fun outputOf(types: Collection<Int>, external: Set<Int>): String =
    types.filter { it in external }.distinct().sorted().joinToString("+").ifEmpty { "speaker" }

/**
 * The top of the brightness. Android says 255, and since 12 it converts from that scale by itself; before, some brands
 * (Xiaomi above all) used their own of up to 4095. `now` above 255 proves that it is still in use. When in doubt, the
 * short one: at night a screen that is too dark is a lesser evil than one at full light.
 */
internal fun brightnessTop(configured: Int, now: Int, api: Int): Int = when {
    now > 255 -> maxOf(configured, now)
    configured in 2..255 -> configured
    configured > 255 && api < 31 -> configured
    else -> 255
}

/** Which app has been in front, and when. Only in memory. */
internal class OpenedApps {
    private class Opening(val packageName: String, val at: Long)

    private val openings = ArrayDeque<Opening>()

    /** `history`: false without a timer running, and then only the one open now is remembered. */
    @Synchronized
    fun add(packageName: String, at: Long, history: Boolean = true) {
        if (!history) openings.clear()
        if (openings.lastOrNull()?.packageName == packageName) return
        openings.addLast(Opening(packageName, at))
        if (openings.size > MAX) openings.removeFirst()
    }

    /** The latest one first. The one that was already open at that moment also counts. */
    @Synchronized
    fun usedSince(since: Long): List<String> {
        val first = openings.indexOfLast { it.at <= since }.coerceAtLeast(0)
        return openings.drop(first).map { it.packageName }.asReversed().distinct()
    }

    @Synchronized
    fun last(accept: (String) -> Boolean): String? = openings.lastOrNull { accept(it.packageName) }?.packageName

    private companion object {
        const val MAX = 2_000
    }
}
