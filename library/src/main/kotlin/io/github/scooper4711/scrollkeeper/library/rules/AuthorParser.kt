package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import io.github.scooper4711.scrollkeeper.library.text.TitleNormalizer
import io.github.scooper4711.scrollkeeper.library.text.characterCount
import io.github.scooper4711.scrollkeeper.library.text.lowercased

/** Reads the author from a product summary: `Written by Kate Baker.` or a line `by Tim Hitchcock`. */
internal object AuthorParser {
    // "by" only counts at the start of a line or straight after a quoted chapter title, so that
    // phrases such as "used by experienced GMs" are not taken for a credit.
    private val patterns = listOf(
        TextPattern("""\bwritten by\s+([^\r\n]+)"""),
        TextPattern("""(?:^|[\r\n]|["\u201D]\s*,?\s*)by\s+([^\r\n]+)""")
    )
    private val runTogether = TextPattern("""^([^.]{3,})\.[A-Za-z]""")
    private val connectors = setOf("and", "&", "de", "del", "la", "van", "von")
    private const val LONGEST_ABBREVIATION = 3

    fun parse(summary: String): String {
        val text = TitleNormalizer.plainPunctuation(summary)
        return patterns.firstNotNullOfOrNull { pattern ->
            pattern.captures(text).drop(1).firstOrNull()?.let(::leadingNames)?.takeIf(String::isNotEmpty)
        }.orEmpty()
    }

    /** The words of `text` up to where the list of names ends. */
    private fun leadingNames(text: String): String {
        val names = mutableListOf<String>()
        for (word in text.split(' ').filter(String::isNotEmpty).takeWhile(::isNameWord)) {
            // "Helt.Cover": the next sentence follows without a space.
            val unjoined = runTogether.captures(word).drop(1).firstOrNull()
            names += unjoined ?: word
            if (unjoined != null || endsSentence(word)) break
        }
        return names.dropLastWhile(::isConnector).joinToString(" ").trim('.', ',', ';', ':', ' ')
    }

    private fun isNameWord(word: String): Boolean = isConnector(word) || word.first().isUpperCase()

    private fun isConnector(word: String): Boolean = word.lowercased() in connectors

    /** A period ends the names unless it follows an initial or a short abbreviation: `A.`, `St.`. */
    private fun endsSentence(word: String): Boolean =
        word.endsWith(".") && word.characterCount() > LONGEST_ABBREVIATION
}
