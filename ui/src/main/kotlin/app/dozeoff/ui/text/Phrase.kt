package app.dozeoff.ui.text

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import app.dozeoff.ui.R

/** A text that still has not been read from the resources. The rules that write sentences return this, so they are tested without a phone. */
sealed interface Phrase {
    data class Of(@param:StringRes val id: Int, val args: List<Any> = emptyList()) : Phrase
    data class Many(@param:PluralsRes val id: Int, val count: Int, val args: List<Any> = listOf(count)) : Phrase
    data class Raw(val text: String) : Phrase

    /** "a, b y c". */
    data class Listed(val items: List<Phrase>) : Phrase

    /** Starts with a capital letter and ends with a full stop. */
    data class Sentence(val content: Phrase) : Phrase

    /** One sentence after the other. */
    data class Paragraph(val sentences: List<Phrase>) : Phrase
}

fun phrase(@StringRes id: Int, vararg args: Any): Phrase = Phrase.Of(id, args.toList())

/** Where the texts come from: the resources of Android, or the file itself in the tests. */
interface Words {
    fun string(id: Int): String
    fun plural(id: Int, count: Int): String
}

fun Phrase.say(words: Words): String {
    fun fill(pattern: String, args: List<Any>): String {
        val said = args.map { if (it is Phrase) it.say(words) else it }.toTypedArray()
        // Whole numbers are written without separators, so the locale does not matter here. An hour can bring its own full stop: "7:00 a. m.".
        return if (said.isEmpty()) pattern.replace("%%", "%") else String.format(java.util.Locale.ROOT, pattern, *said).replace("..", ".")
    }
    return when (this) {
        is Phrase.Of -> fill(words.string(id), args)
        is Phrase.Many -> fill(words.plural(id, count), args)
        is Phrase.Raw -> text
        is Phrase.Listed -> {
            val said = items.map { it.say(words) }
            if (said.size < 2) said.firstOrNull().orEmpty()
            else fill(words.string(if (soundsLikeI(said.last())) R.string.list_and_before_i else R.string.list_and), listOf(said.dropLast(1).joinToString(", "), said.last()))
        }
        is Phrase.Sentence -> content.say(words).replaceFirstChar { it.uppercase() }.let { if (it.isEmpty() || it.last() in ".?") it else "$it." }
        is Phrase.Paragraph -> sentences.map { it.say(words) }.filter { it.isNotEmpty() }.joinToString(" ")
    }
}

/** "Spotify e Instagram", but "agua y hielo". */
private fun soundsLikeI(word: String): Boolean {
    val start = word.lowercase().replace('í', 'i').removePrefix("h")
    return start.startsWith("i") && !(start.length > 1 && start[1] in "aeou")
}

class ResourceWords(private val resources: Resources) : Words {
    override fun string(id: Int): String = resources.getString(id)
    override fun plural(id: Int, count: Int): String = resources.getQuantityText(id, count).toString()
}

@Composable
fun Phrase.text(): String {
    // Read so that it is written again when the language changes.
    LocalConfiguration.current
    return say(ResourceWords(LocalResources.current))
}
