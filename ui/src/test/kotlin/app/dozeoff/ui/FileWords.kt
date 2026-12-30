package app.dozeoff.ui

import app.dozeoff.ui.text.Phrase
import app.dozeoff.ui.text.Words
import app.dozeoff.ui.text.say
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/** Reads strings.xml as it is, so that the tests check the sentences that people read. */
object FileWords : Words {
    private val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/values/strings.xml")).documentElement
    private fun elements(parent: Element, tag: String) = parent.getElementsByTagName(tag).let { list -> (0 until list.length).map { list.item(it) as Element } }
    private fun plain(text: String) = Regex("""\\u([0-9A-Fa-f]{4})""").replace(text) { it.groupValues[1].toInt(16).toChar().toString() }.replace("\\'", "'")

    val strings: Map<String, String> = elements(root, "string").associate { it.getAttribute("name") to plain(it.textContent) }
    val plurals: Map<String, Map<String, String>> = elements(root, "plurals").associate { p -> p.getAttribute("name") to elements(p, "item").associate { it.getAttribute("quantity") to plain(it.textContent) } }

    private fun names(type: Class<*>) = type.fields.associate { it.getInt(null) to it.name }
    private val stringNames = names(R.string::class.java)
    private val pluralNames = names(R.plurals::class.java)

    override fun string(id: Int) = strings.getValue(stringNames.getValue(id))
    override fun plural(id: Int, count: Int) = plurals.getValue(pluralNames.getValue(id)).getValue(if (count == 1) "one" else "other")
}

/** With ordinary spaces, which are the ones written in the tests. */
fun Phrase.said(): String = say(FileWords).replace('\u00A0', ' ')
