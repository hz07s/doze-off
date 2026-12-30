package app.dozeoff.core

import app.dozeoff.core.DeviceSetting.VOLUME_ALARM
import app.dozeoff.core.DeviceSetting.VOLUME_NOTIFICATION
import app.dozeoff.core.DeviceSetting.VOLUME_RING
import app.dozeoff.core.DeviceSetting.WIFI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** D7. The phone wakes up as the person left it, except for what the person changed later. */
class RestoreTest {
    private val night = Night()
    private val phone = night.phone
    private val nothing = Actions(stopMedia = false, goHome = false)
    private fun volumes(vararg volumes: Pair<Volume, Int>) = nothing.copy(volumes = mapOf(*volumes))

    @Test fun `everything comes back at its time`() {
        val before = phone.values.toMap()
        val all = Actions(
            wifiOff = true, bluetoothOff = true, syncOff = true, dnd = Dnd.SILENCE, brightness = 5, screenTimeoutSeconds = 15,
            volumes = Volume.entries.associateWith { 0 },
        )
        night.start(profile(actions = all, restore = Restore.At(7, 0))).until("2027-01-11T06:59")
        assertEquals(0, phone[WIFI])
        night.until("2027-01-11T07:00")
        assertEquals(before, phone.values)
        assertFalse(night.finished.canRestore)
        assertNull(Engine.wakeAt(night.session))
    }

    @Test fun `a while after finishing`() {
        night.start(profile(restore = Restore.After(90))).until("2027-01-11T00:29")
        assertEquals(0, phone[WIFI])
        night.until("2027-01-11T00:30")
        assertEquals(1, phone[WIFI])
    }

    @Test fun `by hand nothing comes back alone`() {
        night.start(profile()).until("2027-01-20T00:00")
        assertEquals(0, phone[WIFI])
        night.send(Event.RestoreNow)
        assertEquals(1, phone[WIFI])
    }

    @Test fun `by hand is also possible before the hour, and only once`() {
        night.start(profile(restore = Restore.At(7, 0))).until("2027-01-11T03:00").send(Event.RestoreNow)
        assertEquals(1, phone[WIFI])
        phone[WIFI] = 0
        night.send(Event.RestoreNow).until("2027-01-11T08:00")
        assertEquals(0, phone[WIFI])
    }

    @Test fun `what the person changed later is respected`() {
        night.start(profile(actions = volumes(Volume.RING to 0, Volume.NOTIFICATION to 0), restore = Restore.At(7, 0)))
        night.until("2027-01-11T01:00")
        phone[VOLUME_RING] = 2
        night.until("2027-01-11T07:00")
        assertEquals(2, phone[VOLUME_RING])
        assertEquals(4, phone[VOLUME_NOTIFICATION])
    }

    @Test fun `a volume that the phone does not let go so low also comes back`() {
        phone.lowest[VOLUME_ALARM] = 1
        night.start(profile(actions = volumes(Volume.ALARM to 0))).until("2027-01-10T23:00")
        assertEquals(1, phone[VOLUME_ALARM])
        night.send(Event.RestoreNow)
        assertEquals("the alarm clock would sound at the minimum for ever", 6, phone[VOLUME_ALARM])
    }

    @Test fun `a volume that does not go so low comes back after two nights too`() {
        phone.lowest[VOLUME_ALARM] = 1
        repeat(2) { night.start(profile(actions = volumes(Volume.ALARM to 0))).send(Event.FinishNow) }
        night.send(Event.RestoreNow)
        assertEquals(6, phone[VOLUME_ALARM])
    }

    @Test fun `ring and notification tied together also come back`() {
        phone.ringMovesNotification = true
        phone[VOLUME_NOTIFICATION] = 5
        night.start(profile(actions = volumes(Volume.RING to 50, Volume.NOTIFICATION to 0))).until("2027-01-10T23:00")
        night.send(Event.RestoreNow)
        assertEquals(5, phone[VOLUME_RING])
        assertEquals(5, phone[VOLUME_NOTIFICATION])
    }

