package app.dozeoff.core

import app.dozeoff.core.DeviceSetting.BLUETOOTH
import app.dozeoff.core.DeviceSetting.VOLUME_MEDIA
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Headphones and loudspeaker each keep their own media volume: the one of the first never ends up in the second. */
class OutputTest {
    private val phone = FakePhone()
    private val executor = Executor(phone)
    private val silent = profile(actions = Actions(stopMedia = false, goHome = false, volumes = mapOf(Volume.MEDIA to 0)))

    private fun finish(profile: Profile, mediaVolume: Int? = null, mediaOutput: String? = null): Changes = runBlocking {
        val changes = executor.snapshot(profile, mediaVolume, mediaOutput)
        changes.settled(executor.run(profile, 0, mediaVolume, mediaOutput))
    }

    private fun restore(changes: Changes) = runBlocking { executor.restore(changes) }.associate { it.setting to it.outcome }

    @Test fun `the volume of the headphones waits for the headphones`() {
        phone.output = "headphones"
        phone[VOLUME_MEDIA] = 12
        val changes = finish(silent)
        phone.output = "speaker"
        phone[VOLUME_MEDIA] = 3
        assertEquals(mapOf(VOLUME_MEDIA to Outcome.OTHER_OUTPUT), restore(changes))
        assertEquals(3, phone[VOLUME_MEDIA])
        phone.output = "headphones"
        assertEquals(mapOf(VOLUME_MEDIA to Outcome.DONE), restore(changes))
        assertEquals(12, phone[VOLUME_MEDIA])
    }

    @Test fun `also when the loudspeaker is already at that same level`() {
        phone.output = "headphones"
        phone[VOLUME_MEDIA] = 12
        val changes = finish(silent)
        phone.output = "speaker"
        phone[VOLUME_MEDIA] = 12
        assertEquals("the headphones are still at 0", mapOf(VOLUME_MEDIA to Outcome.OTHER_OUTPUT), restore(changes))
    }

    @Test fun `without knowing the output it goes back as always`() {
        val changes = finish(silent)
        phone[VOLUME_MEDIA] = 0
        assertEquals(mapOf(VOLUME_MEDIA to Outcome.DONE), restore(changes.mapValues { it.value.copy(output = null) }))
        assertEquals(8, phone[VOLUME_MEDIA])
    }

    @Test fun `headphones that come off in the middle of the fade keep their original volume`() {
        phone.output = "headphones"
        // Faded from 10 to 6 when they came off.
        phone[VOLUME_MEDIA] = 6
        phone.output = "speaker"
        phone[VOLUME_MEDIA] = 4
        val changes = finish(profile(actions = Actions(stopMedia = true, goHome = false)), 10, "headphones")
        assertEquals("the level of the headphones never sounds in the room", 4, phone[VOLUME_MEDIA])
        phone.output = "headphones"
        restore(changes)
        assertEquals(10, phone[VOLUME_MEDIA])
    }

    @Test fun `two nights with different outputs are not mixed`() {
        phone.output = "headphones"
        phone[VOLUME_MEDIA] = 12
        val first = finish(silent)
        phone.output = "speaker"
        phone[VOLUME_MEDIA] = 5
        val both = first.over(finish(silent))
        restore(both)
        assertEquals(5, phone[VOLUME_MEDIA])
    }

    @Test fun `two nights with the same headphones go back to the first one`() {
        phone.output = "headphones"
        phone[VOLUME_MEDIA] = 12
        val both = finish(silent).over(finish(silent))
        assertEquals("headphones", both.getValue(VOLUME_MEDIA).output)
        restore(both)
        assertEquals(12, phone[VOLUME_MEDIA])
    }

    @Test fun `what this phone does not have is not a failure of the phone`() {
        phone.lacks += BLUETOOTH
        phone.values -= BLUETOOTH
        val report = runBlocking { executor.run(profile(actions = Actions(stopMedia = false, goHome = false, bluetoothOff = true)), 0, null) }
        assertEquals(Outcome.UNSUPPORTED, report.single().outcome)
        assertTrue(phone.orders.isEmpty())
    }

    @Test fun `an app chosen by hand that is never closed is told about`() {
        phone.neverClosed = setOf("com.clock")
        val closing = AppClosing(CloseMode.CHOSEN, setOf("com.clock", "com.video"))
        fun close() = runBlocking { executor.run(profile(actions = Actions(stopMedia = false, goHome = false, closing = closing)), 0, null) }.single()
        assertEquals(setOf(AppResult("com.video", Outcome.DONE), AppResult("com.clock", Outcome.PROTECTED)), close().apps.toSet())
        assertEquals(Outcome.PROTECTED, close().outcome)
        phone.closingThrows = true
        assertEquals("even if the rest breaks", listOf(AppResult("com.clock", Outcome.PROTECTED)), close().apps)
    }
}
