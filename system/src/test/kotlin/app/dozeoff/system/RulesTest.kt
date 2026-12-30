package app.dozeoff.system

import app.dozeoff.core.AppClosing
import app.dozeoff.core.CloseMode
import app.dozeoff.core.DeviceSetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    private val launchable = setOf("video", "social", "clock", "home", "music")
    private val protected = setOf("clock", "home")

    private fun choose(closing: AppClosing, onScreen: List<String> = listOf("video"), used: List<String> = listOf("video", "home", "keyboard", "clock", "social")) =
        packagesToClose(closing, onScreen, used, launchable, protected, ::isMessaging)

    @Test
    fun `what is closed in each mode`() {
        assertEquals(emptyList<String>(), choose(AppClosing()))
        assertEquals(listOf("video"), choose(AppClosing(CloseMode.ON_SCREEN)))
        assertEquals(emptyList<String>(), choose(AppClosing(CloseMode.ON_SCREEN), onScreen = listOf("home")))
        assertEquals(listOf("video", "social"), choose(AppClosing(CloseMode.USED)))
        assertEquals(listOf("music", "video"), choose(AppClosing(CloseMode.CHOSEN, setOf("video", "music", "clock", "gone"))))
    }

    @Test
    fun `what is kept is never closed`() = assertEquals(listOf("social"), choose(AppClosing(CloseMode.USED, keep = setOf("video"))))

    @Test
    fun `used since the timer started, and the one that was open`() {
        val opened = OpenedApps()
        listOf("old" to 1L, "video" to 5L, "video" to 7L, "social" to 20L, "video" to 30L, "own" to 40L).forEach { (app, at) -> opened.add(app, at) }
        assertEquals(listOf("own", "video", "social"), opened.usedSince(10))
        assertEquals(listOf("own", "video", "social", "old"), opened.usedSince(1))
        assertEquals(listOf("own", "video", "social", "old"), opened.usedSince(0))
        assertEquals("video", opened.last { it != "own" })
        assertEquals(emptyList<String>(), OpenedApps().usedSince(0))
    }

    @Test
    fun `a call is not cut nor silenced, but it can be given its sound back`() {
        assertTrue(spoilsCall(DeviceSetting.BLUETOOTH, 0, 1))
        assertTrue(spoilsCall(DeviceSetting.WIFI, 0, 1))
        assertTrue(spoilsCall(DeviceSetting.DND, 4, 1))
        assertTrue(spoilsCall(DeviceSetting.VOLUME_RING, 0, 5))
        assertFalse(spoilsCall(DeviceSetting.VOLUME_RING, 5, 0))
        assertFalse(spoilsCall(DeviceSetting.BLUETOOTH, 1, 0))
        assertFalse(spoilsCall(DeviceSetting.DND, 1, 4))
        assertFalse(spoilsCall(DeviceSetting.BRIGHTNESS, 1, 200))
        assertTrue(spoilsCall(DeviceSetting.VOLUME_ALARM, 0, 6))
    }

    @Test
    fun `brands that stop the apps`() {
        fun of(name: String, miui: Boolean = false) = Brand.of(name, miui)
        assertTrue(of("Xiaomi", miui = true).strict)
        assertEquals(Brand.XIAOMI, of("POCO", miui = true))
        assertEquals("a Mi A2 has plain Android", Brand.OTHER, of("Xiaomi"))
        assertEquals(Brand.HUAWEI, of("HONOR"))
        assertEquals(listOf(Brand.OPPO, Brand.OPPO, Brand.VIVO), listOf("realme", "OnePlus", "vivo").map { of(it) })
        assertEquals(List(3) { Brand.TRANSSION }, listOf("TECNO", "INFINIX MOBILITY LIMITED", "ITEL").map { of(it) })
        assertFalse(of("samsung").strict)
        assertEquals(listOf(Brand.OTHER, Brand.OTHER), listOf("Google", "motorola").map { of(it) })
    }

    @Test
    fun `messaging apps stay open, unless they are chosen or the option is off`() {
        val apps = setOf("com.whatsapp", "org.telegram.messenger.web", "com.instagram.android")
        fun choose(closing: AppClosing) = packagesToClose(closing, listOf("com.whatsapp"), apps.toList(), apps, emptySet(), ::isMessaging)
        assertEquals(emptyList<String>(), choose(AppClosing(CloseMode.ON_SCREEN)))
        assertEquals(listOf("com.instagram.android"), choose(AppClosing(CloseMode.USED)))
        assertEquals(apps, choose(AppClosing(CloseMode.USED, keepMessaging = false)).toSet())
        assertEquals(listOf("com.whatsapp"), choose(AppClosing(CloseMode.CHOSEN, setOf("com.whatsapp"))))
    }

    @Test
    fun `an app chosen by hand that is never closed is told about`() {
        fun left(closing: AppClosing) = protectedAmongChosen(closing, launchable, protected)
        assertEquals(listOf("clock"), left(AppClosing(CloseMode.CHOSEN, setOf("video", "clock", "gone"))))
        assertEquals(emptyList<String>(), left(AppClosing(CloseMode.CHOSEN, setOf("clock"), keep = setOf("clock"))))
        assertEquals(emptyList<String>(), left(AppClosing(CloseMode.USED, setOf("clock"))))
    }

    @Test
    fun `where the sound comes out`() {
        val external = setOf(3, 4, 8)
        assertEquals("speaker", outputOf(listOf(1, 2, 18), external))
        assertEquals("speaker", outputOf(emptyList(), external))
        assertEquals("8", outputOf(listOf(1, 2, 7, 8, 8), external))
        assertEquals(outputOf(listOf(3, 8), external), outputOf(listOf(8, 3), external))
    }

    @Test
    fun `the top of the brightness, never by excess`() {
        assertEquals(255, brightnessTop(255, 120, 34))
        assertEquals(255, brightnessTop(0, 120, 34))
        assertEquals("Android 10 of Xiaomi", 4095, brightnessTop(4095, 200, 29))
        assertEquals("30 % of 4095 would be full light", 255, brightnessTop(4095, 200, 34))
        assertEquals("the scale is seen in use", 4095, brightnessTop(4095, 900, 34))
        assertEquals(1000, brightnessTop(255, 1000, 28))
    }

    @Test
    fun `where the question can be seen`() {
        fun reach(allowed: Boolean = true, importance: Int = 4, filter: Int = 1, bypass: Boolean = false, alarmsPass: Boolean = true) =
            reachOfQuestion(allowed, importance, filter, bypass, alarmsPass)
        assertEquals(Reach.SEEN, reach())
        assertEquals(Reach.HIDDEN, reach(allowed = false))
        assertEquals(Reach.HIDDEN, reach(importance = 3))
        assertEquals(Reach.PERHAPS, reach(filter = 4))
        assertEquals(Reach.PERHAPS, reach(filter = 2))
        assertEquals(Reach.PERHAPS, reach(filter = 2, bypass = true, alarmsPass = false))
        assertEquals(Reach.HIDDEN, reach(filter = 2, alarmsPass = false))
        assertEquals(Reach.HIDDEN, reach(filter = 3, bypass = true))
        assertEquals(Reach.HIDDEN, reach(filter = 0))
    }

    @Test
    fun `without a timer only the one that is open is remembered`() {
        val opened = OpenedApps()
        opened.add("bank", 1, history = false)
        opened.add("video", 2, history = false)
        opened.add("social", 10)
        assertEquals(listOf("social", "video"), opened.usedSince(5))
        opened.add("home", 20, history = false)
        assertEquals(listOf("home"), opened.usedSince(0))
    }
}
