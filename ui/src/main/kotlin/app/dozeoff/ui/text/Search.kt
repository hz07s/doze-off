package app.dozeoff.ui.text

import app.dozeoff.core.InstalledApp
import java.text.Normalizer

/** Without accents or capital letters: "musica" finds "Música". */
fun plain(text: String): String = Normalizer.normalize(text.trim().lowercase(), Normalizer.Form.NFD).filterNot { it.category == CharCategory.NON_SPACING_MARK }

/** The ones that start like that go before the ones that have it in the middle. */
fun List<InstalledApp>.matching(query: String): List<InstalledApp> {
    val wanted = plain(query)
    if (wanted.isEmpty()) return this
    return filter { wanted in plain(it.label) }.sortedBy { !plain(it.label).startsWith(wanted) }
}
