package io.github.scooper4711.scrollkeeper.library.text

import io.github.scooper4711.scrollkeeper.library.models.EditionKind

/**
 * Reduces entitlement names to the product title they belong to.
 *
 * Public only for the rule cases in the test fixtures of `library`.
 */
object TitleNormalizer {
    private val leadingSKU = TextPattern("""^\s*PZO[A-Z0-9-]+E?\s+(-\s+)?""")
    private val litePattern = TextPattern("""\blite\b""")
    private val perChapterPattern = TextPattern("""file[\s-]*per[\s-]*cha\w+""")
    private val singleFilePattern = TextPattern("""sing[el]{2}[\s-]*file""")
    private val trailingSuffixes = listOf(
        TextPattern("""\s*-?\s*\(?(lite\s+)?(sing[el]{2}[\s-]*file|file[\s-]*per[\s-]*cha\w+)\)?\s*$"""),
        TextPattern("""\s*-?\s*\(?download\)?\s*$"""),
        TextPattern("""\s*-?\s*\(?pdfs?\)?\s*$"""),
        TextPattern("""\s*-?\s*\(?epub\)?/?\s*$""")
    )

    /** Strips SKU prefixes and format or edition suffixes: `PZO12007E NPC Core PDF - Single File` to `NPC Core`. */
    fun baseTitle(name: String): String {
        var title = leadingSKU.removingMatches(plainPunctuation(name))
        var previous = ""
        while (title != previous) {
            previous = title
            title = trailingSuffixes.fold(title) { text, suffix -> suffix.removingMatches(text) }
        }
        return withoutRepeat(title.trimmedSpaces())
    }

    /** Paizo sometimes gives a name twice over ("Adventure Pack 1 Adventure Pack 1"); the second copy is dropped. */
    private fun withoutRepeat(title: String): String {
        val words = title.split(' ').filter(String::isNotEmpty)
        val half = words.size / 2
        val isTwice = half > 0 && words.size % 2 == 0 && words.take(half) == words.drop(half)
        return if (isTwice) words.take(half).joinToString(" ") else title
    }

    /** Replaces typographic apostrophes and dashes so that patterns only deal with ASCII ones. */
    fun plainPunctuation(text: String): String =
        text.replace('\u2019', '\'').replace('\u2013', '-').replace('\u2014', '-')

    /** Detects the edition kind from the entitlement name, tolerating the misspellings found in the data. */
    fun editionKind(displayName: String, fileExtension: String): EditionKind {
        val isLite = litePattern.matches(displayName)
        return when {
            perChapterPattern.matches(displayName) ->
                if (isLite) EditionKind.LiteFilePerChapter else EditionKind.FilePerChapter
            singleFilePattern.matches(displayName) ->
                if (isLite) EditionKind.LiteSingleFile else EditionKind.SingleFile
            fileExtension == "epub" -> EditionKind.Epub
            else -> EditionKind.Other
        }
    }

    /** Lowercased letters and digits only, for comparing names that differ in punctuation. */
    fun comparisonKey(text: String): String =
        text.lowercased().codePointTexts().filter { isLetterOrNumber(it.codePointAt(0)) }.joinToString("")
}
