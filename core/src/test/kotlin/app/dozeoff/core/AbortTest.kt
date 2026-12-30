package app.dozeoff.core

import app.dozeoff.core.DeviceSetting.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The person answers when things are already being turned off: the answer counts, and the phone goes back. */
class AbortTest {
    private val night = Night()
    private val phone = night.phone
    private val radios = Actions(stopMedia = false, goHome = false, bluetoothOff = true, wifiOff = true, volumes = mapOf(Volume.RING to 0))

    /** The person answers when so many orders have already been given. */
    private fun answer(orders: Int, event: Event = Event.Extend(15), profile: Profile = profile(actions = radios)) {
        night.answersWhileActing = orders to event
        night.start(profile).until("2027-01-10T23:00")
    }

    @Test fun `extending puts back what was done and asks again before the new end`() {
        val before = phone.values.toMap()
        answer(2)
        assertEquals(before, phone.values)
        assertEquals(time("2027-01-10T23:15"), night.running.endAt)
        assertEquals(15, night.running.extended)
        assertFalse(night.running.asking)
        night.until("2027-01-10T23:14:59")
        assertEquals(2, night.times<Effect.Ask>().size)
        assertEquals(before, phone.values)
        night.until("2027-01-10T23:15")
        assertEquals(0, phone[WIFI])
        night.send(Event.RestoreNow)
        assertEquals(before, phone.values)
    }

    @Test fun `moving the end does the same`() {
        answer(3, Event.MoveEnd(Goal.At(1, 0)))
        assertEquals(1, phone[WIFI])
        assertEquals(time("2027-01-11T01:00"), night.running.endAt)
    }

    @Test fun `the report of the execution cut short does not count`() {
        answer(1)
        assertTrue(night.session is Session.Running)
        assertEquals(1, night.times<Effect.Abort>().size)
    }

    @Test fun `the volume lowered by the fade comes back`() {
        answer(0, profile = profile(fade = 10, actions = Actions()))
        assertEquals(8, phone[VOLUME_MEDIA])
        night.until("2027-01-10T23:06")
        assertTrue(phone[VOLUME_MEDIA]!! in 6..8)
    }

    @Test fun `after finish now, extending counts from now and asks`() {
        night.answersWhileActing = 1 to Event.Extend(30)
        night.start(profile(actions = radios)).until("2027-01-10T22:10").send(Event.FinishNow)
        assertEquals(time("2027-01-10T22:40"), night.running.endAt)
        night.until("2027-01-10T22:40")
        assertEquals(1, night.times<Effect.Ask>().size)
    }

    @Test fun `only what this one did goes back, not what was pending from the previous`() {
        night.start(profile(actions = Actions(stopMedia = false, goHome = false, wifiOff = true, volumes = mapOf(Volume.RING to 50)), restore = Restore.At(7, 0)))
        night.send(Event.FinishNow)
        val pending = night.finished
        night.answersWhileActing = 9 to Event.Extend(60)
        night.start(profile(actions = radios)).send(Event.FinishNow)
        assertEquals("as the first one left it", 0, phone[WIFI])
        assertEquals(4, phone[VOLUME_RING])
        assertEquals(1, phone[BLUETOOTH])
        assertEquals(pending, night.running.pending)
        night.send(Event.Cancel).until("2027-01-11T07:00")
        assertEquals(1, phone[WIFI])
        assertEquals(5, phone[VOLUME_RING])
    }

    @Test fun `ring and notifications tied together also go back`() {
        phone.ringMovesNotification = true
        phone[VOLUME_NOTIFICATION] = 5
        answer(2, profile = profile(actions = Actions(stopMedia = false, wifiOff = true, volumes = mapOf(Volume.RING to 50, Volume.NOTIFICATION to 0))))
        assertEquals("dragged by the notifications, it seemed changed by the person", 5, phone[VOLUME_RING])
        assertEquals(5, phone[VOLUME_NOTIFICATION])
    }

    @Test fun `if it could not be put back, the original is not lost`() {
        night.dies = { it is Effect.Abort }
        answer(9)
        night.dies = { false }
        assertEquals(0, phone[WIFI])
        night.until("2027-01-10T23:15").send(Event.RestoreNow)
        assertEquals(1, phone[WIFI])
        assertEquals(1, phone[BLUETOOTH])
        assertEquals(5, phone[VOLUME_RING])
    }

    @Test fun `cancelling after an undo that failed does not forget it`() {
        night.dies = { it is Effect.Abort }
        answer(9)
        assertEquals(0, phone[WIFI])
        night.dies = { false }
        night.send(Event.Cancel).until("2027-01-10T23:05")
        assertEquals("cancelled, and Wi-Fi stays off for ever", 1, phone[WIFI])
        assertEquals(5, phone[VOLUME_RING])
        assertTrue(night.finished.cutShort)
    }

    @Test fun `if the phone refuses the undo, it can be tried again by hand after cancelling`() {
        night.watch = { event, _ -> if (event is Event.Extend) phone.refuses[WIFI] = Outcome.FAILED }
        answer(9)
        night.send(Event.Cancel).until("2027-01-10T23:05")
        assertEquals(0, phone[WIFI])
        assertTrue(night.finished.canRestore)
        phone.refuses.clear()
        night.send(Event.RestoreNow)
        assertEquals(1, phone[WIFI])
    }

    @Test fun `starting another one after an undo that failed does not forget it`() {
        night.dies = { it is Effect.Abort }
        answer(9)
        night.dies = { false }
        night.start(profile(minutes = 90)).until("2027-01-11T00:00")
        assertEquals(1, phone[WIFI])
        assertEquals(1, phone[BLUETOOTH])
    }

    @Test fun `missing the night after an undo that failed does not forget it`() {
        night.dies = { it is Effect.Abort }
        answer(9)
        night.dies = { false }
        night.asleepUntil("2027-01-11T06:00").until("2027-01-11T06:05")
        assertTrue(night.session is Session.Missed)
        assertEquals(1, phone[WIFI])
    }

    @Test fun `cancelling after an undo that failed keeps what was pending too`() {
        night.start(profile(actions = Actions(stopMedia = false, goHome = false, volumes = mapOf(Volume.RING to 50)), restore = Restore.At(7, 0)))
        night.send(Event.FinishNow)
        night.dies = { it is Effect.Abort }
        night.answersWhileActing = 9 to Event.Extend(60)
        night.start(profile(actions = radios)).send(Event.FinishNow)
        night.dies = { false }
        night.send(Event.Cancel).until("2027-01-11T07:00")
        assertEquals(5, phone[VOLUME_RING])
        assertEquals(1, phone[WIFI])
    }

    @Test fun `once undone, cancelling leaves nothing behind`() {
        answer(9)
        assertTrue(night.running.aborted.isEmpty())
        night.send(Event.Cancel)
        assertEquals(Session.Idle, night.session)
    }

    @Test fun `cancelling while it is being undone ends clean when it is known`() {
        night.dies = { it is Effect.Abort }
        answer(9)
        night.send(Event.Cancel)
        night.send(Event.Executed(emptyList()))
        assertTrue(night.finished.cutShort)
        night.send(Event.Aborted(listOf(StepResult(Step.SETTING, Outcome.DONE, WIFI))))
        assertEquals(Session.Idle, night.session)
    }

    @Test fun `cut short twice, everything still comes back`() {
        val before = phone.values.toMap()
        answer(2)
        night.answersWhileActing = 3 to Event.Extend(15)
        night.until("2027-01-10T23:15")
        assertEquals(before, phone.values)
        night.until("2027-01-10T23:30").send(Event.RestoreNow)
        assertEquals(before, phone.values)
    }
}
