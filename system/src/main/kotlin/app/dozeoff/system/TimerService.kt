package app.dozeoff.system

import android.app.Service
import android.content.Intent
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** The countdown always in sight. It decides nothing: it shows what the controller says, and leaves when there is nothing to show. */
class TimerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: Job? = null
    private var lastStart = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        val system = dozeoff ?: return START_NOT_STICKY.also { stopSelf(startId) }
        val host = system.host
        // Always, even if it is about to leave: whoever is started as a foreground service and does not say so, crashes.
        try {
            startForeground(Notices.PROGRESS_ID, host.notices.progress(host.progress.value))
            host.inForeground.value = true
        } catch (error: RuntimeException) {
            DozeoffSystem.report("Not in the foreground", error)
        }
        watching?.cancel()
        watching = scope.launch {
            // Android may have started it again in a new process, with the file not read yet.
            system.ready()
            host.progress.collect { progress ->
                if (progress != null) return@collect host.notices.showProgress(progress)
                host.inForeground.value = false
                // Something new arrived at this very moment, and whoever sent it still saw the service alive.
                if (host.progress.value != null) {
                    host.inForeground.value = true
                    return@collect
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(lastStart)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        dozeoff?.host?.inForeground?.value = false
        scope.cancel()
    }
}
