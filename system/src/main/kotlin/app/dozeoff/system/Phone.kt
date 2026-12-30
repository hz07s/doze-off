package app.dozeoff.system

import app.dozeoff.core.AppClosing
import app.dozeoff.core.AppResult
import app.dozeoff.core.Changes
import app.dozeoff.core.Device
import app.dozeoff.core.DeviceSetting
import app.dozeoff.core.Dnd
import app.dozeoff.core.Outcome
import app.dozeoff.core.Session
import java.time.ZoneId

/** What the rules of `core` do not know about, but the real phone needs. */
internal interface Phone : Device {
    /** A call is ringing or in progress, also of apps like WhatsApp, or an alarm clock is ringing. */
    fun callOrAlarm(): Boolean

    /** With the sound stopped nothing keeps it on, and with it off no app can be closed. It never turns it on. */
    fun keepScreenOn(on: Boolean)

    /** The value that will really be there after writing this one: some volumes cannot go down to 0. */
    fun reachable(setting: DeviceSetting, value: Int): Int

    /** `stopped` is looked at all the time. `personLeft`: they went to another app halfway, so they are awake. */
    suspend fun closeApps(packages: List<String>, stopped: () -> Boolean, personLeft: () -> Unit): List<AppResult>

    override suspend fun closeApps(packages: List<String>): List<AppResult> = closeApps(packages, { false }, {})
}

/** The rest of Android around the controller: the clock, the alarm, the notifications and the service. */
internal interface Host {
    fun now(): Long
    fun zone(): ZoneId

    /** Replaces the previous alarm. null: none. */
    fun programAlarm(at: Long?)

    /** False: nobody can see it. */
    suspend fun ask(running: Session.Running): Boolean

    /** Nothing was done for lack of a question; this says so wherever it can. */
    fun couldNotAsk(profileName: String)
    fun stopAsking()

    /** null: nothing in progress, the service can go. */
    fun showProgress(progress: Progress?)

    /** Android 17 ignores the changes of volume of an app without a visible service. */
    suspend fun awaitForeground()

    /** The processor does not sleep until then. null: it may sleep. */
    fun keepAwake(until: Long?)
    fun restoreFailed(settings: List<DeviceSetting>)
    fun problem(what: String, error: Throwable?)
}

internal sealed interface Progress {
    data class Counting(val running: Session.Running) : Progress
    data class Finishing(val profileName: String) : Progress
    data object Restoring : Progress
}

/** The phone during one execution. Once stopped, whatever was left fails without being tried, and the report says so. */
internal class StoppablePhone(private val phone: Phone) : Device {
    @Volatile
    var stopped = false
        private set

    /** What was saved before starting. Nothing else is touched: it could not be put back. */
    @Volatile
    var saved: Set<DeviceSetting> = emptySet()

    fun stop() {
        stopped = true
    }

    private inline fun unlessStopped(block: () -> Outcome): Outcome = if (stopped) Outcome.FAILED else block()

    override suspend fun read(setting: DeviceSetting): Int? = phone.read(setting)
    override suspend fun write(setting: DeviceSetting, value: Int) = unlessStopped { if (setting in saved) phone.write(setting, value) else Outcome.FAILED }
    override fun max(setting: DeviceSetting) = phone.max(setting)
    override fun dndValue(dnd: Dnd) = phone.dndValue(dnd)
    override fun supports(setting: DeviceSetting) = phone.supports(setting)
    override fun output(setting: DeviceSetting) = phone.output(setting)
    override suspend fun protectedApps(closing: AppClosing) = phone.protectedApps(closing)
    override suspend fun closingBarrier() = phone.closingBarrier()
    override suspend fun stopMedia() = unlessStopped { phone.stopMedia() }
    override suspend fun appsToClose(closing: AppClosing, since: Long) = phone.appsToClose(closing, since)

    override suspend fun closeApps(packages: List<String>): List<AppResult> = try {
        // Whoever goes to another app halfway is awake: neither the start screen nor the lock.
        if (stopped) packages.map { AppResult(it, Outcome.FAILED) } else phone.closeApps(packages, { stopped }, ::stop)
    } finally {
        phone.keepScreenOn(false)
    }

    // A call or an alarm clock on screen has to stay within reach of the hand.
    override suspend fun goHome() = unlessStopped { if (phone.callOrAlarm()) Outcome.FAILED else phone.goHome() }
    override suspend fun lockScreen() = unlessStopped { if (phone.callOrAlarm()) Outcome.FAILED else phone.lockScreen() }
}

/** If the process dies halfway nobody looks at how things were really left, so `left` has to be right from the start. */
internal fun Changes.reachable(phone: Phone): Changes =
    mapValues { (setting, change) -> change.copy(left = phone.reachable(setting, change.left)) }
