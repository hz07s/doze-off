package app.dozeoff.system

import app.dozeoff.core.Outcome
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppCloserTest {
    /** Settings that behave: details, question, stopped. */
    private open class FakeHands : Hands {
        val stopped = mutableSetOf<String>()
        val opened = mutableListOf<String>()
        var asking = false

        override fun open(packageName: String): Boolean {
            opened += packageName
            asking = false
            return true
        }

        override fun look(packageName: String): Front {
            val page = UiNode(1, text = "Forzar detención", clickable = true, button = true)
            return Front.Details(if (asking) listOf(page, UiNode(2, text = "¿Forzar detención?"), UiNode(2, id = "android:id/button1", text = "Aceptar", clickable = true, button = true)) else listOf(page), true)
        }

        override fun press(index: Int): Boolean {
            if (asking) stopped += opened.last() else asking = true
            return true
        }

        override fun isStopped(packageName: String) = packageName in stopped
        override fun scroll() = Unit
        override fun leave() = Unit
    }

    private suspend fun TestScope.close(hands: Hands, packages: List<String> = listOf("a", "b", "c"), giveUp: () -> Outcome? = { null }) =
        AppCloser(hands, ForceStop(emptyList(), emptyList()), { currentTime }, giveUp).close(packages).map { it.outcome }

    @Test
    fun `closes them all and skips the ones already stopped`() = runTest {
        val hands = FakeHands().apply { stopped += "b" }
        assertEquals(listOf(Outcome.DONE, Outcome.ALREADY, Outcome.DONE), close(hands))
        assertEquals(listOf("a", "c"), hands.opened)
    }

    @Test
    fun `one that does not let itself be closed does not stop the rest`() = runTest {
        val hands = object : FakeHands() {
            override fun press(index: Int) = if (opened.last() == "a") false else super.press(index)
        }
        assertEquals(listOf(Outcome.FAILED, Outcome.DONE, Outcome.DONE), close(hands))
        assertTrue(currentTime < 15_000)
    }

    @Test
    fun `the total has a limit`() = runTest {
        val hands = object : FakeHands() {
            override fun press(index: Int) = false
        }
        assertTrue(close(hands, List(40) { "app$it" }).all { it == Outcome.FAILED })
        assertTrue(currentTime in 80_000..AppCloser.TOTAL_LIMIT + 200)
    }

    @Test
    fun `if the details never open, it does not insist with all of them`() = runTest {
        val hands = object : FakeHands() {
            override fun look(packageName: String) = Front.Unknown
        }
        assertTrue(close(hands, List(40) { "app$it" }).all { it == Outcome.FAILED })
        assertEquals(2, hands.opened.size)
    }

    @Test
    fun `a slow phone, with the details late and the button in grey at first`() = runTest {
        val hands = object : FakeHands() {
            override fun look(packageName: String) = when {
                currentTime < 12_000 -> Front.Unknown
                currentTime < 13_500 -> Front.Details(listOf(UiNode(1, text = "Forzar detención", enabled = false)), true)
                else -> super.look(packageName)
            }
        }
        assertEquals(listOf(Outcome.DONE), close(hands, listOf("a")))
    }

    @Test
    fun `without the name of the app on screen nothing is pressed`() = runTest {
        val hands = object : FakeHands() {
            override fun look(packageName: String) = (super.look(packageName) as Front.Details).copy(label = false)
            override fun press(index: Int): Boolean = error("The details of another app")
        }
        assertEquals(listOf(Outcome.FAILED, Outcome.FAILED, Outcome.FAILED), close(hands))
    }

    @Test
    fun `a button in grey is not an app already closed`() = runTest {
        val hands = object : FakeHands() {
            override fun look(packageName: String) = Front.Details(listOf(UiNode(1, text = "Forzar detención", enabled = false)), true)
        }
        assertEquals(listOf(Outcome.FAILED), close(hands, listOf("a")))
    }

    @Test
    fun `a button that takes its time to turn on`() = runTest {
        val hands = object : FakeHands() {
            override fun look(packageName: String) =
                if (currentTime < 900) Front.Details(listOf(UiNode(1, text = "Forzar detención", enabled = false)), true) else super.look(packageName)
        }
        assertEquals(listOf(Outcome.DONE), close(hands, listOf("a")))
    }

    @Test
    fun `if the person goes to another app, it lets go`() = runTest {
        val hands = object : FakeHands() {
            override fun press(index: Int) = true
            override fun look(packageName: String) = if (currentTime < 500) super.look(packageName) else Front.Elsewhere
        }
        var left = 0
        val results = AppCloser(hands, ForceStop(emptyList(), emptyList()), { currentTime }, { null }, { left += 1 }).close(listOf("a", "b", "c"))
        assertTrue(results.all { it.outcome == Outcome.FAILED })
        assertEquals(listOf("a"), hands.opened)
        assertEquals(1, left)
    }

    @Test
    fun `if the phone is locked halfway, the rest says so`() = runTest {
        val hands = FakeHands()
        assertEquals(listOf(Outcome.DONE, Outcome.LOCKED, Outcome.LOCKED), close(hands) { if ("a" in hands.stopped) Outcome.LOCKED else null })
    }
}
