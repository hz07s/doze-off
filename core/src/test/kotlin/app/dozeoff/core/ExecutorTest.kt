package app.dozeoff.core

import app.dozeoff.core.DeviceSetting.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** D8. The order of the steps, and that one that fails never stops the rest. */
class ExecutorTest {
    private val phone = FakePhone()
    private val executor = Executor(phone)
    private val everything = Actions(
        closing = AppClosing(CloseMode.USED), wifiOff = true, bluetoothOff = true, syncOff = true, dnd = Dnd.ALARMS_ONLY,
        volumes = mapOf(Volume.MEDIA to 0, Volume.RING to 0), brightness = 0, screenTimeoutSeconds = 15, goHome = true, lockScreen = true,
    )

    private fun run(actions: Actions, mediaVolume: Int? = null) = runBlocking { executor.run(profile(actions = actions), 0, mediaVolume) }

    private fun position(order: String) = phone.orders.indexOfFirst { it.startsWith(order) }.also { assertTrue("$order missing", it >= 0) }

    @Test fun `sound, settings, Bluetooth, Wi-Fi, apps, home and lock, in that order`() {
        run(everything)
        val order = listOf("stopMedia", "write VOLUME_MEDIA", "write BLUETOOTH", "write WIFI", "close", "home", "lock")
        assertEquals(order, order.sortedBy { position(it) })
        assertEquals("stopMedia", phone.orders.first())
        assertEquals("lock", phone.orders.last())
        for (setting in listOf("VOLUME_RING", "DND", "SYNC", "BRIGHTNESS")) {
            assertTrue(position("write $setting") < position("write BLUETOOTH"))
        }
    }

    @Test fun `the screen timeout after closing the apps, or it would go off before`() {
        run(everything)
        assertTrue(position("close") < position("write SCREEN_TIMEOUT"))
        assertTrue(position("write SCREEN_TIMEOUT") < position("home"))
        phone.orders.clear()
        phone[SCREEN_TIMEOUT] = 60_000
        phone[WIFI] = 1
        run(Actions(stopMedia = false, goHome = false, wifiOff = true, screenTimeoutSeconds = 15))
        assertEquals(listOf("write WIFI 0", "write SCREEN_TIMEOUT 15000"), phone.orders)
    }

    @Test fun `the volumes before do not disturb, that would not let them move`() {
        run(everything)
        assertTrue(position("write VOLUME_RING") < position("write DND"))
    }

    @Test fun `the automatic brightness off before the brightness`() {
        run(everything)
        assertTrue(position("write AUTO_BRIGHTNESS") < position("write BRIGHTNESS"))
        assertEquals("with 0 the screen would be black", 1, phone[BRIGHTNESS])
    }

    @Test fun `putting back goes with the filter first and the automatic brightness last`() {
        val changes = runBlocking { executor.snapshot(profile(actions = everything), null) }
        run(everything)
        phone.orders.clear()
        runBlocking { executor.restore(changes) }
        assertEquals("write DND 1", phone.orders.first())
        assertEquals("write AUTO_BRIGHTNESS 1", phone.orders.last())
    }

    @Test fun `each step that fails is told and does not stop the others`() {
        phone.mediaThrows = true
        phone.throwsOnWrite += BLUETOOTH
        phone.throwsOnRead += SYNC
        phone.refuses[WIFI] = Outcome.NO_ACCESS
        phone.closingThrows = true
        val report = run(everything)
        fun of(setting: DeviceSetting) = report.single { it.setting == setting }.outcome
        assertEquals(Outcome.FAILED, report.single { it.step == Step.STOP_MEDIA }.outcome)
        assertEquals(Outcome.FAILED, of(BLUETOOTH))
        assertEquals(Outcome.FAILED, of(SYNC))
        assertEquals(Outcome.NO_ACCESS, of(WIFI))
        assertEquals(Outcome.FAILED, report.single { it.step == Step.CLOSE_APPS }.outcome)
        assertEquals(Outcome.DONE, of(DND))
        assertEquals("lock", phone.orders.last())
    }

    @Test fun `without access it does not say that there were no apps to close`() {
        phone.openApps = emptyList()
        fun closing() = run(everything).single { it.step == Step.CLOSE_APPS }.outcome
        assertEquals(Outcome.ALREADY, closing())
        phone.barrier = Outcome.NO_ACCESS
        assertEquals(Outcome.NO_ACCESS, closing())
    }

