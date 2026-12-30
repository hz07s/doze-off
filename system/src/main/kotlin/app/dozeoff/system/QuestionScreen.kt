package app.dozeoff.system

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Opens the question by itself when no notification would be seen, and makes sure that it is really there. */
internal class QuestionScreen(private val context: Context, private val screen: Class<out Activity>) {
    private val visible = MutableStateFlow(false)

    /** The person was looking at the phone when it was opened from here. */
    @Volatile
    private var overSomething = false

    init {
        (context as? Application)?.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, state: Bundle?) {
                // It covers, and pauses, what kept the screen on; and with it off, later no app could be closed.
                if (screen.isInstance(activity) && overSomething) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }

            override fun onActivityStarted(activity: Activity) = set(activity, true)
            override fun onActivityStopped(activity: Activity) = set(activity, false)
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    private fun set(activity: Activity, started: Boolean) {
        if (screen.isInstance(activity)) visible.value = started
    }

    /** Android refuses to open a screen from the background without an error, so what counts is seeing it appear. */
    suspend fun open(intent: Intent): Boolean {
        if (visible.value) return true
        overSomething = context.getSystemService(PowerManager::class.java).isInteractive && !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        try {
            // The accessibility service is the only one that can from the background. Without it, only with the app in front.
            (connectedAccessibility(context) ?: context).startActivity(intent)
        } catch (error: RuntimeException) {
            DozeoffSystem.report("The question did not open", error)
            return false
        }
        return (withTimeoutOrNull(WAIT) { visible.first { it } } ?: false).also { overSomething = false }
    }

    private companion object {
        const val WAIT = 3_000L
    }
}
