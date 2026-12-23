package io.github.scooper4711.scrollkeeper.library.text

import java.text.Normalizer
import java.util.Locale

/** How names are compared and sorted: Foundation's folding and `localizedStandardCompare`, as far as names need it. */
object TextOrder : Comparator<String> {
    // Only the accents of Latin, Greek and Cyrillic: elsewhere a mark makes another letter, and Foundation keeps it.
    private val accents = Regex("[\\u0300-\\u036F]+")
    private val whitespace = Regex("[\\t-\\r\\u0085\\p{Z}]+")
    private val parts = Regex("[0-9]+|[^0-9]")
    private val leadingZeros = Regex("(?<![0-9])0+(?=[0-9])")
    private val wideForms = '\uFF00'..'\uFFEF'

    /** The signs that come before digits and letters, in their order. */
    private const val SIGNS =
        " _-\u2013\u2014,;:!?\u2026.'\u2018\u2019\"\u201C\u201D()[]{}@*/\\&#%`^+<=>|~$"

    /** Letters that sort as others do, though they have no accent to take off. */
    private val sortedAs = mapOf('\u00E6' to "ae", '\u0153' to "oe", '\u00F8' to "o", '\u0142' to "l")

    private val bySpelling = compareBy<String> { withoutCase(decomposed(it)) }
        .thenBy { swappedCase(it) }
        .thenBy { it.length }
        .thenBy { it }

    /** `text` without case, accents, wide letters or doubled spaces, so spellings of one name are equal. */
    fun fold(text: String): String = tidy(folded(text))

    /** `text` with single spaces and none at its ends. */
    fun tidy(text: String): String = text.split(whitespace).filter(String::isNotEmpty).joinToString(" ")

    /**
     * The order of the Finder in English: "Part 2" before "Part 10", signs before digits before letters, whatever the
     * case and accents. Spellings of one name: without accents first, then lowercase first, then fewer zeros first.
     */
    override fun compare(first: String, second: String): Int = Key(first).compareTo(Key(second))

    /** A text ready to be compared many times: folding it is the costly part, and a long list compares each often. */
    internal class Key(private val text: String) : Comparable<Key> {
        private val parts = partsOf(text)

        override fun compareTo(other: Key): Int {
            for ((one, another) in parts.zip(other.parts)) {
                val order = compareParts(one, another)
                if (order != 0) return order
            }
            val length = parts.size.compareTo(other.parts.size)
            return if (length != 0) length else compareSpellings(text, other.text)
        }
    }

    private fun compareSpellings(first: String, second: String): Int {
        val order = bySpelling.compare(first.replace(leadingZeros, ""), second.replace(leadingZeros, ""))
        return if (order != 0) order else first.length.compareTo(second.length)
    }

    /** The text's characters, with each number in one piece. */
    private fun partsOf(text: String): List<String> {
        val sorted = folded(text).replace(whitespace) { " ".repeat(it.value.length) }
        return parts.findAll(sorted.map { sortedAs[it] ?: "$it" }.joinToString("")).map { it.value }.toList()
    }

    private fun compareParts(one: String, other: String): Int {
        if (!one[0].isAsciiDigit() || !other[0].isAsciiDigit()) return rank(one[0]).compareTo(rank(other[0]))
        val (number, otherNumber) = one.trimStart('0') to other.trimStart('0')
        val length = number.length.compareTo(otherNumber.length)
        return if (length != 0) length else number.compareTo(otherNumber)
    }

    private fun rank(char: Char): Int {
        val sign = SIGNS.indexOf(char)
        return if (sign >= 0) sign else SIGNS.length + char.code
    }

    private fun folded(text: String): String {
        val narrow = text.map { if (it in wideForms) Normalizer.normalize("$it", Normalizer.Form.NFKC) else "$it" }
        return withoutCase(decomposed(narrow.joinToString("")).replace(accents, "")).composed()
    }

    private fun decomposed(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)

    /** By way of uppercase, which writes out a sharp s and the ligatures as Foundation's folding does. */
    private fun withoutCase(text: String): String = text.lowercased().uppercase(Locale.ROOT).lowercased()

    private fun swappedCase(text: String): String =
        text.map { if (it.isUpperCase()) it.lowercaseChar() else it.uppercaseChar() }.joinToString("")

    private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'
}
