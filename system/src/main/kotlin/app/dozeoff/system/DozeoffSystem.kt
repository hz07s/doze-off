package app.dozeoff.system

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Vibrator
import android.util.Log
import app.dozeoff.core.Access
import app.dozeoff.core.AccessState
import app.dozeoff.core.DeviceSetting
import app.dozeoff.core.Dozeoff
import app.dozeoff.core.Event
import app.dozeoff.core.Feature
import app.dozeoff.core.Goal
import app.dozeoff.core.GuideStep
import app.dozeoff.core.InstalledApp
import app.dozeoff.core.Profile
import app.dozeoff.core.Saved
import app.dozeoff.core.Settings
import app.dozeoff.core.WarningAlert
import java.io.File
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** The activities that the notifications open. */
data class Screens(val main: Class<out Activity>, val warning: Class<out Activity>)

/** Implemented by the Application: it is how the receivers and services find the only `DozeoffSystem`. */
interface DozeoffHost {
    val system: DozeoffSystem
}

/** null if the process belongs to another Application, as in some tests. */
internal val Context.dozeoff: DozeoffSystem? get() = (applicationContext as? DozeoffHost)?.system

/** The real phone. One per process, created in `Application.onCreate`. */
class DozeoffSystem(context: Context, screens: Screens) : Dozeoff {
    private val context = context.applicationContext ?: context
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, error -> report("Unexpected", error) },
    )
    private val own = OwnScreen(this.context)
    private val notices = Notices(this.context, screens, own) { saved.value?.settings }
    private val accesses = Accesses(this.context, notices, own)
    private val guide = BrandGuide(this.context, accesses)
    internal val host = AndroidHost(this.context, notices, screens.warning)
    internal val opened = OpenedApps()
    private val phone = AndroidPhone(this.context, opened)
    private val controller = Controller(
        // Not in the backups: a session of another phone makes no sense in this one.
        SavedStore(File(this.context.noBackupFilesDir, "dozeoff.json")),
        phone, host, scope,
    )

    override val saved: StateFlow<Saved?> = controller.saved
    override val access: StateFlow<Map<Access, AccessState>> = accesses.states
    override val unsupported: Set<Feature> by lazy {
        buildSet {
            if (!phone.supports(DeviceSetting.WIFI)) add(Feature.WIFI)
            if (!phone.supports(DeviceSetting.BLUETOOTH)) add(Feature.BLUETOOTH)
            if (!phone.supports(DeviceSetting.VOLUME_MEDIA)) add(Feature.VOLUME)
            if (this@DozeoffSystem.context.getSystemService(Vibrator::class.java)?.hasVibrator() != true) add(Feature.VIBRATION)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) add(Feature.LOCK_SCREEN)
        }
    }

    init {
        controller.open()
    }

    override fun start(profile: Profile, goal: Goal) {
        controller.start(profile, goal)
        // Some brands take accesses away on their own.
        accesses.refresh()
    }

    override fun extend(minutes: Int) = send(Event.Extend(minutes))
    override fun moveEnd(goal: Goal) = send(Event.MoveEnd(goal))

    /** Also stops halfway what is being turned off; the report says what was left. */
    override fun cancel() = send(Event.Cancel)
    override fun finishNow() = send(Event.FinishNow)
    override fun restoreNow() = send(Event.RestoreNow)
    override fun dismiss() = send(Event.Dismiss)

    private fun send(event: Event) {
        controller.send(event)
    }

    /** For the receivers: returns once everything is saved and what takes long is already under way. */
    internal suspend fun deliver(event: Event) = controller.send(event).join()

    internal suspend fun ready() = controller.ready()

    override fun saveProfile(profile: Profile) = controller.edit { saved ->
        val known = saved.profiles.any { it.id == profile.id }
        saved.copy(profiles = if (known) saved.profiles.map { if (it.id == profile.id) profile else it } else saved.profiles + profile)
    }

    override fun deleteProfile(id: String) = controller.edit { saved ->
        saved.copy(
            profiles = saved.profiles.filter { it.id != id },
            settings = if (saved.settings.lastProfileId == id) saved.settings.copy(lastProfileId = null) else saved.settings,
        )
    }

    override fun moveProfile(id: String, to: Int) = controller.edit { saved ->
        val profile = saved.profiles.find { it.id == id } ?: return@edit saved
        val rest = saved.profiles - profile
        val at = to.coerceIn(0, rest.size)
        saved.copy(profiles = rest.take(at) + profile + rest.drop(at))
    }

    override fun changeSettings(change: (Settings) -> Settings) = controller.edit { it.copy(settings = change(it.settings)) }

    override suspend fun installedApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val protected = phone.protectedPackages()
        val messaging = phone.messagingApps()
        launchableApps(context).map { it.copy(neverClosed = it.packageName in protected, messaging = messaging(it.packageName)) }
    }

    override fun requestAccess(access: Access) = safely("The access cannot be asked for") { accesses.request(access) }

    /** The app is in front: also the moment to do what an erased alarm did not do. */
    override fun refreshAccess() {
        accesses.refresh()
        send(Event.Tick)
    }

    internal fun accessibilityChanged() = accesses.refresh()

    /** Shows a question as an example, without touching any session. Without permission for notifications, it asks for it. */
    fun testWarning(alert: WarningAlert) {
        safely("The example cannot be shown") { if (notices.allowed()) notices.sample(alert) else accesses.request(Access.NOTIFICATIONS) }
    }

    override fun brandGuide(): List<GuideStep> = guide.steps()
    override fun openGuide(index: Int) = safely("The step cannot be opened") { guide.open(index) }

    /** Each brand changes these screens as it likes, and none of them is worth closing the app. */
    private inline fun safely(what: String, block: () -> Unit) = try {
        block()
    } catch (error: RuntimeException) {
        report(what, error)
    }

    internal companion object {
        /** Without the message of the error: it could carry the name of an app of the person. */
        fun report(what: String, error: Throwable?) {
            Log.w("Dozeoff", if (error == null) what else "$what: ${error.javaClass.name} at ${error.stackTrace.firstOrNull()}")
        }
    }
}
