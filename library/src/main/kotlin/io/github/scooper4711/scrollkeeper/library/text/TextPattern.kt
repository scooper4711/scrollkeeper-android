package io.github.scooper4711.scrollkeeper.library.text

/** A case-insensitive regular expression with string-based helpers. */
class TextPattern(pattern: String) {
    private val regex = Regex(pattern, RegexOption.IGNORE_CASE)

    fun matches(text: String): Boolean = regex.containsMatchIn(text)

    /** The whole match followed by its capture groups, or an empty list when there is no match. */
    fun captures(text: String): List<String> = regex.find(text)?.groupValues.orEmpty()

    fun removingMatches(text: String): String = replacingMatches(text, "")

    /** Replaces every match with `replacement`, taken literally. */
    fun replacingMatches(text: String, replacement: String): String =
        regex.replace(text, Regex.escapeReplacement(replacement))
}
