package app.dozeoff.system

import app.dozeoff.core.Change
import app.dozeoff.core.DeviceSetting
import app.dozeoff.core.Goal
import app.dozeoff.core.Profiles
import app.dozeoff.core.Saved
import app.dozeoff.core.Session
import app.dozeoff.core.Settings
import app.dozeoff.core.ThemeChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SavedStoreTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val file by lazy { folder.root.resolve("dozeoff.json") }

    @Test
    fun `without a file it starts with the factory values`() {
        var broken = false
        assertEquals(Saved(), SavedStore(file).load { broken = true })
        assertFalse(broken)
    }

    @Test
    fun `everything comes back the same`() {
        val profile = Profiles.initial().first()
        val running = Session.Running(profile, 1, 2, null, asking = true, mediaVolume = 7)
        val saved = Saved(
            settings = Settings(theme = ThemeChoice.BLACK, lastProfileId = "sleep"),
            session = Session.Executing(running, 3, mapOf(DeviceSetting.WIFI to Change(1, 0))),
        )
        SavedStore(file).save(saved)
        assertEquals(saved, SavedStore(file).load())
    }

    @Test
    fun `a broken file is kept apart and does not stop the app`() {
        file.writeText("{ \"version\": 1, \"profi")
        var broken = false
        val store = SavedStore(file)
        assertEquals(Saved(), store.load { broken = true })
        assertTrue(broken)
        assertEquals("{ \"version\": 1, \"profi", store.broken.readText())
    }

    @Test
    fun `the broken copy does not stay for ever`() {
        val store = SavedStore(file)
        store.broken.writeText("x")
        store.load()
        assertTrue(store.broken.exists())
        store.broken.setLastModified(System.currentTimeMillis() - 8 * 24 * 3_600_000L)
        store.load()
        assertFalse(store.broken.exists())
    }

    @Test
    fun `a file that cannot even be opened does not stop the app`() {
        // Opening a folder fails like a damaged storage.
        file.mkdirs()
        file.resolve("x").writeText("x")
        assertEquals(Saved(), SavedStore(file).load())
    }

    @Test
    fun `what a newer version wrote does not get in the way`() {
        file.writeText("""{"version":1,"future":{"a":1},"profiles":[],"settings":{"theme":"RAINBOW","haptics":false},"session":{"type":"idle","x":1}}""")
        val saved = SavedStore(file).load()
        assertEquals(Settings(haptics = false), saved.settings)
        assertTrue(saved.profiles.isEmpty())
    }

    @Test
    fun `the factory values are written, so that an update does not change the profiles`() {
        SavedStore(file).save(Saved(profiles = listOf(Profiles.initial().first().copy(goal = Goal.At(1, 0)))))
        assertTrue("\"leadMinutes\":10" in file.readText())
    }
}
