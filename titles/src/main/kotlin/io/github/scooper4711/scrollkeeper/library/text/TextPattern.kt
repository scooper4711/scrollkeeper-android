package io.github.scooper4711.scrollkeeper.library.text

import java.util.regex.Matcher
import java.util.regex.Pattern

/** A case-insensitive regular expression with string-based helpers. Letters, digits and spaces are Unicode's. */
class TextPattern(pattern: String) {
    private val pattern: Pattern = Pattern.compile(pattern, PatternFlags.supported)

    fun matches(text: String): Boolean = pattern.matcher(text).find()

    /** The whole match followed by its capture groups, or an empty list when there is no match. */
    fun captures(text: String): List<String> {
        val matcher = pattern.matcher(text)
        return if (matcher.find()) (0..matcher.groupCount()).map { matcher.group(it).orEmpty() } else emptyList()
    }

    fun removingMatches(text: String): String = replacingMatches(text, "")

    /** Replaces every match with `replacement`, taken literally. */
    fun replacingMatches(text: String, replacement: String): String =
        pattern.matcher(text).replaceAll(Matcher.quoteReplacement(replacement))
}

/**
 * How every `TextPattern` is compiled, decided once. The Apple app's patterns run on ICU, where `\b`, `\d`, `\s` and
 * `\w` know all of Unicode. Android's `Pattern` is ICU too, always does the same, and may refuse the flag that asks
 * for it. The desktop's `Pattern`, which the tests run on, takes them as ASCII unless it gets that flag.
 */
internal object PatternFlags {
    const val ANY_CASE = Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    const val ANY_CASE_AND_LETTER = ANY_CASE or Pattern.UNICODE_CHARACTER_CLASS

    val supported: Int = choose { Pattern.compile("", it) }

    fun choose(compile: (Int) -> Unit): Int = try {
        compile(ANY_CASE_AND_LETTER)
        ANY_CASE_AND_LETTER
    } catch (_: IllegalArgumentException) {
        ANY_CASE
    }
}
