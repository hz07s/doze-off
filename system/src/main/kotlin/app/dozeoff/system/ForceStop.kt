package app.dozeoff.system

import java.text.Normalizer

/** A piece of a screen, without Android, to be able to decide in a test. `parent`: its index in the same list, or -1. */
internal data class UiNode(
    val window: Int,
    val parent: Int = -1,
    val id: String? = null,
    val text: String? = null,
    val enabled: Boolean = true,
    val clickable: Boolean = false,
    val button: Boolean = false,
)

internal sealed interface Choice {
    data class Press(val index: Int) : Choice

    /** It is there, but in grey: the app is already stopped, or this phone does not let it be. */
    data object Disabled : Choice
    data object NotFound : Choice
}

/**
 * Which button to press. The details of an app also have "uninstall" and "clear data", so a button is never pressed only
 * because of its place or a name like `button3`: it has to say that it stops the app.
 */
internal class ForceStop(systemLabels: Collection<String>, systemConfirm: Collection<String>, systemTitles: Collection<String> = emptyList()) {
    private val labels = (systemLabels + LABELS).map(::plain).filter { it.isNotEmpty() }.toSet()
    private val confirms = (systemConfirm + CONFIRMS).map(::plain).filter { it.isNotEmpty() }.toSet()

    private val titles = systemTitles.map(::plain).filter { it.isNotEmpty() }.toSet()

    fun button(nodes: List<UiNode>): Choice {
        val named = nodes.indices.filter { nodes[it].id?.substringAfterLast('/')?.lowercase()?.replace("_", "") in IDS }
        val written = nodes.indices.filter { plain(nodes[it].text) in labels }
        val found = (named + written).distinct().filter { !dangerous(nodes, it) }.mapNotNull { target(nodes, it) }
        val ready = found.firstOrNull { (_, enabled) -> enabled } ?: return if (found.isEmpty()) Choice.NotFound else Choice.Disabled
        return Choice.Press(ready.first)
    }

    /** `pressedWindow`: where the first button was. The question comes in a window of its own on top. */
    fun confirmation(nodes: List<UiNode>, pressedWindow: Int): Choice {
        val dialog = nodes.indices.filter { nodes[it].window != pressedWindow }
        if (dialog.isEmpty()) return Choice.NotFound
        // A question about something else: whatever it is, it is not for this app to answer.
        if (dialog.any { dangerous(nodes, it) }) return Choice.NotFound
        // An "OK" alone says nothing: the same window has to be talking about stopping the app.
        val asking = dialog.filter { index -> plain(nodes[index].text).let { text -> text in titles || labels.any { it in text } } }.map { nodes[it].window }.toSet()
        val question = dialog.filter { nodes[it].window in asking }
        val byId = question.filter { nodes[it].id?.substringAfterLast('/') == "button1" }
        val byText = question.filter { plain(nodes[it].text) in confirms || plain(nodes[it].text) in labels }
        // The one that accepts is the last one in every brand seen.
        val buttons = question.filter { nodes[it].button && nodes[it].clickable }
        val byPlace = if (buttons.size == 2) buttons.takeLast(1) else emptyList()
        val ready = (byId + byText + byPlace).filter { plain(nodes[it].text) !in CANCELS }
            .mapNotNull { target(nodes, it) }.firstOrNull { (_, enabled) -> enabled }
        return ready?.let { Choice.Press(it.first) } ?: Choice.NotFound
    }

    private fun dangerous(nodes: List<UiNode>, index: Int): Boolean = plain(nodes[index].text).let { text -> DANGERS.any { it in text } }

    /** The text is often inside the thing that can be pressed. */
    private fun target(nodes: List<UiNode>, index: Int): Pair<Int, Boolean>? {
        var at = index
        var enabled = true
        repeat(MAX_CLIMB) {
            if (at < 0) return null
            enabled = enabled && nodes[at].enabled
            if (nodes[at].clickable) return at to enabled
            // Some brands take away the click from a button in grey.
            if (!enabled) return at to false
            at = nodes[at].parent
        }
        return null
    }

    companion object {
        private const val MAX_CLIMB = 4
        private val IDS = setOf("forcestop", "forcestopbutton", "btnforcestop", "amforcestop")
        private val LABELS = listOf(
            "Forzar detención", "Forzar la detención", "Forzar interrupción", "Forzar cierre", "Forzar parada", "Forzar detener",
            "Detener forzosamente", "Forzar", "Force stop", "Force close", "Forçar parada", "Forçar interrupção",
            "Forçar paragem", "Forçar encerramento", "Forcer l'arrêt", "Forcer l’arrêt", "Beenden erzwingen", "Stopp erzwingen", "Forza interruzione", "Termina",
        )
        private val CONFIRMS = listOf("Aceptar", "Ok", "Sí", "Yes", "Confirmar", "Confirm", "Detener", "Stop", "Continuar", "Sim", "Aceitar", "Parar", "Oui", "Ja")
        private val CANCELS = setOf("cancelar", "cancel", "no", "atras", "back", "nao", "voltar", "annuler", "abbrechen", "annulla")
        private val DANGERS = listOf(
            "desinstal", "uninstall", "borrar", "eliminar", "delete", "clear", "inhabilitar", "disable", "deshabilitar", "restablecer", "reset",
            "apagar", "limpar", "excluir", "remover", "desativar", "redefinir", "effacer", "supprimer", "desactiver", "deinstall", "loschen", "deaktivier",
        )

        /** Without accents, capitals or spaces at the ends: brands do not agree on them. */
        fun plain(text: String?): String =
            Normalizer.normalize(text.orEmpty(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().trim()
    }
}
