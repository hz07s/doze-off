package app.dozeoff.system

import app.dozeoff.core.Actions
import app.dozeoff.core.AppClosing
import app.dozeoff.core.CloseMode
import app.dozeoff.core.DeviceSetting
import app.dozeoff.core.Event
import app.dozeoff.core.Goal
import app.dozeoff.core.HOUR
import app.dozeoff.core.MINUTE
import app.dozeoff.core.MissedCause
import app.dozeoff.core.Outcome
import app.dozeoff.core.Profile
import app.dozeoff.core.Restore
import app.dozeoff.core.Saved
import app.dozeoff.core.Session
import app.dozeoff.core.Step
import app.dozeoff.core.Volume
import app.dozeoff.core.Warning
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ControllerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val night = 1_800_000_000_000L
    private val phone = FakePhone()
    private val store by lazy { SavedStore(folder.root.resolve("saved.json")) }
    private lateinit var host: FakeHost
    private lateinit var controller: Controller

    private val profile = Profile(
        id = "sleep", name = "Dormir", goal = Goal.After(45), warning = Warning(leadMinutes = 10),
        actions = Actions(closing = AppClosing(CloseMode.USED), wifiOff = true, bluetoothOff = true, volumes = mapOf(Volume.MEDIA to 0), lockScreen = true),
        restore = Restore.After(60),
    )

    private fun test(saved: Saved? = null, block: suspend TestScope.() -> Unit) = runTest {
        saved?.let(store::save)
        host = FakeHost { night + currentTime }
        controller = Controller(store, phone, host, backgroundScope)
        controller.open()
        runCurrent()
        block()
        assertEquals(emptyList<String>(), host.problems)
    }

    private val session get() = controller.saved.value!!.session
    private val times get() = phone.done.count { it == "media" }

    private fun TestScope.start(profile: Profile = this@ControllerTest.profile) {
        controller.start(profile, profile.goal)
        runCurrent()
    }

    private fun TestScope.wait(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun `a whole night`() = test {
        start()
        assertEquals(night + 35 * MINUTE, host.alarm)
        assertTrue(host.progress is Progress.Counting)
        assertEquals("sleep", controller.saved.value!!.settings.lastProfileId)
        wait(35 * MINUTE)
        assertNotNull(host.asking)
        assertEquals(night + 45 * MINUTE, host.alarm)
        wait(10 * MINUTE + 1_000)
        assertNull(host.asking)
        val finished = session as Session.Finished
        assertTrue(finished.report.all { it.outcome == Outcome.DONE })
        assertEquals("lock", phone.done.last())
        assertNull(host.progress)
        assertNull(host.awakeUntil)
        assertEquals(finished.restoreAt, host.alarm)
        wait(HOUR)
        assertEquals(1, phone.values[DeviceSetting.WIFI])
        assertEquals(10, phone.values[DeviceSetting.VOLUME_MEDIA])
        assertNotNull((session as Session.Finished).restoredAt)
        assertNull(host.alarm)
        assertNull(host.progress)
    }

    @Test
    fun `what is saved is always ahead of what is done`() = test {
        start(profile.copy(warning = Warning(leadMinutes = 0)))
        phone.writeTakes = 100
        wait(45 * MINUTE + 120)
        assertTrue(phone.done.contains("media"))
        assertTrue(store.load().session is Session.Executing)
    }

    @Test
    fun `a tick while the phone is being looked at does not start a second execution`() = test {
        phone.readTakes = 300
        start(profile.copy(warning = Warning(leadMinutes = 0)))
        controller.send(Event.FinishNow)
        repeat(20) {
            controller.send(Event.Tick)
            controller.send(Event.FinishNow)
            wait(100)
        }
        wait(20_000)
        assertEquals(1, times)
        assertTrue(session is Session.Finished)
    }

    @Test
    fun `cancelling while the phone is being looked at touches nothing`() = test {
        phone.readTakes = 300
        start()
        controller.send(Event.FinishNow)
        wait(200)
        controller.send(Event.Cancel)
        wait(MINUTE)
        assertEquals(Session.Idle, session)
        assertEquals(emptyList<String>(), phone.done)
        assertNull(host.progress)
        assertNull(host.alarm)
    }

    @Test
    fun `more time asked while the phone is being looked at is still in time`() = test {
        phone.readTakes = 300
        start(profile.copy(warning = Warning(leadMinutes = 0)))
        wait(45 * MINUTE + 200)
        controller.send(Event.Extend(15))
        wait(MINUTE)
        assertTrue(session is Session.Running)
        assertEquals(emptyList<String>(), phone.done)
        wait(15 * MINUTE + 30_000)
        assertEquals(1, times)
    }

    @Test
    fun `cancelling halfway leaves the rest and says so`() = test {
        phone.appTakes = 5_000
        start()
        controller.send(Event.FinishNow)
        wait(7_000)
        controller.send(Event.Cancel)
        wait(10_000)
        val report = (session as Session.Finished).report
        assertEquals(listOf(Outcome.DONE, Outcome.FAILED), report.first { it.step == Step.CLOSE_APPS }.apps.map { it.outcome })
        assertEquals(Outcome.FAILED, report.first { it.step == Step.LOCK_SCREEN }.outcome)
        assertFalse("lock" in phone.done)
        assertTrue((session as Session.Finished).canRestore)
    }

    @Test
    fun `a new process does not leave a dead execution waiting`() {
        val running = Session.Running(profile, night - HOUR, night - 1_000, null)
        test(Saved(session = Session.Executing(running, night - 1_000, mapOf(DeviceSetting.WIFI to app.dozeoff.core.Change(1, 0))))) {
            val finished = session as Session.Finished
            assertTrue(finished.interrupted)
            assertTrue(finished.canRestore)
            assertEquals(finished.restoreAt, host.alarm)
            assertEquals(finished, store.load().session)
        }
    }

    @Test
    fun `after a reboot the question is on screen again`() {
        val running = Session.Running(profile, night - HOUR, night + 5 * MINUTE, null, asking = true)
        test(Saved(session = running)) {
            assertEquals(1, host.asked)
            assertTrue(host.progress is Progress.Counting)
        }
    }

    private val fading = profile.copy(warning = Warning(leadMinutes = 0), fadeMinutes = 5)

    @Test
    fun `the volume goes down little by little and comes back when extended`() = test {
        start(fading)
        wait(40 * MINUTE + 10)
        assertNotNull((session as Session.Running).mediaVolume)
        assertEquals(night + 46 * MINUTE, host.awakeUntil)
        wait(150_000)
        assertEquals(5, phone.values[DeviceSetting.VOLUME_MEDIA])
        assertEquals(phone.volumesInTime.sortedDescending(), phone.volumesInTime)
        controller.send(Event.Extend(15))
        wait(100)
        assertEquals(10, phone.values[DeviceSetting.VOLUME_MEDIA])
        assertNull(host.awakeUntil)
    }

    @Test
    fun `the fade goes down to the volume of the profile, not lower`() = test {
        start(fading.copy(actions = Actions(stopMedia = false, goHome = false, volumes = mapOf(Volume.MEDIA to 40))))
        wait(46 * MINUTE)
        assertEquals(4, phone.volumesInTime.min())
        assertEquals(4, phone.values[DeviceSetting.VOLUME_MEDIA])
    }

    @Test
    fun `without its headphones, the fade neither lowers nor raises the loudspeaker`() = test {
        phone.output = "headphones"
        start(profile.copy(fadeMinutes = 10))
        wait(40 * MINUTE)
        val faded = phone.values.getValue(DeviceSetting.VOLUME_MEDIA)
        assertTrue(faded in 1..9)
        phone.output = "speaker"
        phone.values[DeviceSetting.VOLUME_MEDIA] = 7
        wait(MINUTE)
        assertEquals(7, phone.values[DeviceSetting.VOLUME_MEDIA])
        controller.send(Event.Cancel)
        wait(5_000)
        assertEquals("the 10 of the headphones would sound in the whole room", 7, phone.values[DeviceSetting.VOLUME_MEDIA])
        assertEquals(listOf(DeviceSetting.VOLUME_MEDIA), host.failedToRestore)
    }

    @Test
    fun `the fade does not fight with the person`() = test {
        start(fading)
        wait(42 * MINUTE)
        phone.values[DeviceSetting.VOLUME_MEDIA] = 9
        wait(MINUTE)
        assertEquals(9, phone.values[DeviceSetting.VOLUME_MEDIA])
        controller.send(Event.Cancel)
        wait(100)
        assertEquals(9, phone.values[DeviceSetting.VOLUME_MEDIA])
    }

    @Test
    fun `if the sound could not be stopped, the lowered volume can be put back`() = test {
        phone.media = Outcome.FAILED
        start(fading.copy(actions = Actions(goHome = false), restore = Restore.ByHand))
        wait(46 * MINUTE)
        assertTrue(phone.values[DeviceSetting.VOLUME_MEDIA]!! <= 1)
        phone.values[DeviceSetting.VOLUME_MEDIA] = 0
        controller.send(Event.RestoreNow)
        wait(1_000)
        assertEquals(10, phone.values[DeviceSetting.VOLUME_MEDIA])
    }

    @Test
    fun `a volume that cannot reach zero is still put back`() = test {
        start(profile.copy(actions = Actions(volumes = mapOf(Volume.ALARM to 0))))
        controller.send(Event.FinishNow)
        wait(1_000)
        assertEquals(1, phone.values[DeviceSetting.VOLUME_ALARM])
        controller.send(Event.RestoreNow)
        wait(1_000)
        assertEquals(6, phone.values[DeviceSetting.VOLUME_ALARM])
    }

    @Test
    fun `what cannot be put back is said`() = test {
        start()
        controller.send(Event.FinishNow)
        wait(1_000)
        phone.refuses = setOf(DeviceSetting.WIFI)
        controller.send(Event.RestoreNow)
        wait(1_000)
        assertEquals(listOf(DeviceSetting.WIFI), host.failedToRestore)
    }

    @Test
    fun `a call puts it off and asks again`() = test {
        start()
        wait(35 * MINUTE)
        phone.call = true
        wait(10 * MINUTE)
        val running = session as Session.Running
        assertEquals(night + 55 * MINUTE, running.endAt)
        assertFalse(running.asking)
        assertEquals(emptyList<String>(), phone.done)
        phone.call = false
        wait(5 * MINUTE + 1_000)
        assertEquals(2, host.asked)
        wait(6 * MINUTE)
        assertEquals(1, times)
    }

    @Test
    fun `a call does not put it off the whole night`() = test {
        phone.call = true
        start(profile.copy(warning = Warning(leadMinutes = 0)))
        wait(45 * MINUTE + (Controller.MAX_CALL_DELAYS * Controller.CALL_DELAY + 1) * MINUTE)
        assertEquals(1, times)
    }

    @Test
    fun `the previous night is put back while the new one runs`() = test {
        start()
        controller.send(Event.FinishNow)
        wait(1_000)
        start(profile.copy(goal = Goal.After(120)))
        assertNotNull((session as Session.Running).pending)
        wait(HOUR + 1_000)
        assertNull((session as Session.Running).pending)
        assertEquals(1, phone.values[DeviceSetting.WIFI])
        assertTrue(host.progress is Progress.Counting)
    }

    @Test
    fun `putting back and finishing at the same time do not mix`() = test {
        phone.writeTakes = 500
        start()
        controller.send(Event.FinishNow)
        wait(10_000)
        // The end of the second one falls on the moment of putting back the first.
        start(profile.copy(goal = Goal.After(60), warning = Warning(leadMinutes = 0), restore = Restore.ByHand))
        wait(60 * MINUTE + 20_000)
        val finished = session as Session.Finished
        assertEquals(1, finished.changes[DeviceSetting.WIFI]?.before)
        assertEquals(0, phone.values[DeviceSetting.WIFI])
        assertEquals(2, times)
    }

    @Test
    fun `too late, nothing is touched`() {
        test(Saved(session = Session.Running(profile, night - 5 * HOUR, night - 2 * HOUR, null))) {
            assertTrue(session is Session.Missed)
            assertEquals(emptyList<String>(), phone.done)
            assertNull(host.alarm)
        }
    }

    @Test
    fun `if nobody could see the question, nothing is touched and it is said`() = test {
        host.askable = { false }
        start(fading.copy(warning = Warning(leadMinutes = 3)))
        wait(43 * MINUTE)
        assertEquals(MissedCause.CANNOT_ASK, (session as Session.Missed).cause)
        assertEquals(listOf("Dormir"), host.couldNotAsk)
        wait(HOUR)
        assertEquals(0, times)
        assertEquals(10, phone.values[DeviceSetting.VOLUME_MEDIA])
    }

    @Test
    fun `an error when asking also counts as not asked, and does not stop the rest`() = runTest {
        host = FakeHost { night + currentTime }
        host.askable = { error("The notification was refused") }
        controller = Controller(store, phone, host, backgroundScope)
        controller.open()
        start()
        wait(35 * MINUTE + 1_000)
        assertTrue(session is Session.Missed)
        assertNull(host.progress)
        assertEquals(1, host.problems.size)
    }

    @Test
    fun `more time asked halfway stops it and puts everything back`() = test {
        phone.writeTakes = 500
        phone.appTakes = 5_000
        start(profile.copy(warning = Warning(leadMinutes = 0)))
        wait(45 * MINUTE + 6_000)
        assertEquals(0, phone.values[DeviceSetting.WIFI])
        controller.send(Event.Extend(15))
        wait(100)
        assertTrue(session is Session.Running)
        assertTrue(host.progress is Progress.Counting)
        wait(10_000)
        assertEquals(1, phone.values[DeviceSetting.WIFI])
        assertEquals(1, phone.values[DeviceSetting.BLUETOOTH])
        assertEquals(10, phone.values[DeviceSetting.VOLUME_MEDIA])
        assertFalse("lock" in phone.done)
        assertTrue(session is Session.Running)
        assertNull(host.awakeUntil)
        // And at the new time it is done whole.
        wait(16 * MINUTE)
        assertEquals("lock", phone.done.last())
        assertEquals(1, (session as Session.Finished).changes[DeviceSetting.WIFI]?.before)
    }

    @Test
    fun `cancelling after more time leaves nothing pending`() = test {
        phone.appTakes = 5_000
        start(profile.copy(warning = Warning(leadMinutes = 0)))
        wait(45 * MINUTE + 3_000)
        controller.send(Event.Extend(15))
        wait(10_000)
        controller.send(Event.Cancel)
        wait(1_000)
        assertEquals(Session.Idle, session)
        assertEquals(1, phone.values[DeviceSetting.WIFI])
        assertNull(host.alarm)
    }

    @Test
    fun `if the person goes to another app while closing, the phone is not locked`() = test {
        phone.personLeaves = true
        start()
        controller.send(Event.FinishNow)
        wait(5_000)
        assertFalse("home" in phone.done || "lock" in phone.done)
        assertEquals(Outcome.FAILED, (session as Session.Finished).report.last().outcome)
    }

    @Test
    fun `a call that comes while closing is not taken away from the screen`() = test {
        phone.callsWhileClosing = true
        start()
        controller.send(Event.FinishNow)
        wait(5_000)
        assertFalse("home" in phone.done || "lock" in phone.done)
    }

    @Test
    fun `the volume of the fade waits for a visible service to come back`() {
        val running = Session.Running(
            fading, night - 43 * MINUTE, night + 2 * MINUTE, null, mediaVolume = 10, fadeFrom = night - 3 * MINUTE, fadeAsked = true,
        )
        phone.values[DeviceSetting.VOLUME_MEDIA] = 4
        test(Saved(session = running)) {
            phone.visible = { host.foreground }
            controller.send(Event.Cancel)
            wait(1_000)
            assertEquals(10, phone.values[DeviceSetting.VOLUME_MEDIA])
            assertEquals(emptyList<DeviceSetting>(), host.failedToRestore)
            assertNull(host.progress)
        }
    }

    @Test
    fun `a new fade does not take the lowered volume for the original one`() = test {
        phone.writeTakes = 3_000
        start(fading)
        wait(43 * MINUTE)
        phone.writeTakes = 4_000
        controller.send(Event.Extend(2))
        wait(20_000)
        assertEquals(10, (session as Session.Running).mediaVolume)
    }

    @Test
    fun `the screen stays on until the apps are closed`() = test {
        start()
        controller.send(Event.FinishNow)
        wait(5_000)
        val steps = phone.done.filter { it in setOf("screen on", "media", "close video", "screen free", "lock") }
        assertEquals(listOf("screen on", "media", "close video", "screen free", "lock"), steps.distinct())
    }

    @Test
    fun `what a call does not let put back waits for it to end`() = test {
        phone.values[DeviceSetting.VOLUME_RING] = 2
        start(profile.copy(actions = Actions(volumes = mapOf(Volume.RING to 100)), restore = Restore.After(60)))
        controller.send(Event.FinishNow)
        wait(MINUTE)
        phone.call = true
        wait(61 * MINUTE)
        assertEquals(10, phone.values[DeviceSetting.VOLUME_RING])
        assertTrue((session as Session.Finished).canRestore)
        phone.call = false
        wait(MINUTE)
        assertEquals(2, phone.values[DeviceSetting.VOLUME_RING])
        assertEquals(emptyList<DeviceSetting>(), host.failedToRestore)
    }
}
