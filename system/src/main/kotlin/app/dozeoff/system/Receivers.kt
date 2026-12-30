package app.dozeoff.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.dozeoff.core.Event
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The phone stays awake until the event is saved and what follows holds it by itself. */
private fun BroadcastReceiver.deliver(context: Context, event: Event) {
    val system = context.dozeoff ?: return
    val result = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
        try {
            withTimeoutOrNull(9_000) { system.deliver(event) }
        } finally {
            result.finish()
        }
    }
}

/** The alarm and the buttons of the notifications. Only this app can call it. */
class OrderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = when (intent.action) {
            TICK -> Event.Tick
            EXTEND -> Event.Extend(intent.getIntExtra(MINUTES, 15))
            CANCEL -> Event.Cancel
            SAMPLE_SEEN -> return context.dozeoff?.host?.notices?.removeSample() ?: Unit
            else -> return
        }
        deliver(context, event)
    }

    internal companion object {
        const val TICK = "app.dozeoff.TICK"
        const val EXTEND = "app.dozeoff.EXTEND"
        const val CANCEL = "app.dozeoff.CANCEL"
        const val SAMPLE_SEEN = "app.dozeoff.SAMPLE_SEEN"
        const val MINUTES = "minutes"
    }
}

/** Reboot, update, clock or time zone: the alarm may be gone or wrong. Any event programs it again. */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in ACTIONS) deliver(context, Event.Tick)
    }

    private companion object {
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}
