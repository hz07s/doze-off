package app.dozeoff.system

import org.junit.Assert.assertEquals
import org.junit.Test

class ForceStopTest {
    private val rules = ForceStop(listOf("Forzar detención"), listOf("Aceptar"))
    private val page = 1
    private val dialog = 2

    private fun button(text: String, window: Int = page, id: String? = null, enabled: Boolean = true) =
        UiNode(window, id = id, text = text, enabled = enabled, clickable = true, button = true)

    private val aosp = listOf(
        UiNode(page, text = "Video"),
        button("Abrir", id = "com.android.settings:id/button1"),
        button("Desinstalar", id = "com.android.settings:id/button2"),
        button("Forzar detención", id = "com.android.settings:id/button3"),
    )

    @Test
    fun `the button of AOSP`() = assertEquals(Choice.Press(3), rules.button(aosp))

    @Test
    fun `the text inside of what is pressed`() {
        val nodes = listOf(
            UiNode(page),
            UiNode(page, 0, "com.miui.securitycenter:id/menu", clickable = true),
            UiNode(page, 1),
            UiNode(page, 2, text = "Forzar cierre"),
        )
        assertEquals(Choice.Press(1), rules.button(nodes))
    }

    @Test
    fun `in the bar of Xiaomi all share the id`() {
        val id = "com.miui.securitycenter:id/action_menu_item_child_text"
        fun bar(enabled: Boolean) = listOf(
            UiNode(page, clickable = true), UiNode(page, 0, id, "Desinstalar"),
            UiNode(page, clickable = true, enabled = enabled), UiNode(page, 2, id, "Forzar detención", enabled),
        )
        assertEquals(Choice.Press(2), rules.button(bar(true)))
        assertEquals(Choice.Disabled, rules.button(bar(false)))
    }

    @Test
    fun `accents and capitals do not matter`() = assertEquals(Choice.Press(0), rules.button(listOf(button(" FORZAR DETENCION "))))

    @Test
    fun `a phone in Portuguese, even if its settings do not give the words`() {
        val page = listOf(button("Desinstalar"), button("Limpar dados"), button("Forçar parada"))
        assertEquals(Choice.Press(2), rules.button(page))
        fun dialog(vararg texts: String) = page + UiNode(dialog, text = "Forçar parada?") + texts.map { button(it, dialog) }
        assertEquals(Choice.Press(5), rules.confirmation(dialog("Cancelar", "Sim"), this.page))
        assertEquals(Choice.NotFound, rules.confirmation(dialog("Não"), this.page))
        assertEquals("another question", Choice.NotFound, rules.confirmation(dialog("Excluir dados", "OK"), this.page))
    }

    @Test
    fun `a split screen or a tablet with two panes`() {
        val left = 7
        val nodes = listOf(button("Aplicaciones", left), button("OK", left)) + aosp
        assertEquals(Choice.Press(5), rules.button(nodes))
        assertEquals("the other pane is not the question", Choice.NotFound, rules.confirmation(nodes, page))
    }

    @Test
    fun `in grey`() = assertEquals(Choice.Disabled, rules.button(listOf(button("Force stop", enabled = false))))

    @Test
    fun `an id is enough even in another language`() =
        assertEquals(Choice.Press(1), rules.button(listOf(button("Åpne"), button("Tving stopp", id = "com.x:id/force_stop_button"))))

    @Test
    fun `it never presses uninstall, whatever its id or its place`() {
        assertEquals(Choice.NotFound, rules.button(listOf(button("Desinstalar", id = "com.x:id/force_stop"), button("Borrar datos"))))
        assertEquals(Choice.NotFound, rules.button(aosp.take(3)))
    }

    @Test
    fun `the question, by id`() {
        val nodes = aosp + listOf(
            UiNode(dialog, text = "¿Forzar la detención?"),
            button("Cancelar", dialog, "android:id/button2"),
            button("Aceptar", dialog, "android:id/button1"),
        )
        assertEquals(Choice.Press(6), rules.confirmation(nodes, page))
    }

    @Test
    fun `the question, by text and by place`() {
        assertEquals(Choice.Press(1), rules.confirmation(listOf(button("Cancelar", dialog), button("Forzar detención", dialog)), page))
        assertEquals(Choice.Press(2), rules.confirmation(listOf(UiNode(dialog, text = "¿Forzar detención?"), button("Nei", dialog), button("Greit", dialog)), page))
    }

    @Test
    fun `without a question yet, the first button is not taken for it`() = assertEquals(Choice.NotFound, rules.confirmation(aosp, page))

    @Test
    fun `a question about something else is not answered`() {
        val nodes = listOf(UiNode(dialog, text = "¿Quieres desinstalar esta app?"), button("Cancelar", dialog), button("Aceptar", dialog, "android:id/button1"))
        assertEquals(Choice.NotFound, rules.confirmation(nodes, page))
    }

    @Test
    fun `an accept that does not talk about stopping is not pressed`() {
        val update = listOf(UiNode(dialog, text = "Hay una actualización"), button("Cancelar", dialog), button("Aceptar", dialog, "android:id/button1"))
        assertEquals(Choice.NotFound, rules.confirmation(aosp + update, page))
        // Nor if it is another window that talks about it.
        assertEquals(Choice.NotFound, rules.confirmation(update + UiNode(3, text = "¿Forzar la detención?"), page))
    }

    @Test
    fun `cancel is never the answer`() = assertEquals(Choice.NotFound, rules.confirmation(listOf(button("Cancelar", dialog, "android:id/button1")), page))
}
