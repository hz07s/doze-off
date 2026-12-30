package app.dozeoff.core

import app.dozeoff.core.DeviceSetting.WIFI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** D5 and D6. The phone is off, or the brand kills the app, at the worst moment. */
class InterruptionTest {
    private val night = Night()
    private val phone = night.phone

    @Test fun `an hour late nothing is touched`() {
        night.start(profile()).asleepUntil("2027-01-11T00:00")
        assertEquals(Session.Missed::class, night.session::class)
        assertTrue(phone.orders.isEmpty())
        night.send(Event.Dismiss)
        assertEquals(Session.Idle, night.session)
    }

    @Test fun `without a warning, an hour late nothing is touched either`() {
        night.start(profile(lead = 0)).asleepUntil("2027-01-11T06:00")
        assertTrue(phone.orders.isEmpty())
    }

    @Test fun `a night missed with the question open takes it away and gives the volume back`() {
        night.start(profile(fade = 10)).until("2027-01-10T22:55").asleepUntil("2027-01-11T06:00")
        assertEquals(1, night.times<Effect.StopAsking>().size)
        assertEquals(8, phone[DeviceSetting.VOLUME_MEDIA])
    }

    @Test fun `a missed night still puts back what the previous one left`() {
        night.start(profile(restore = Restore.At(7, 0))).until("2027-01-11T01:00")
        night.start(profile()).asleepUntil("2027-01-11T06:00")
        assertEquals(0, phone[WIFI])
        night.until("2027-01-11T07:00")
        assertEquals(1, phone[WIFI])
        night.send(Event.Dismiss)
        assertFalse((night.session as? Session.Finished)?.canRestore ?: false)
    }

    @Test fun `waking up after both the end and the restore puts back the pending`() {
        night.start(profile(restore = Restore.At(7, 0))).until("2027-01-11T01:00")
        night.start(profile()).asleepUntil("2027-01-11T10:00")
        assertTrue(night.session is Session.Missed)
        assertEquals(1, phone[WIFI])
    }

    @Test fun `a missed night can be put back by hand`() {
        night.start(profile(restore = Restore.At(9, 0))).until("2027-01-11T01:00")
        night.start(profile()).asleepUntil("2027-01-11T06:00").send(Event.RestoreNow)
        assertEquals(1, phone[WIFI])
    }

    @Test fun `starting after a missed night keeps what was pending`() {
        night.start(profile(restore = Restore.At(9, 0))).until("2027-01-11T01:00")
        night.start(profile()).asleepUntil("2027-01-11T06:00").start(profile()).send(Event.Cancel)
        assertTrue(night.finished.canRestore)
    }

    @Test fun `killed before looking at the phone, it tries again`() {
        night.dies = { it is Effect.Execute }
        night.start(profile()).until("2027-01-10T23:00")
        night.dies = { false }
        night.until("2027-01-10T23:05")
        assertEquals(0, phone[WIFI])
        assertTrue(night.session is Session.Finished)
    }

    @Test fun `killed right after finish now, it does not wait for the old end`() {
        night.dies = { it is Effect.Execute }
        night.start(profile()).send(Event.FinishNow)
        night.dies = { false }
        night.until("2027-01-10T22:05")
        assertEquals(0, phone[WIFI])
    }

    @Test fun `opening the app while it begins does not act twice`() {
        night.dies = { it is Effect.Execute }
        night.start(profile()).until("2027-01-10T23:00").send(Event.Tick).send(Event.FinishNow).send(Event.Tick)
        assertEquals(1, night.times<Effect.Execute>().size)
    }

    @Test fun `killed halfway, it is told and what was touched can come back`() {
        val actions = Actions(stopMedia = false, bluetoothOff = true, wifiOff = true)
        phone.diesAfter = 1
        night.start(profile(actions = actions, restore = Restore.At(7, 0))).until("2027-01-10T23:03")
        assertTrue(night.finished.interrupted)
        assertEquals(0, phone[DeviceSetting.BLUETOOTH])
        assertEquals(1, phone[WIFI])
        night.until("2027-01-11T07:00")
        assertEquals(1, phone[DeviceSetting.BLUETOOTH])
        assertEquals(1, phone[WIFI])
        assertEquals(1, night.times<Effect.Execute>().size)
    }

    @Test fun `killed halfway through the second timer, the phone is as before the first`() {
        fun ring(percent: Int) = profile(actions = Actions(stopMedia = false, goHome = false, volumes = mapOf(Volume.RING to percent)))
        night.start(ring(40)).send(Event.FinishNow)
        phone.diesAfter = 0
        night.start(ring(0)).send(Event.FinishNow).until("2027-01-10T22:10")
        assertEquals(3, phone[DeviceSetting.VOLUME_RING])
        assertEquals("in a third one too", 5, night.finished.changes.over(mapOf(DeviceSetting.VOLUME_RING to Change(3, 0))).getValue(DeviceSetting.VOLUME_RING).before)
        night.send(Event.RestoreNow)
        assertEquals(5, phone[DeviceSetting.VOLUME_RING])
    }

    @Test fun `killed when finishing halfway through a fade, the volume comes back`() {
        phone.diesAfter = 0
        night.start(profile(fade = 10)).until("2027-01-10T22:55").send(Event.FinishNow).until("2027-01-10T23:00")
        night.send(Event.RestoreNow)
        assertEquals(8, phone[DeviceSetting.VOLUME_MEDIA])
    }

    @Test fun `a slow execution that was given up for dead still delivers its report`() {
        val running = night.start(profile()).running
        val changes = mapOf(WIFI to Change(1, 0))
        val report = listOf(StepResult(Step.SETTING, Outcome.DONE, WIFI))
        val dead = Engine.next(Session.Executing(running, night.now, changes), Event.Tick, night.now + Engine.STUCK, LIMA).session
        assertTrue((dead as Session.Finished).interrupted)
        val told = Engine.next(dead, Event.Executed(report), night.now + Engine.STUCK + SECOND, LIMA).session as Session.Finished
        assertEquals(report, told.report)
        assertFalse(told.interrupted)
        assertTrue(told.canRestore)
    }

    @Test fun `killed during the question, it goes on when it comes back`() {
        night.start(profile()).until("2027-01-10T22:55").asleepUntil("2027-01-10T22:57")
        assertTrue(night.running.asking)
        assertEquals(1, night.times<Effect.Ask>().size)
        night.until("2027-01-10T23:00")
        assertEquals(0, phone[WIFI])
    }

    @Test fun `killed before reading the volume, the fade starts when it comes back`() {
        night.dies = { it is Effect.StartFade }
        night.start(profile(fade = 10, lead = 0)).until("2027-01-10T22:50")
        night.dies = { false }
        night.asleepUntil("2027-01-10T22:52")
        assertEquals(8, night.running.mediaVolume)
    }

    @Test fun `while acting, only extending or moving the end is an answer`() {
        val executing = Session.Executing(night.start(profile()).running, night.now, emptyMap())
        for (event in listOf(Event.Start(profile()), Event.Cancel, Event.FinishNow, Event.Dismiss, Event.CannotAsk)) {
            assertEquals(Next(executing), Engine.next(executing, event, night.now, LIMA))
        }
    }
}
