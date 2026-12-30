package app.dozeoff.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** D6. The person is always asked before anything is turned off, and always has time to answer. */
class WarningTest {
    private val night = Night()

    private fun wifi() = night.phone[DeviceSetting.WIFI]

    @Test fun `asks ten minutes before and acts at the end if nobody answers`() {
        night.start(profile(minutes = 60)).until("2027-01-10T22:49:59")
        assertTrue(night.times<Effect.Ask>().isEmpty())
        night.until("2027-01-10T22:50")
        assertTrue(night.running.asking)
        night.until("2027-01-10T22:59:59")
        assertEquals(1, wifi())
        night.until("2027-01-10T23:00")
        assertEquals(0, wifi())
        assertEquals(1, night.times<Effect.Ask>().size)
        assertTrue(night.session is Session.Finished)
    }

    @Test fun `the question is taken away when the time comes`() {
        night.start(profile()).until("2027-01-10T23:00")
        assertEquals(1, night.times<Effect.StopAsking>().size)
    }

    @Test fun `without a warning in the profile it acts without asking`() {
        night.start(profile(lead = 0)).until("2027-01-10T23:00")
        assertTrue(night.times<Effect.Ask>().isEmpty())
        assertEquals(0, wifi())
    }

    @Test fun `if the phone wakes up late but before the end, it asks and leaves two minutes`() {
        night.start(profile()).asleepUntil("2027-01-10T22:59:30")
        assertTrue(night.running.asking)
        night.until("2027-01-10T23:01:29")
        assertEquals(1, wifi())
        night.until("2027-01-10T23:01:30")
        assertEquals(0, wifi())
    }

    @Test fun `if the phone wakes up after the end, it asks before acting`() {
        night.start(profile()).asleepUntil("2027-01-10T23:20")
        assertTrue(night.running.asking)
        assertEquals(1, wifi())
        night.until("2027-01-10T23:22")
        assertEquals(0, wifi())
    }

    @Test fun `a slightly late warning does not move the end`() {
        night.start(profile()).asleepUntil("2027-01-10T22:52")
        assertEquals(time("2027-01-10T23:00"), night.running.endAt)
    }

    @Test fun `a timer shorter than the notice asks halfway`() {
        night.start(profile(minutes = 6, lead = 10)).until("2027-01-10T22:03")
        assertTrue(night.running.asking)
        night.until("2027-01-10T22:06")
        assertEquals(0, wifi())
    }

    @Test fun `the shortest timer still leaves half a minute to answer`() {
        night.start(profile(minutes = 1)).until("2027-01-10T22:01")
        assertTrue(night.times<Effect.Execute>().single() - night.times<Effect.Ask>().single() >= 30 * SECOND)
    }

    @Test fun `an hour of the clock that is seconds away still leaves half a minute to answer`() {
        val night = Night("2027-01-10T22:59:56")
        night.start(profile(), Goal.At(23, 0)).until("2027-01-10T23:05")
        assertTrue(night.times<Effect.Execute>().single() - night.times<Effect.Ask>().single() >= 30 * SECOND)
    }

    @Test fun `extending during the question takes it away and asks again before the new end`() {
        night.start(profile()).until("2027-01-10T22:55").send(Event.Extend(15))
        assertFalse(night.running.asking)
        assertEquals(1, night.times<Effect.StopAsking>().size)
        assertEquals(time("2027-01-10T23:15"), night.running.endAt)
        night.until("2027-01-10T23:04:59")
        assertFalse(night.running.asking)
        night.until("2027-01-10T23:05")
        assertTrue(night.running.asking)
        night.until("2027-01-10T23:14:59")
        assertEquals(1, wifi())
        night.until("2027-01-10T23:15")
        assertEquals(0, wifi())
    }

