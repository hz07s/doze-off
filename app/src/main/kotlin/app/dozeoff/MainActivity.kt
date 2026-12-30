package app.dozeoff

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import app.dozeoff.system.DozeoffHost
import app.dozeoff.ui.DozeoffRoot
import app.dozeoff.ui.speakSpanish

class MainActivity : ComponentActivity() {
    private val system get() = (application as DozeoffHost).system

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        speakSpanish(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { system.saved.value == null }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { DozeoffRoot(system, onTestWarning = system::testWarning) }
    }

    override fun onResume() {
        super.onResume()
        system.refreshAccess()
    }
}
