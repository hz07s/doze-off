package app.dozeoff.system

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle

/** Whether the app itself is in front with nothing on top, not even a dialog of the system. */
internal class OwnScreen(context: Context) {
    @Volatile
    var inFront = false
        private set

    init {
        (context as? Application)?.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                inFront = true
            }

            override fun onActivityPaused(activity: Activity) {
                inFront = false
            }

            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }
}
