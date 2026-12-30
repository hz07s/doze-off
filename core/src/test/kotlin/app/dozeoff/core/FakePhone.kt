package app.dozeoff.core

import kotlinx.coroutines.CancellationException

/** The process was killed. It goes through every `guarded`, as nothing survives it. */
class Killed : CancellationException("killed")

/** A phone in memory. By default everything works; each test breaks what it needs. */
class FakePhone : Device {
    val values = mutableMapOf(
        DeviceSetting.WIFI to 1, DeviceSetting.BLUETOOTH to 1, DeviceSetting.SYNC to 1, DeviceSetting.DND to ALL,
        DeviceSetting.VOLUME_MEDIA to 8, DeviceSetting.VOLUME_RING to 5, DeviceSetting.VOLUME_NOTIFICATION to 4,
        DeviceSetting.VOLUME_SYSTEM to 3, DeviceSetting.VOLUME_ALARM to 6,
        DeviceSetting.AUTO_BRIGHTNESS to 1, DeviceSetting.BRIGHTNESS to 120, DeviceSetting.SCREEN_TIMEOUT to 60_000,
    )

    /** Every order received, in order: "write WIFI 0", "stopMedia", "close a,b"... */
    val orders = mutableListOf<String>()

    val refuses = mutableMapOf<DeviceSetting, Outcome>()
    val throwsOnWrite = mutableSetOf<DeviceSetting>()
    val throwsOnRead = mutableSetOf<DeviceSetting>()

    /** The brand does not let it go lower: it accepts the order and stays here. */
    val lowest = mutableMapOf<DeviceSetting, Int>()
    var ringMovesNotification = false
    var media = Outcome.DONE
    var mediaThrows = false
    var openApps = listOf("com.video", "com.chat")
    var appOutcome: (String) -> Outcome = { Outcome.DONE }
    var closingThrows = false
    var barrier: Outcome? = null
    var neverClosed = emptySet<String>()
    val lacks = mutableSetOf<DeviceSetting>()

    /** Each output keeps its own media volume, as Android does. */
    var output: String? = "speaker"
        set(value) {
            volumes[field] = values.getValue(DeviceSetting.VOLUME_MEDIA)
            field = value
            values[DeviceSetting.VOLUME_MEDIA] = volumes[value] ?: 5
        }
    private val volumes = mutableMapOf<String?, Int>()

    /** Dies when it receives this number of orders more. */
    var diesAfter: Int? = null

    override suspend fun closingBarrier() = barrier

    operator fun get(setting: DeviceSetting) = values[setting]

    /** The person moves it, not the app. */
    operator fun set(setting: DeviceSetting, value: Int) {
        values[setting] = value
    }

    private fun order(text: String) {
        diesAfter?.let {
            if (it <= 0) {
                diesAfter = null
                throw Killed()
            }
            diesAfter = it - 1
        }
        orders += text
    }

    override suspend fun read(setting: DeviceSetting): Int? {
        if (setting in throwsOnRead) error("cannot read $setting")
        return values[setting]
    }

    override suspend fun write(setting: DeviceSetting, value: Int): Outcome {
        order("write $setting $value")
        if (setting in throwsOnWrite) error("cannot write $setting")
        refuses[setting]?.let { return it }
        values[setting] = maxOf(value, lowest[setting] ?: 0)
        if (ringMovesNotification && setting == DeviceSetting.VOLUME_NOTIFICATION) values[DeviceSetting.VOLUME_RING] = value
        return Outcome.DONE
    }

    override fun max(setting: DeviceSetting) = when (setting) {
        DeviceSetting.VOLUME_MEDIA -> 15
        DeviceSetting.BRIGHTNESS -> 255
        else -> 7
    }

    override fun dndValue(dnd: Dnd) = when (dnd) {
        Dnd.LEAVE -> error("nothing to set")
        Dnd.PRIORITY -> 2
        Dnd.SILENCE -> 3
        Dnd.ALARMS_ONLY -> 4
    }

    override suspend fun stopMedia(): Outcome {
        order("stopMedia")
        if (mediaThrows) error("no player")
        return media
    }

    override suspend fun appsToClose(closing: AppClosing, since: Long): List<String> {
        if (closingThrows) error("no list")
        return (if (closing.mode == CloseMode.CHOSEN) closing.packages.toList() else openApps) - closing.keep - neverClosed
    }

    override suspend fun protectedApps(closing: AppClosing) = if (closing.mode == CloseMode.CHOSEN) closing.packages.filter { it in neverClosed } else emptyList()
    override fun supports(setting: DeviceSetting) = setting !in lacks
    override fun output(setting: DeviceSetting) = output.takeIf { setting == DeviceSetting.VOLUME_MEDIA }

    override suspend fun closeApps(packages: List<String>): List<AppResult> {
        order("close ${packages.joinToString(",")}")
        return packages.map { AppResult(it, appOutcome(it)) }
    }

    override suspend fun goHome(): Outcome {
        order("home")
        return Outcome.DONE
    }

    override suspend fun lockScreen(): Outcome {
        order("lock")
        return Outcome.DONE
    }

    companion object {
        const val ALL = 1
    }
}