    @Test fun `looking at the phone does not break if something cannot be read`() {
        phone.throwsOnRead += SYNC
        val changes = runBlocking { executor.snapshot(profile(actions = everything), null) }
        assertTrue(SYNC !in changes)
        assertEquals(1, changes.getValue(WIFI).before)
    }

    @Test fun `what is already like that is not touched`() {
        phone[WIFI] = 0
        val report = run(Actions(stopMedia = false, goHome = false, wifiOff = true))
        assertEquals(Outcome.ALREADY, report.single().outcome)
        assertTrue(phone.orders.isEmpty())
    }

    @Test fun `a filter as strict or stricter is respected`() {
        // The person's own, or an automatic one like Bedtime: changing it would leave it on by hand for ever.
        val stricter = mapOf(
            Dnd.PRIORITY to listOf(2, 4, 3),
            Dnd.ALARMS_ONLY to listOf(4, 3),
            Dnd.SILENCE to listOf(3),
        )
        for ((wanted, filters) in stricter) for (filter in filters) {
            phone[DND] = filter
            val profile = profile(actions = Actions(stopMedia = false, goHome = false, dnd = wanted))
            assertTrue("$wanted over $filter", runBlocking { executor.snapshot(profile, null) }.isEmpty())
            assertEquals("$wanted over $filter", Outcome.ALREADY, run(profile.actions).single().outcome)
            assertEquals("$wanted over $filter", filter, phone[DND])
        }
        assertTrue(phone.orders.isEmpty())
    }

    @Test fun `a softer or unknown filter is changed and saved`() {
        val softer = mapOf(Dnd.PRIORITY to listOf(1, 0, 9), Dnd.ALARMS_ONLY to listOf(1, 2, 0, 9), Dnd.SILENCE to listOf(1, 2, 4, 0, 9))
        for ((wanted, filters) in softer) for (filter in filters) {
            phone[DND] = filter
            val profile = profile(actions = Actions(stopMedia = false, goHome = false, dnd = wanted))
            assertEquals("$wanted over $filter", filter, runBlocking { executor.snapshot(profile, null) }.getValue(DND).before)
            assertEquals(Outcome.DONE, run(profile.actions).single().outcome)
            assertEquals(phone.dndValue(wanted), phone[DND])
        }
    }

    @Test fun `the alarm clock is not touched unless asked`() {
        for (profile in Profiles.initial()) run(profile.actions)
        run(everything)
        assertEquals(6, phone[VOLUME_ALARM])
        run(Actions(volumes = mapOf(Volume.ALARM to 100)))
        assertEquals(7, phone[VOLUME_ALARM])
    }

    @Test fun `an empty profile does nothing`() {
        assertEquals(emptyList<StepResult>(), run(Actions(stopMedia = false, goHome = false)))
        assertTrue(phone.orders.isEmpty())
    }

    @Test fun `the protected apps are not closed`() {
        val report = run(Actions(stopMedia = false, goHome = false, closing = AppClosing(CloseMode.USED, keep = setOf("com.chat"))))
        assertEquals(listOf(AppResult("com.video", Outcome.DONE)), report.single().apps)
    }

    @Test fun `closing tells the worst that happened`() {
        phone.appOutcome = { if (it == "com.chat") Outcome.LOCKED else Outcome.DONE }
        assertEquals(Outcome.LOCKED, run(Actions(stopMedia = false, goHome = false, closing = AppClosing(CloseMode.USED))).single().outcome)
        assertEquals(Outcome.ALREADY, Executor.summary(emptyList()))
    }

    @Test fun `a low volume is not silence`() {
        assertEquals(0, Executor.portion(0, 7))
        assertEquals("5 % must not mute", 1, Executor.portion(5, 7))
        assertEquals(4, Executor.portion(50, 7))
        assertEquals(7, Executor.portion(100, 7))
        assertEquals(7, Executor.portion(300, 7))
        assertEquals(0, Executor.portion(50, 0))
    }

    @Test(expected = CancellationException::class)
    fun `cancelling the work is not a failure of a step`() {
        phone.diesAfter = 0
        run(everything)
    }
}
