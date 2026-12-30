package app.dozeoff.core

import app.dozeoff.core.DeviceSetting.VOLUME_MEDIA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sound goes down little by little, never by surprise, and the volume always comes back. */
class FadeTest {
    private val night = Night()
    private val music = Actions(stopMedia = true, goHome = false)
    private fun media() = night.phone[VOLUME_MEDIA]

    @Test fun `goes down during the last minutes until silence`() {
        night.phone.media = Outcome.FAILED // So that the volume stays as the fade left it.
        night.start(profile(fade = 10, actions = music)).until("2027-01-10T22:50")
        assertEquals(8, media())
        night.until("2027-01-10T22:55")
        assertEquals(4, media())
        night.until("2027-01-10T22:59:59")
        assertEquals(0, media())
    }

    @Test fun `never goes up on its own`() {
        night.start(profile(fade = 20, actions = music))
        var last = 8
        for (minute in 0..59) {
            night.until(time("2027-01-10T22:00") + minute * MINUTE)
            assertTrue("minute $minute: $last -> ${media()}", media()!! <= last)
            last = media()!!
        }
    }

    @Test fun `once the music is stopped the volume is as before`() {
        night.start(profile(fade = 10, actions = music)).until("2027-01-10T23:00")
        assertEquals("stopMedia", night.phone.orders.first())
        assertEquals(8, media())
    }

    @Test fun `cancelling halfway gives the volume back`() {
        night.start(profile(fade = 10, actions = music)).until("2027-01-10T22:57").send(Event.Cancel)
        assertEquals(8, media())
    }

    @Test fun `extending halfway gives the volume back and fades again later`() {
        night.start(profile(fade = 10, actions = music)).until("2027-01-10T22:57").send(Event.Extend(30))
        assertEquals(8, media())
        night.until("2027-01-10T23:20")
        assertEquals(8, media())
        night.until("2027-01-10T23:25")
        assertEquals(4, media())
    }

    @Test fun `a short extension fades from the full volume, without a jump`() {
        night.start(profile(fade = 10, actions = music)).until("2027-01-10T22:59").send(Event.Extend(4))
        night.until("2027-01-10T22:59:05")
        assertEquals("the person just said to be awake and the sound dropped", 8, media())
        night.until("2027-01-10T23:03:59")
        assertEquals(0, media())
    }

    @Test fun `a fade that starts late does not jump`() {
        night.start(profile(fade = 10, lead = 0, actions = music)).asleepUntil("2027-01-10T22:55")
        assertEquals(8, Engine.fadedVolume(night.running, night.now))
        night.until("2027-01-10T22:57:30")
        assertEquals(4, media())
    }

    @Test fun `a fade longer than the timer starts with it`() {
        night.start(profile(minutes = 10, fade = 30, actions = music)).until("2027-01-10T22:05")
        assertEquals(4, media())
    }

    @Test fun `an answer that arrives after extending does not start the fade early`() {
        night.dies = { it is Effect.StartFade }
        night.start(profile(fade = 10, actions = music)).until("2027-01-10T22:50").send(Event.Extend(60))
        night.send(Event.FadeStarted(8))
        assertNull(night.running.mediaVolume)
    }

    @Test fun `an answer that arrives after a short extension does not make it jump`() {
        night.dies = { it is Effect.StartFade }
        night.start(profile(fade = 10, actions = music)).until("2027-01-10T22:59").send(Event.Extend(4))
        night.send(Event.FadeStarted(8))
        assertEquals(8, Engine.fadedVolume(night.running, night.now))
    }

    @Test fun `a phone whose volume cannot be read does not wake up in a loop`() {
        night.phone.values.remove(VOLUME_MEDIA)
        night.start(profile(fade = 10, actions = music)).until("2027-01-10T23:00")
        assertTrue(night.session is Session.Finished)
    }

    @Test fun `the original volume is not replaced by a faded one`() {
        night.start(profile(fade = 10, actions = music)).until("2027-01-10T22:55").send(Event.FadeStarted(4))
        assertEquals(8, night.running.mediaVolume)
    }

    @Test fun `if the music cannot be stopped it stays silent and the volume can come back`() {
        night.phone.media = Outcome.FAILED
        night.start(profile(fade = 10, actions = music, restore = Restore.At(7, 0))).until("2027-01-10T23:00")
        assertEquals(0, media())
        night.until("2027-01-11T07:00")
        assertEquals(8, media())
    }

    @Test fun `a fade that does not stop the music leaves it down until restoring`() {
        night.start(profile(fade = 10, actions = Actions(stopMedia = false, goHome = false), restore = Restore.At(7, 0)))
        night.until("2027-01-10T23:00")
        assertEquals(0, media())
        night.until("2027-01-11T07:00")
        assertEquals(8, media())
    }

    @Test fun `finishing halfway through a fade also gives the volume back`() {
        night.start(profile(fade = 10, actions = Actions(stopMedia = false, goHome = false))).until("2027-01-10T22:55")
        night.send(Event.FinishNow).send(Event.RestoreNow)
        assertEquals(8, media())
    }

    @Test fun `if the volume cannot be put back after stopping, it is told and can be restored later`() {
        night.phone.refuses[VOLUME_MEDIA] = Outcome.FAILED
        night.start(profile(fade = 10, actions = music)).until("2027-01-10T23:00")
        assertTrue(night.finished.report.any { it.setting == VOLUME_MEDIA && it.outcome == Outcome.FAILED })
        night.phone.refuses.clear()
        night.send(Event.RestoreNow)
        assertEquals(8, media())
    }

    @Test fun `it goes down to the volume of the profile, not lower and up again`() {
        val actions = music.copy(volumes = mapOf(Volume.MEDIA to 20))
        night.start(profile(fade = 10, actions = actions)).until("2027-01-10T22:55")
        assertEquals("halfway from 8 to 3", 6, media())
        night.until("2027-01-10T22:59:59")
        assertEquals(3, media())
        night.until("2027-01-10T23:00")
        assertEquals(3, media())
    }

    @Test fun `it never goes up, although the profile asks for more`() {
        night.start(profile(fade = 10, actions = music.copy(volumes = mapOf(Volume.MEDIA to 100)))).until("2027-01-10T22:50")
        assertEquals(8, Engine.fadedVolume(night.running, night.now + 9 * MINUTE, to = 15))
        assertEquals(1, Engine.fadedVolume(night.running, night.now + 9 * MINUTE))
    }

    @Test fun `finishing halfway completes the silence if the music goes on`() {
        night.phone.media = Outcome.FAILED
        night.start(profile(fade = 10, actions = music)).until("2027-01-10T22:55").send(Event.FinishNow)
        assertEquals(0, media())
    }

    @Test fun `with a media volume in the profile, what comes back is the one before the fade`() {
        val actions = music.copy(volumes = mapOf(Volume.MEDIA to 0))
        night.start(profile(fade = 10, actions = actions)).until("2027-01-10T23:00")
        assertEquals(0, media())
        night.send(Event.RestoreNow)
        assertEquals(8, media())
    }
}