    @Test fun `an extension shorter than the notice also asks again`() {
        night.start(profile()).until("2027-01-10T22:59").send(Event.Extend(5)).until("2027-01-10T23:05")
        assertEquals(2, night.times<Effect.Ask>().size)
        assertEquals(listOf(time("2027-01-10T23:05")), night.times<Effect.Execute>())
        assertTrue(night.times<Effect.Ask>().last() > time("2027-01-10T22:59"))
    }

    @Test fun `extending before the question also works`() {
        night.start(profile()).until("2027-01-10T22:10").send(Event.Extend(30))
        assertEquals(time("2027-01-10T23:30"), night.running.endAt)
        assertEquals(30, night.running.extended)
    }

    @Test fun `extending when the end already passed counts from now`() {
        night.start(profile())
        night.now = time("2027-01-10T23:10")
        night.send(Event.Extend(15))
        assertEquals(time("2027-01-10T23:25"), night.running.endAt)
        assertEquals(1, wifi())
    }

    @Test fun `the minutes added are the ones really added`() {
        night.start(profile()).send(Event.Extend(0)).send(Event.Extend(-5)).send(Event.Extend(15))
        assertEquals(time("2027-01-10T23:17"), night.running.endAt)
        assertEquals(17, night.running.extended)
    }

    @Test fun `moving the end closer than the notice asks again`() {
        night.start(profile()).until("2027-01-10T22:52").send(Event.MoveEnd(Goal.At(22, 56)))
        assertFalse(night.running.asking)
        night.until("2027-01-10T22:56")
        assertEquals(2, night.times<Effect.Ask>().size)
        assertEquals(0, wifi())
    }

    @Test fun `moving the end later forgets the old one`() {
        night.start(profile()).send(Event.MoveEnd(Goal.At(1, 0))).until("2027-01-11T00:49")
        assertTrue(night.asked.isEmpty())
        night.until("2027-01-11T01:00")
        assertEquals(0, wifi())
    }

    @Test fun `finish now does not ask`() {
        night.start(profile()).send(Event.FinishNow)
        assertEquals(0, wifi())
        assertTrue(night.session is Session.Finished)
    }

    @Test fun `finish now during the question takes it away`() {
        night.start(profile()).until("2027-01-10T22:51").send(Event.FinishNow)
        assertEquals(1, night.times<Effect.StopAsking>().size)
        assertEquals(0, wifi())
    }

    @Test fun `cancelling touches nothing`() {
        night.start(profile()).until("2027-01-10T22:55").send(Event.Cancel)
        assertEquals(Session.Idle, night.session)
        night.until("2027-01-11T12:00")
        assertEquals(1, wifi())
        assertTrue(night.phone.orders.isEmpty())
    }

    @Test fun `starting another one replaces the first and takes its question away`() {
        night.start(profile()).until("2027-01-10T22:55").start(profile(minutes = 30))
        assertEquals(1, night.times<Effect.StopAsking>().size)
        night.until("2027-01-10T23:24:59")
        assertEquals(1, wifi())
    }

    @Test fun `extending just when it was about to act wins`() {
        night.dies = { it is Effect.Execute }
        night.start(profile()).until("2027-01-10T23:00").send(Event.Extend(15))
        // The snapshot asked for before the extension arrives now.
        night.send(Event.Began(emptyMap()))
        assertTrue("was awake and it acted anyway: ${night.session}", night.session is Session.Running)
    }

    // D6: a question that nobody could see, or that was seen long ago, is not a question.

    @Test fun `turned on again after the end, it asks once more although it had already asked`() {
        night.start(profile()).until("2027-01-10T22:55").asleepUntil("2027-01-10T23:20")
        assertEquals(1, wifi())
        assertTrue(night.running.asking)
        assertEquals(2, night.times<Effect.Ask>().size)
        night.until("2027-01-10T23:21:59")
        assertEquals(1, wifi())
        night.until("2027-01-10T23:22")
        assertEquals(0, wifi())
    }

    @Test fun `a few seconds late it does not ask twice`() {
        night.start(profile()).until("2027-01-10T22:55").asleepUntil("2027-01-10T23:00:59")
        assertEquals(1, night.times<Effect.Ask>().size)
        assertEquals(0, wifi())
    }

