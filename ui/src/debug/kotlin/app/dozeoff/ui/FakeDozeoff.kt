package app.dozeoff.ui

import app.dozeoff.core.Access
import app.dozeoff.core.AccessState
import app.dozeoff.core.AppResult
import app.dozeoff.core.Change
import app.dozeoff.core.DeviceSetting
import app.dozeoff.core.Dozeoff
import app.dozeoff.core.Effect
import app.dozeoff.core.Engine
import app.dozeoff.core.Event
import app.dozeoff.core.Feature
import app.dozeoff.core.Goal
import app.dozeoff.core.GuideStep
import app.dozeoff.core.InstalledApp
import app.dozeoff.core.MINUTE
import app.dozeoff.core.MissedCause
import app.dozeoff.core.Outcome
import app.dozeoff.core.Profile
import app.dozeoff.core.Profiles
import app.dozeoff.core.Saved
import app.dozeoff.core.Session
import app.dozeoff.core.Settings
import app.dozeoff.core.Step
import app.dozeoff.core.StepResult
import app.dozeoff.core.ThemeChoice
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** A phone of lies, with the real rules of `Engine`. For the previews and the tests: it never touches anything. */
class FakeDozeoff(
    initial: Saved? = Saved(settings = Settings(welcomed = true)),
    access: Map<Access, AccessState> = Access.entries.associateWith { AccessState.GRANTED },
    private val guide: List<GuideStep> = emptyList(),
    private val clock: () -> Long = System::currentTimeMillis,
    override val unsupported: Set<Feature> = emptySet(),
) : Dozeoff {
    override val saved = MutableStateFlow(initial)
    override val access = MutableStateFlow(access)

    /** What was asked of the system, for the tests. */
    val requested = mutableListOf<Access>()
    val session: Session get() = saved.value!!.session

    private fun send(event: Event) {
        val next = Engine.next(session, event, clock(), ZoneId.systemDefault())
        saved.update { it!!.copy(session = next.session) }
        for (effect in next.effects) when (effect) {
            is Effect.Execute -> {
                send(Event.Began(Samples.changes))
                send(Event.Executed(Samples.report))
            }
            is Effect.Restore -> send(Event.Restored(emptyList()))
            else -> Unit
        }
    }

    override fun start(profile: Profile, goal: Goal) {
        send(Event.Start(profile, goal))
        changeSettings { it.copy(lastProfileId = profile.id) }
    }
    override fun extend(minutes: Int) = send(Event.Extend(minutes))
    override fun moveEnd(goal: Goal) = send(Event.MoveEnd(goal))
    override fun cancel() = send(Event.Cancel)
    override fun finishNow() = send(Event.FinishNow)
    override fun restoreNow() = send(Event.RestoreNow)
    override fun dismiss() = send(Event.Dismiss)

    override fun saveProfile(profile: Profile) = saved.update { all ->
        val list = all!!.profiles
        all.copy(profiles = if (list.any { it.id == profile.id }) list.map { if (it.id == profile.id) profile else it } else list + profile)
    }
    override fun deleteProfile(id: String) = saved.update { all -> all!!.copy(profiles = all.profiles.filter { it.id != id }) }
    override fun moveProfile(id: String, to: Int) = saved.update { all ->
        val moved = all!!.profiles.first { it.id == id }
        all.copy(profiles = (all.profiles - moved).toMutableList().apply { add(to.coerceIn(0, size), moved) })
    }
    override fun changeSettings(change: (Settings) -> Settings) = saved.update { it!!.copy(settings = change(it.settings)) }

    override suspend fun installedApps() = Samples.apps
    override fun requestAccess(access: Access) { requested += access }
    override fun refreshAccess() = Unit
    override fun brandGuide() = guide
    override fun openGuide(index: Int) = Unit
}

object Samples {
    val apps = listOf(
        InstalledApp("com.google.android.youtube", "YouTube"), InstalledApp("com.netflix.mediaclient", "Netflix"),
        InstalledApp("com.spotify.music", "Spotify"), InstalledApp("com.zhiliaoapp.musically", "TikTok"), InstalledApp("com.instagram.android", "Instagram"),
        InstalledApp("com.google.android.deskclock", "Reloj", neverClosed = true), InstalledApp("com.whatsapp", "WhatsApp", messaging = true),
    ).sortedBy { it.label }

    val sleep: Profile = Profiles.initial().first()

    val changes = mapOf(
        DeviceSetting.WIFI to Change(1, 0), DeviceSetting.BLUETOOTH to Change(1, 0),
        DeviceSetting.DND to Change(1, 4), DeviceSetting.VOLUME_MEDIA to Change(9, 0),
    )

    val report = listOf(
        StepResult(Step.STOP_MEDIA, Outcome.DONE),
        StepResult(Step.SETTING, Outcome.DONE, DeviceSetting.VOLUME_MEDIA),
        StepResult(Step.SETTING, Outcome.DONE, DeviceSetting.DND),
        StepResult(Step.SETTING, Outcome.ALREADY, DeviceSetting.BLUETOOTH),
        StepResult(Step.SETTING, Outcome.FAILED, DeviceSetting.WIFI),
        StepResult(
            Step.CLOSE_APPS, Outcome.LOCKED,
            apps = listOf(AppResult("com.google.android.youtube", Outcome.DONE), AppResult("com.spotify.music", Outcome.LOCKED), AppResult("com.google.android.deskclock", Outcome.PROTECTED)),
        ),
        StepResult(Step.GO_HOME, Outcome.DONE),
        StepResult(Step.LOCK_SCREEN, Outcome.NO_ACCESS),
    )

    private val welcomed = Settings(welcomed = true)

    fun saved(session: Session = Session.Idle, theme: ThemeChoice = ThemeChoice.DARK) = Saved(session = session, settings = welcomed.copy(theme = theme))

    fun running(now: Long = System.currentTimeMillis(), asking: Boolean = false): Session.Running {
        val end = now + (if (asking) 9 else 72) * MINUTE + 5_000
        return Session.Running(sleep, now - 28 * MINUTE, end, warnAt = if (asking) null else end - 10 * MINUTE, asking = asking)
    }

    fun executing(now: Long = System.currentTimeMillis()) = Session.Executing(running(now), now, changes)

    fun finished(now: Long = System.currentTimeMillis()) =
        Session.Finished(sleep, now - 60 * MINUTE, now - 5 * MINUTE, report, changes, restoreAt = sleep.restore.timeFrom(now, ZoneId.systemDefault()))

    fun missed(now: Long = System.currentTimeMillis(), cause: MissedCause = MissedCause.PHONE_OFF) = Session.Missed(sleep, now - 90 * MINUTE, cause = cause)

    val someMissing = Access.entries.associateWith {
        when (it) {
            Access.ACCESSIBILITY, Access.NOTIFICATIONS -> AccessState.MISSING
            Access.AUTOSTART -> AccessState.UNKNOWN
            else -> AccessState.GRANTED
        }
    }

    val guide = listOf(
        GuideStep("Abre Ajustes, Apps, Administrar apps y elige Dozeoff.", true),
        GuideStep("Activa Inicio automático.", true),
        GuideStep("En Ahorro de batería, elige Sin restricciones.", false),
    )
}
