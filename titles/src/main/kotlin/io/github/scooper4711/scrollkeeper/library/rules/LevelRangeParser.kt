package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import io.github.scooper4711.scrollkeeper.library.text.TitleNormalizer
import io.github.scooper4711.scrollkeeper.library.text.trimmedSpaces
import io.github.scooper4711.scrollkeeper.library.text.wholeNumber

/**
 * Reads the character levels an adventure is written for from its summary.
 *
 * Public only for the rule cases in the test fixtures of `library`.
 */
object LevelRangeParser {
    private const val HIGHEST_LEVEL = 25
    private const val ORDINAL = """(\d{1,2})(?:st|nd|rd|th)?"""
    private val rangePatterns = listOf(
        TextPattern("""$ORDINAL[\s-]*(?:-|through|to)[\s-]*$ORDINAL[\s-]+level"""),
        TextPattern("""\b(?:levels?|tiers?)\s+(\d{1,2})\s*(?:-|to|through)\s*(\d{1,2})\b""")
    )
    private val singlePattern = TextPattern(
        """\bfor\s+(?:\w+\s+)?$ORDINAL[\s-]+level\s+(?:characters|pcs|heroes)"""
    )

    fun parse(text: String): IntRange? {
        val plain = TitleNormalizer.plainPunctuation(text)
        return (rangePatterns + singlePattern).firstNotNullOfOrNull { pattern ->
            plausibleRange(pattern.captures(plain).drop(1))
        }
    }

    /** Parses the storefront's "Starting Level" field: `10-14` or `5`. */
    fun parseField(value: String): IntRange? {
        val numbers = TitleNormalizer.plainPunctuation(value).split('-').filter(String::isNotEmpty)
        return if (numbers.size <= 2) plausibleRange(numbers.map(String::trimmedSpaces)) else null
    }

    /** The range from the first number to the last, which may be the same one; null when they aren't levels. */
    private fun plausibleRange(numbers: List<String>): IntRange? {
        val low = numbers.firstOrNull()?.wholeNumber() ?: return null
        val high = numbers.last().wholeNumber() ?: return null
        return if (low >= 1 && high in low..HIGHEST_LEVEL) low..high else null
    }
}
