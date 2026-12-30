package app.dozeoff.system

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import app.dozeoff.core.Event
import app.dozeoff.core.MINUTE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * A second net, only while an alarm is pending. After finishing there is no service until the morning, and some brands
 * erase the alarms: without this, the person would wake up with the phone still turned off.
 */
class KeeperJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val system = dozeoff ?: return false
        CoroutineScope(Dispatchers.Default).launch {
            try {
                system.deliver(Event.Tick)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    internal companion object {
        private const val ID = 7001

        fun schedule(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            // Scheduling it again would start its time over.
            if (jobs.getPendingJob(ID) != null) return
            jobs.schedule(JobInfo.Builder(ID, ComponentName(context, KeeperJob::class.java)).setPeriodic(30 * MINUTE).setPersisted(true).build())
        }

        fun cancel(context: Context) = context.getSystemService(JobScheduler::class.java).cancel(ID)
    }
}