    @Test fun `what could not be turned off is not turned on over the person later`() {
        phone.refuses[WIFI] = Outcome.FAILED
        night.start(profile(restore = Restore.At(7, 0))).until("2027-01-10T23:00")
        phone.refuses.clear()
        phone[WIFI] = 0 // The person does it.
        night.until("2027-01-11T07:00")
        assertEquals(0, phone[WIFI])
    }

    @Test fun `what was already like that leaves nothing to put back`() {
        phone[WIFI] = 0
        night.start(profile(restore = Restore.At(7, 0))).until("2027-01-10T23:00")
        assertFalse(night.finished.canRestore)
        assertNull(night.finished.restoreAt)
    }

    @Test fun `if something cannot be put back it is not forgotten`() {
        night.start(profile(restore = Restore.At(7, 0))).until("2027-01-10T23:00")
        phone.refuses[WIFI] = Outcome.FAILED
        night.until("2027-01-11T08:00")
        assertTrue("Wi-Fi stayed off and nobody knows", night.finished.canRestore)
        phone.refuses.clear()
        night.send(Event.RestoreNow)
        assertEquals(1, phone[WIFI])
        assertFalse(night.finished.canRestore)
    }

    @Test fun `a setting that cannot be read is not touched, because it could not come back`() {
        phone.values.remove(WIFI)
        night.start(profile()).until("2027-01-10T23:00")
        assertTrue(phone.orders.isEmpty())
        assertEquals(Outcome.FAILED, night.finished.report.single().outcome)
    }

    @Test fun `the report can be closed, but not what is still to come back`() {
        night.start(profile(restore = Restore.At(7, 0))).until("2027-01-10T23:00").send(Event.Dismiss)
        assertTrue(night.session is Session.Finished)
        night.until("2027-01-11T07:00").send(Event.Dismiss)
        assertEquals(Session.Idle, night.session)
    }

    // Another timer while the changes of the previous one are still pending.

    @Test fun `cancelling a second timer goes back to what was pending`() {
        night.start(profile(restore = Restore.At(7, 0))).until("2027-01-11T01:00")
        val first = night.session
        night.start(profile()).until("2027-01-11T01:30").send(Event.Cancel)
        assertEquals(first, night.session)
        night.until("2027-01-11T07:00")
        assertEquals(1, phone[WIFI])
    }

    @Test fun `after two timers the phone is as before the first`() {
        val ring = profile(actions = volumes(Volume.RING to 50), restore = Restore.At(7, 0))
        night.start(ring).until("2027-01-11T01:00")
        night.start(profile(actions = volumes(Volume.RING to 0), restore = Restore.At(8, 0))).until("2027-01-11T02:00")
        assertEquals(0, phone[VOLUME_RING])
        night.until("2027-01-11T08:00")
        assertEquals(5, phone[VOLUME_RING])
    }

    @Test fun `a second timer also remembers what was to be put back by hand`() {
        night.start(profile(actions = volumes(Volume.RING to 0))).until("2027-01-11T01:00")
        night.start(profile(actions = volumes(Volume.RING to 0))).until("2027-01-11T02:00").send(Event.RestoreNow)
        assertEquals("the volume of before was lost for ever", 5, phone[VOLUME_RING])
    }

    @Test fun `what the person changed between two timers is what counts`() {
        night.start(profile(actions = volumes(Volume.RING to 0), restore = Restore.At(7, 0))).until("2027-01-11T01:00")
        phone[VOLUME_RING] = 2
        night.start(profile(actions = volumes(Volume.RING to 0), restore = Restore.At(7, 0))).until("2027-01-11T07:00")
        assertEquals(2, phone[VOLUME_RING])
    }

    @Test fun `a volume muted by do not disturb does not hide the one before`() {
        // With the filter on, Android reads 0 whatever the volume is.
        val old = mapOf(VOLUME_RING to Change(before = 5, left = 3))
        assertEquals(5, old.over(mapOf(VOLUME_RING to Change(before = 0, left = 3))).getValue(VOLUME_RING).before)
    }

