package app.dozeoff.system

import app.dozeoff.core.AppClosing
import app.dozeoff.core.AppResult
import app.dozeoff.core.DeviceSetting
import app.dozeoff.core.Dnd
import app.dozeoff.core.Outcome
import app.dozeoff.core.Session
import java.time.ZoneId
import kotlinx.coroutines.delay

internal class FakePhone : Phone {
    val values = mutableMapOf(
        DeviceSetting.WIFI to 1, DeviceSetting.BLUETOOTH to 1, DeviceSetting.SYNC to 1, DeviceSetting.DND to 1,
        DeviceSetting.VOLUME_MEDIA to 10, DeviceSetting.VOLUME_RING to 5, DeviceSetting.VOLUME_ALARM to 6,
    )
    val done = mutableListOf<String>()
    var call = false
    var media = Outcome.DONE
    var closing = Outcome.DONE
    var refuses = setOf<DeviceSetting>()
    var writeTakes = 0L
    var readTakes = 0L
    var appTakes = 0L
    var apps = listOf("video", "social")
    /** Android 17: without a visible service, the volumes do not move. */
    var visible: () -> Boolean = { true }
    private var screenKept = false
    var personLeaves = false
    var callsWhileClosing = false
    var volumesInTime = mutableListOf<Int>()

    /** Two things at once would be the worst bug of the controller. */
    var executions = 0
    var together = 0

    override fun callOrAlarm() = call
    override fun keepScreenOn(on: Boolean) {
        if (on != screenKept) done += if (on) "screen on" else "screen free"
        screenKept = on
    }

    override fun reachable(setting: DeviceSetting, value: Int) = if (setting == DeviceSetting.VOLUME_ALARM) value.coerceAtLeast(1) else value

    override suspend fun read(setting: DeviceSetting): Int? {
        delay(readTakes)
        return values[setting]
    }

    override suspend fun write(setting: DeviceSetting, value: Int): Outcome {
        delay(writeTakes)
        if (setting in refuses || (setting.name.startsWith("VOLUME") && !visible())) return Outcome.FAILED
        values[setting] = reachable(setting, value)
        if (setting == DeviceSetting.VOLUME_MEDIA) volumesInTime += value
        done += "$setting=$value"
        return Outcome.DONE
    }

    var output: String? = "speaker"
    override fun output(setting: DeviceSetting) = output.takeIf { setting == DeviceSetting.VOLUME_MEDIA }

    override fun max(setting: DeviceSetting) = 10
    override fun dndValue(dnd: Dnd) = 4

    override suspend fun stopMedia(): Outcome {
        executions += 1
        done += "media"
        return media
    }

    override suspend fun appsToClose(closing: AppClosing, since: Long) = apps

    override suspend fun closeApps(packages: List<String>, stopped: () -> Boolean, personLeft: () -> Unit): List<AppResult> {
        together += 1
        check(together == 1)
        val results = packages.map {
            delay(appTakes)
            if (stopped()) AppResult(it, Outcome.FAILED) else AppResult(it, closing).also { result -> done += "close ${result.packageName}" }
        }
        together -= 1
        if (personLeaves) personLeft()
        if (callsWhileClosing) call = true
        return results
    }

    override suspend fun goHome() = Outcome.DONE.also { done += "home" }
    override suspend fun lockScreen() = Outcome.DONE.also { done += "lock" }
}

internal class FakeHost(private val clock: () -> Long) : Host {
    val log = mutableListOf<String>()
    var alarm: Long? = null
    var asking: Session.Running? = null
    var asked = 0
    var askable: () -> Boolean = { true }
    val couldNotAsk = mutableListOf<String>()
    var foreground = false
    var progress: Progress? = null
    var awakeUntil: Long? = null
    val failedToRestore = mutableListOf<DeviceSetting>()
    val problems = mutableListOf<String>()

    override fun now() = clock()
    override fun zone(): ZoneId = ZoneId.of("America/Lima")
    override fun programAlarm(at: Long?) {
        alarm = at
    }

    override suspend fun ask(running: Session.Running): Boolean {
        asked += 1
        if (!askable()) return false
        asking = running
        return true
    }

    override fun couldNotAsk(profileName: String) {
        couldNotAsk += profileName
    }

    override fun stopAsking() {
        asking = null
    }

    override fun showProgress(progress: Progress?) {
        this.progress = progress
        if (progress == null) foreground = false
    }

    override suspend fun awaitForeground() {
        delay(50)
        foreground = progress != null
    }

    override fun keepAwake(until: Long?) {
        awakeUntil = until
    }

    override fun restoreFailed(settings: List<DeviceSetting>) {
        failedToRestore += settings
    }

    override fun problem(what: String, error: Throwable?) {
        problems += "$what: $error"
    }
}
