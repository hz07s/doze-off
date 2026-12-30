package app.dozeoff.core

import kotlinx.coroutines.flow.StateFlow

data class InstalledApp(
    val packageName: String,
    val label: String,
    /** It is never closed, not even chosen by hand: an alarm clock, the keyboard, the messages, an accessibility service. */
    val neverClosed: Boolean = false,
    /** One of those that `AppClosing.keepMessaging` leaves open. */
    val messaging: Boolean = false,
)

/** A step to follow in the settings of this brand. `canOpen`: `openGuide(index)` takes the person there. */
data class GuideStep(val text: String, val canOpen: Boolean)

/** All that the interface can see and ask for. `system` does it for real; the previews use a false one. */
interface Dozeoff {
    /** null while loading. */
    val saved: StateFlow<Saved?>
    val access: StateFlow<Map<Access, AccessState>>

    /** What this phone does not have. The report says `UNSUPPORTED` for the steps that needed it. */
    val unsupported: Set<Feature> get() = emptySet()

    fun start(profile: Profile, goal: Goal = profile.goal)
    fun extend(minutes: Int)
    fun moveEnd(goal: Goal)
    fun cancel()
    fun finishNow()
    fun restoreNow()
    fun dismiss()

    /** Creates it or replaces the one with the same id. */
    fun saveProfile(profile: Profile)
    fun deleteProfile(id: String)
    fun moveProfile(id: String, to: Int)
    fun changeSettings(change: (Settings) -> Settings)

    /** Launchable apps, sorted by name, without this one. */
    suspend fun installedApps(): List<InstalledApp>

    /** Opens the screen of the system where it is allowed. */
    fun requestAccess(access: Access)

    /** Call it when the app comes back to the front. */
    fun refreshAccess()

    /** What to touch in this brand so that the system does not stop the app. Empty if nothing special is needed. */
    fun brandGuide(): List<GuideStep>
    fun openGuide(index: Int)
}
