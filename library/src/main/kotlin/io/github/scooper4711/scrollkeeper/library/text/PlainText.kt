package io.github.scooper4711.scrollkeeper.library.text

import java.text.BreakIterator
import java.text.Normalizer
import java.util.Locale

// What Foundation and Swift's String do where Kotlin's own functions answer differently.

private const val FIRST_COMBINING_MARK = '\u0300'
private const val ZERO_WIDTH_SPACE = '\u200B'
private const val CAPITAL_SIGMA = '\u03A3'
private const val NEXT_LINE = '\u0085'

private val lettersAndNumbers = setOf(
    Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER, Character.MODIFIER_LETTER,
    Character.OTHER_LETTER, Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK,
    Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER
)

/** Lowercase, and a Greek sigma at the end of a word like any other: `lowercase` gives it another form there. */
internal fun String.lowercased(): String =
    if (CAPITAL_SIGMA !in this) lowercase(Locale.ROOT)
    else codePointTexts().joinToString("") { it.lowercase(Locale.ROOT) }

/** The text without the spaces and tabs at its ends, a no-break space too; line breaks stay. */
internal fun String.trimmedSpaces(): String = trim(::isSpaceOrTab)

/** The text without the blank space at its ends, line breaks too. */
internal fun String.trimmedBlanks(): String =
    trim { isSpaceOrTab(it) || it in '\n'..'\r' || it == NEXT_LINE || it == '\u2028' || it == '\u2029' }

private fun isSpaceOrTab(char: Char): Boolean =
    char == '\t' || char == ZERO_WIDTH_SPACE || Character.getType(char) == Character.SPACE_SEPARATOR.toInt()

/** The number written in ASCII digits, or null. `toIntOrNull` reads the digits of every script. */
internal fun String.wholeNumber(): Int? = if (all { it < '\u0080' }) toIntOrNull() else null

/** True for letters, combining marks and all kinds of numbers: Foundation's alphanumerics. */
internal fun isLetterOrNumber(codePoint: Int): Boolean = Character.getType(codePoint).toByte() in lettersAndNumbers

/** The text's Unicode characters, one string each. */
internal fun String.codePointTexts(): List<String> {
    val texts = mutableListOf<String>()
    var start = 0
    while (start < length) {
        val end = start + Character.charCount(codePointAt(start))
        texts += substring(start, end)
        start = end
    }
    return texts
}

/** How many characters a reader sees: a letter and the accent that follows it are one. */
internal fun String.characterCount(): Int = characterEnds().size

/** The first `count` characters a reader sees. */
internal fun String.firstCharacters(count: Int): String {
    val ends = characterEnds()
    return if (ends.size <= count) this else take(ends[count - 1])
}

private fun String.characterEnds(): List<Int> {
    if (all { it < FIRST_COMBINING_MARK && it != '\r' }) return (1..length).toList()
    val boundaries = BreakIterator.getCharacterInstance(Locale.ROOT)
    boundaries.setText(this)
    return generateSequence { boundaries.next().takeIf { it != BreakIterator.DONE } }.toList()
}

/** One spelling for an accented letter, whether the text has it as one character or as a letter and a mark. */
internal fun String.composed(): String = Normalizer.normalize(this, Normalizer.Form.NFC)
