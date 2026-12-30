package app.dozeoff.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.dozeoff.ui.parts.columnsFor
import app.dozeoff.ui.parts.nearest
import app.dozeoff.ui.screens.Reorder
import app.dozeoff.ui.theme.Basalto
import app.dozeoff.ui.theme.Obsidiana
import app.dozeoff.ui.theme.Sillar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LookTest {
    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + .05f) / (dark + .05f)
    }

    @Test fun `every text can be read on every surface of every theme`() {
        for (p in listOf(Sillar, Basalto, Obsidiana)) {
            val surfaces = listOf(p.bg, p.surface, p.raised, p.sunken)
            for (text in listOf(p.text, p.text2, p.text3, p.accentText, p.now, p.ok, p.warn, p.danger)) for (under in surfaces) {
                assertTrue("$text on $under: ${contrast(text, under)}", contrast(text, under) >= 4.5f)
            }
            assertTrue(contrast(p.onAccent, p.accent) >= 4.5f)
            for (text in listOf(p.text, p.accentText)) assertTrue(contrast(text, p.accentSoft) >= 4.5f)
            for (under in listOf(p.bg, p.surface, p.raised)) assertTrue(contrast(p.control, under) >= 3f)
        }
    }

    @Test fun `the texts follow the rules of the project`() {
        val all = FileWords.strings.values + FileWords.plurals.values.flatMap { it.values }
        for (text in all) {
            assertFalse(text, text.any { it == '!' || it == '¡' || Character.getType(it).toByte() == Character.SURROGATE || Character.getType(it).toByte() == Character.OTHER_SYMBOL })
            assertFalse("usted: $text", Regex("""\b(usted|su celular|sus)\b""").containsMatchIn(text.lowercase()))
        }
        for ((name, forms) in FileWords.plurals) assertEquals(name, setOf("one", "many", "other"), forms.keys)
    }

    @Test fun `the wheel takes the short way`() {
        assertEquals(6005, nearest(6000, 5, 60))
        assertEquals(5995, nearest(6000, 55, 60))
        assertEquals(6000, nearest(6000, 0, 60))
    }

    @Test fun `cells are fewer per row before breaking a word`() {
        assertEquals(5, columnsFor(5, 353f, 60f, 8f))
        // Four fit, but one would be left alone.
        assertEquals(3, columnsFor(5, 300f, 65f, 8f))
        assertEquals(2, columnsFor(3, 288f, 130f, 8f))
        assertEquals(1, columnsFor(2, 200f, 130f, 8f))
        assertEquals(1, columnsFor(2, 100f, 300f, 8f))
    }

    @Test fun `a row changes places when it passes half of its neighbour`() {
        val order = Reorder(listOf("a", "b", "c")).apply { listOf("a", "b", "c").forEach { heights[it] = 100 } }
        order.start("a")
        assertFalse(order.move(40f, 10f))
        assertTrue(order.move(20f, 10f))
        assertEquals(listOf("b", "a", "c"), order.order)
        assertEquals(-50f, order.offset)
        assertTrue(order.move(110f, 10f))
        assertEquals(listOf("b", "c", "a"), order.order)
        // There is nothing below.
        assertFalse(order.move(300f, 10f))
        order.cancel(listOf("a", "b", "c"))
        assertEquals(listOf("a", "b", "c"), order.order)
    }
}
