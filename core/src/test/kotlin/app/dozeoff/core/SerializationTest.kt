package app.dozeoff.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** D5. The state survives being saved in any moment, and a file of another version can be read. */
class SerializationTest {
    /** How `system` has to read and write the file. */
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    private fun check(session: Session) {
        val saved = Saved(session = session)
        assertEquals(saved, json.decodeFromString<Saved>(json.encodeToString(saved)))
    }

    @Test fun `every state comes back the same`() {
        val night = Night()
        val full = profile(fade = 10, restore = Restore.At(7, 0), actions = Profiles.initial().first().actions)
        check(night.session)
        check(night.start(full).session)
        check(night.until("2027-01-10T22:55").session)
        check(Session.Executing(night.running, night.now, mapOf(DeviceSetting.WIFI to Change(1, 0))))
        check(night.until("2027-01-10T23:00").session)
        check(night.start(full).session)
        check(night.asleepUntil("2027-01-11T05:00").session)
        check(night.until("2027-01-11T08:00").session)
    }

    @Test fun `every goal and restore`() {
        for (goal in listOf(Goal.After(5), Goal.At(23, 0))) for (restore in listOf(Restore.ByHand, Restore.After(5), Restore.At(7, 0))) {
            val profile = profile(restore = restore).copy(goal = goal)
            assertEquals(profile, json.decodeFromString<Profile>(json.encodeToString(profile)))
        }
    }

    @Test fun `the first use`() {
        val saved = json.decodeFromString<Saved>("{}")
        assertEquals(listOf("sleep", "movie", "music"), saved.profiles.map { it.id })
        assertEquals(Session.Idle, saved.session)
    }

    @Test fun `a file with the least that was ever written`() {
        val saved = json.decodeFromString<Saved>(
            """{"version":1,"profiles":[{"id":"a","name":"A"}],"session":{"type":"running","profile":{"id":"a","name":"A"},"startedAt":1,"endAt":2,"warnAt":null}}""",
        )
        assertEquals(Goal.After(45), saved.profiles.single().goal)
        assertEquals(2L, (saved.session as Session.Running).endAt)
    }

    @Test fun `a night missed before knowing the cause`() {
        val missed = json.decodeFromString<Session>("""{"type":"missed","profile":{"id":"a","name":"A"},"endAt":2}""")
        assertEquals(MissedCause.PHONE_OFF, (missed as Session.Missed).cause)
    }

    @Test fun `a file of a newer version`() {
        val saved = json.decodeFromString<Saved>(
            """{"version":9,"new":{"x":1},"settings":{"theme":"RAINBOW","haptics":false},"profiles":[{"id":"a","name":"A","icon":"ROCKET","actions":{"dnd":"MAGIC","wifiOff":true,"laser":1}}]}""",
        )
        assertEquals(ThemeChoice.SYSTEM, saved.settings.theme)
        assertEquals(false, saved.settings.haptics)
        val profile = saved.profiles.single()
        assertEquals(ProfileIcon.MOON, profile.icon)
        assertEquals("what is not understood is not touched", Dnd.LEAVE, profile.actions.dnd)
        assertTrue(profile.actions.wifiOff)
    }
}
