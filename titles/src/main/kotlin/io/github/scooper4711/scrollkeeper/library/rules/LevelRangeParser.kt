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

    /** A volume of an adventure path never covers as many levels as this; its whole campaign does. */
    private const val LEVELS_OF_A_CAMPAIGN = 10
    private const val ORDINAL = """(\d{1,2})(?:st|nd|rd|th)?"""
    private val rangePatterns = listOf(
        TextPattern("""$ORDINAL[\s-]*(?:-|through|to|or)[\s-]*$ORDINAL[\s-]+level\b"""),
        TextPattern("""\b(?:levels?|tiers?)\s+(?:from\s+)?(\d{1,2})\s*(?:-|to|through)\s*(\d{1,2})\b"""),
        TextPattern("""\bstarting at $ORDINAL level and [^.]{0,60}?\breach(?:ing)? $ORDINAL level""")
    )
    private val singlePattern = TextPattern(
        """\bfor\s+(?:[\w-]+\s+){0,3}$ORDINAL[\s-]+level\s+(?:\w+\s+)?(?:characters|pcs|heroes)"""
    )

    /**
     * A text that names a whole campaign's levels beside a single level of its own is about the single one. That is
     * looked for outside the range, whose last level would be taken for one: "for 1st to 12th level characters".
     */
    fun parse(text: String): IntRange? {
        val plain = TitleNormalizer.plainPunctuation(text)
        val found = rangePatterns.asSequence().map { it.captures(plain) }.firstOrNull { levels(it) != null }.orEmpty()
        val range = levels(found) ?: return levels(singlePattern.captures(plain))
        if (range.count() < LEVELS_OF_A_CAMPAIGN) return range
        return levels(singlePattern.captures(plain.replace(found.first(), ". "))) ?: range
    }

    private fun levels(captures: List<String>): IntRange? = plausibleRange(captures.drop(1))

    /**
     * Parses the storefront's "Starting Level" field: `10-14` or `5`. It is a bracket of the store's search that the
     * adventure starts in, not the levels it is written for, so what the title or summary says goes first.
     */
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
