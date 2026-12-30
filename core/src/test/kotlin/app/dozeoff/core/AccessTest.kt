package app.dozeoff.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** Only what the profile uses is asked for. */
class AccessTest {
    private val always = setOf(Access.BATTERY, Access.AUTOSTART, Access.NOTIFICATIONS)
    private val nothing = Actions(stopMedia = false, goHome = false)

    private fun extra(actions: Actions) = profile(actions = actions).requiredAccess() - always

    @Test fun `the least`() = assertEquals(always, profile(lead = 0, actions = nothing).requiredAccess())

    @Test fun `radios and sound need nothing`() =
        assertEquals(emptySet<Access>(), extra(nothing.copy(stopMedia = true, wifiOff = true, bluetoothOff = true, syncOff = true, volumes = mapOf(Volume.MEDIA to 0, Volume.ALARM to 0))))

    @Test fun `do not disturb`() = assertEquals(setOf(Access.DND), extra(nothing.copy(dnd = Dnd.PRIORITY)))

    @Test fun `silencing the ringtone needs it too, lowering it does not`() {
        for (volume in listOf(Volume.RING, Volume.NOTIFICATION, Volume.SYSTEM)) {
            assertEquals(setOf(Access.DND), extra(nothing.copy(volumes = mapOf(volume to 0))))
            assertEquals(emptySet<Access>(), extra(nothing.copy(volumes = mapOf(volume to 5))))
        }
    }

    @Test fun screen() {
        assertEquals(setOf(Access.WRITE_SETTINGS), extra(nothing.copy(brightness = 0)))
        assertEquals(setOf(Access.WRITE_SETTINGS), extra(nothing.copy(screenTimeoutSeconds = 15)))
    }

    @Test fun accessibility() {
        assertEquals(setOf(Access.ACCESSIBILITY), extra(nothing.copy(goHome = true)))
        assertEquals(setOf(Access.ACCESSIBILITY), extra(nothing.copy(lockScreen = true)))
        assertEquals(setOf(Access.ACCESSIBILITY), extra(nothing.copy(closing = AppClosing(CloseMode.ON_SCREEN))))
    }
}
