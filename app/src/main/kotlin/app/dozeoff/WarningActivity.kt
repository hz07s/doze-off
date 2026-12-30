package app.dozeoff

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.dozeoff.core.Session
import app.dozeoff.core.WarningAlert
import app.dozeoff.system.DozeoffHost
import app.dozeoff.ui.WarningScreen
import app.dozeoff.ui.speakSpanish

/** The question, over whatever is open. Closing it without answering counts as no answer. */
class WarningActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        speakSpanish(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A silent question must not light up a dark room either.
        val session = (application as DozeoffHost).system.saved.value?.session as? Session.Running
        showOverLock(lightUp = session?.profile?.warning?.alert != WarningAlert.SILENT)
        enableEdgeToEdge()
        setContent { WarningScreen((application as DozeoffHost).system, onClose = ::finish) }
    }

    private fun showOverLock(lightUp: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(lightUp)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or (if (lightUp) WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON else 0))
        }
    }
}
