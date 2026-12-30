package app.dozeoff

import android.app.Application
import app.dozeoff.system.DozeoffHost
import app.dozeoff.system.DozeoffSystem
import app.dozeoff.system.Screens

class DozeoffApp : Application(), DozeoffHost {
    override lateinit var system: DozeoffSystem

    override fun onCreate() {
        super.onCreate()
        system = DozeoffSystem(this, Screens(main = MainActivity::class.java, warning = WarningActivity::class.java))
    }
}
