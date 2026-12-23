package io.github.scooper4711.scrollkeeper.library.text

import java.text.Normalizer
import java.util.Locale

/** How names are compared and sorted: Foundation's folding and `localizedStandardCompare`, as far as names need it. */
object TextOrder : Comparator<String> {
    private val marks = Regex("\\p{Mn}+")
    private val whitespace = Regex("\\s+")
    private val runs = Regex("[0-9]+|[^0-9]+")
    private val wideForms = '\uFF00'..'\uFFEF'

    /** `text` without case, accents, wide letters or doubled spaces, so spellings of one name are equal. */
    fun fold(text: String): String {
        val narrow = text.map { if (it in wideForms) Normalizer.normalize("$it", Normalizer.Form.NFKC) else "$it" }
        val plain = Normalizer.normalize(narrow.joinToString(""), Normalizer.Form.NFD).replace(marks, "")
        return tidy(plain.lowercase(Locale.ROOT))
    }

    /** `text` with single spaces and none at its ends. */
    fun tidy(text: String): String = text.split(whitespace).filter(String::isNotEmpty).joinToString(" ")

    /** The order of the Finder: "Part 2" before "Part 10", whatever the case; spellings of one name by their text. */
    override fun compare(first: String, second: String): Int {
        val firstRuns = runs.findAll(fold(first)).map { it.value }.toList()
        val secondRuns = runs.findAll(fold(second)).map { it.value }.toList()
        for ((one, other) in firstRuns.zip(secondRuns)) {
            val order = compareRuns(one, other)
            if (order != 0) return order
        }
        val length = firstRuns.size.compareTo(secondRuns.size)
        return if (length != 0) length else first.compareTo(second)
    }

    private fun compareRuns(one: String, other: String): Int {
        if (!one[0].isAsciiDigit() || !other[0].isAsciiDigit()) return one.compareTo(other)
        val (number, otherNumber) = one.trimStart('0') to other.trimStart('0')
        val length = number.length.compareTo(otherNumber.length)
        return if (length != 0) length else number.compareTo(otherNumber)
    }

    private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'
}