    @Test fun `always waking up late does not ask for ever`() {
        night.start(profile()).until("2027-01-10T22:50")
        while (night.session is Session.Running && night.now < time("2027-01-11T03:00")) {
            night.now = Engine.wakeAt(night.session)!! + 9 * MINUTE
            night.send(Event.Tick)
        }
        assertTrue("${night.session}", night.session is Session.Missed)
        assertTrue(night.now <= time("2027-01-11T00:12"))
        assertEquals(1, wifi())
        assertEquals("the end the person knows", time("2027-01-10T23:00"), (night.session as Session.Missed).endAt)
    }

    @Test fun `asked just before the hour late, it still acts on time`() {
        night.start(profile()).asleepUntil("2027-01-10T23:59").until("2027-01-11T00:01")
        assertEquals(0, wifi())
    }

    @Test fun `without a warning, late it acts without asking`() {
        night.start(profile(lead = 0)).asleepUntil("2027-01-10T23:20")
        assertEquals(0, wifi())
    }

    @Test fun `killed when about to act and turned on later, it asks again`() {
        night.dies = { it is Effect.Execute }
        night.start(profile()).until("2027-01-10T23:00")
        night.dies = { false }
        night.asleepUntil("2027-01-10T23:20")
        assertEquals(1, wifi())
        assertTrue(night.running.asking)
        // An answer from before being killed no longer counts.
        assertTrue(Engine.next(night.session, Event.Began(emptyMap()), night.now, LIMA).session is Session.Running)
    }

    @Test fun `killed after finish now and turned on later, it does not ask`() {
        night.dies = { it is Effect.Execute }
        night.start(profile()).until("2027-01-10T22:20").send(Event.FinishNow)
        night.dies = { false }
        night.asleepUntil("2027-01-10T22:40")
        assertEquals(0, wifi())
        assertTrue(night.times<Effect.Ask>().isEmpty())
    }

    @Test fun `a question that could not be shown means not acting`() {
        night.start(profile(fade = 20)).until("2027-01-10T22:50").send(Event.CannotAsk)
        assertEquals(Session.Missed(night.asked.map { it.second }.filterIsInstance<Effect.Ask>().single().running.profile, time("2027-01-10T23:00"), null, MissedCause.CANNOT_ASK), night.session)
        assertEquals(1, night.times<Effect.StopAsking>().size)
        assertEquals(8, night.phone[DeviceSetting.VOLUME_MEDIA])
        night.until("2027-01-11T12:00")
        assertEquals(1, wifi())
        assertTrue(night.times<Effect.Execute>().isEmpty())
    }

    @Test fun `a question that could not be shown keeps what was pending`() {
        night.start(profile(restore = Restore.At(7, 0))).until("2027-01-11T01:00")
        night.start(profile()).until("2027-01-11T01:50").send(Event.CannotAsk).until("2027-01-11T07:00")
        assertEquals(1, wifi())
    }

    @Test fun `without a question on screen, that it cannot be shown changes nothing`() {
        night.start(profile())
        val before = night.session
        night.send(Event.CannotAsk)
        assertEquals(before, night.session)
    }

    @Test fun `editing the profile does not change the timer that is running`() {
        val original = profile()
        night.start(original)
        assertEquals(original, night.running.profile)
    }

    @Test fun `events that do not apply change nothing`() {
        for (event in listOf(
            Event.Extend(5), Event.MoveEnd(Goal.After(5)), Event.Cancel, Event.FinishNow, Event.Tick, Event.FadeStarted(3),
            Event.Began(emptyMap()), Event.Executed(emptyList()), Event.RestoreNow, Event.Restored(emptyList()), Event.Dismiss,
        )) {
            assertEquals(Next(Session.Idle), Engine.next(Session.Idle, event, night.now, LIMA))
        }
    }
}
