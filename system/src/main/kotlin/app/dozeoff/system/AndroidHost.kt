package app.dozeoff.system

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.ContextCompat
import app.dozeoff.core.DeviceSetting
import app.dozeoff.core.MINUTE
import app.dozeoff.core.Session
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal class AndroidHost(private val context: Context, val notices: Notices, warning: Class<out Activity>) : Host {
    private val question = QuestionScreen(context, warning)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val awake = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dozeoff:working").apply { setReferenceCounted(false) }

    /** What the service has to show. It looks at it by itself, also when Android starts it again. */
    val progress = MutableStateFlow<Progress?>(null)

    /** Written by the service. */
    val inForeground = MutableStateFlow(false)

    override fun now(): Long = System.currentTimeMillis()
    override fun zone(): ZoneId = ZoneId.systemDefault()

    /** It carries no data: when it goes off, the engine looks at the clock and at what is saved. */
    @SuppressLint("MissingPermission") // With targetSdk 28 exact alarms do not need it.
    override fun programAlarm(at: Long?) {
        val alarm = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, OrderReceiver::class.java).setAction(OrderReceiver.TICK).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (at == null) {
            alarms.cancel(alarm)
            KeeperJob.cancel(context)
            return
        }
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        } catch (error: RuntimeException) {
            problem("No exact alarms", error)
            try {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
            } catch (again: RuntimeException) {
                // The visible service and the job of below are still there.
                problem("No alarms at all", again)
            }
        }
        try {
            KeeperJob.schedule(context)
        } catch (error: RuntimeException) {
            problem("No job", error)
        }
    }

    override suspend fun ask(running: Session.Running): Boolean = when (notices.ask(running)) {
        Reach.SEEN -> true
        Reach.PERHAPS -> {
            // The screen makes it certain; without it, the notification goes through by the rules of Android.
            if (question.open(notices.question())) notices.stepAside()
            true
        }
        Reach.HIDDEN -> question.open(notices.question())
    }

    override fun couldNotAsk(profileName: String) = notices.couldNotAsk(profileName)
    override fun stopAsking() = notices.stopAsking()

    override fun showProgress(progress: Progress?) {
        this.progress.value = progress
        if (progress == null || inForeground.value) return
        try {
            ContextCompat.startForegroundService(context, Intent(context, TimerService::class.java))
        } catch (error: RuntimeException) {
            // Some brands forbid it from the background. The alarm is still there.
            problem("The service could not start", error)
        }
    }

    override suspend fun awaitForeground() {
        withTimeoutOrNull(FOREGROUND_WAIT) { inForeground.first { it } } ?: problem("Working without a visible service", null)
    }

    @SuppressLint("WakelockTimeout")
    override fun keepAwake(until: Long?) {
        if (until != null) awake.acquire((until - now()).coerceIn(1_000, MAX_AWAKE)) else if (awake.isHeld) awake.release()
    }

    override fun restoreFailed(settings: List<DeviceSetting>) = notices.restoreFailed(settings)
    override fun problem(what: String, error: Throwable?) = DozeoffSystem.report(what, error)

    private companion object {
        const val FOREGROUND_WAIT = 5_000L
        const val MAX_AWAKE = 3 * 60 * MINUTE
    }
}