    @Test fun `the filter left by the previous timer still goes back to the one before`() {
        for (second in listOf(Dnd.PRIORITY, Dnd.ALARMS_ONLY, Dnd.SILENCE)) {
            val night = Night()
            night.start(profile(actions = nothing.copy(dnd = Dnd.ALARMS_ONLY))).send(Event.FinishNow)
            night.start(profile(actions = nothing.copy(dnd = second))).send(Event.FinishNow)
            assertEquals(if (second == Dnd.SILENCE) 3 else 4, night.phone[DeviceSetting.DND])
            night.send(Event.RestoreNow)
            assertEquals("after $second", FakePhone.ALL, night.phone[DeviceSetting.DND])
        }
    }

    @Test fun `a filter the person chose between two timers is left alone`() {
        night.start(profile(actions = nothing.copy(dnd = Dnd.ALARMS_ONLY))).send(Event.FinishNow)
        phone[DeviceSetting.DND] = 2
        night.start(profile(actions = nothing.copy(dnd = Dnd.PRIORITY))).send(Event.FinishNow).send(Event.RestoreNow)
        assertEquals(2, phone[DeviceSetting.DND])
    }

    @Test fun `restoring in the middle of the second timer does not break it`() {
        night.start(profile(restore = Restore.At(7, 0))).until("2027-01-11T06:30")
        night.start(profile(minutes = 60, restore = Restore.At(9, 0))).until("2027-01-11T07:00")
        assertEquals(1, phone[WIFI])
        assertNull(night.running.pending)
        night.until("2027-01-11T07:30")
        assertEquals(0, phone[WIFI])
        night.until("2027-01-11T09:00")
        assertEquals(1, phone[WIFI])
    }

    @Test fun `restoring and finishing at the same moment ends finished`() {
        night.start(profile(restore = Restore.At(7, 0))).until("2027-01-11T06:00")
        night.start(profile(minutes = 60)).until("2027-01-11T07:00")
        assertEquals("the restore undid what had just been done", 0, phone[WIFI])
        night.until("2027-01-11T07:30")
        assertEquals(0, phone[WIFI])
        night.send(Event.RestoreNow)
        assertEquals(1, phone[WIFI])
    }

    @Test fun `a restore that ends while the next one is acting loses nothing`() {
        val changes = mapOf(WIFI to Change(1, 0))
        val running = night.start(profile()).running
        val executing = Session.Executing(running, night.now, changes)
        assertEquals(executing, Engine.next(executing, Event.Restored(emptyList()), night.now, LIMA).session)
    }

    @Test fun `a pending restore during a fade does not lose the volume`() {
        night.start(profile(actions = volumes(Volume.MEDIA to 20), restore = Restore.At(7, 0))).until("2027-01-11T06:00")
        night.start(profile(minutes = 65, fade = 20, actions = nothing.copy(stopMedia = true))).until("2027-01-11T07:10")
        night.send(Event.RestoreNow)
        assertEquals(8, phone[DeviceSetting.VOLUME_MEDIA])
    }

    @Test fun `what was due during the fade does not undo what was just done`() {
        night.start(profile(restore = Restore.At(7, 0))).until("2027-01-11T06:00")
        night.start(profile(minutes = 65, fade = 20)).until("2027-01-11T07:30")
        assertEquals(0, phone[DeviceSetting.WIFI])
        night.send(Event.RestoreNow)
        assertEquals(1, phone[DeviceSetting.WIFI])
    }

    @Test fun `while it is being put back it is not asked for again`() {
        night.dies = { it is Effect.Restore }
        night.start(profile(restore = Restore.At(7, 0))).until("2027-01-11T07:00")
        night.send(Event.Tick).send(Event.Tick)
        assertEquals(1, night.times<Effect.Restore>().size)
        night.dies = { false }
        night.until("2027-01-11T07:05")
        assertNotNull(night.finished.restoredAt)
        assertEquals(1, phone[WIFI])
    }
}
