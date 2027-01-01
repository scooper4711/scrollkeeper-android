package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import io.github.scooper4711.scrollkeeper.library.text.composed
import io.github.scooper4711.scrollkeeper.library.text.lowercased
import io.github.scooper4711.scrollkeeper.library.text.trimmedSpaces

/** A title in two, without the colon between them. `beginning` is empty for a title that stays whole. */
data class TitleParts(val beginning: String, val rest: String)

/**
 * The beginnings that many titles of a library share, such as "Pathfinder Flip-Mat Classics" in "Pathfinder Flip-Mat
 * Classics: Town Square", so that the list can show them apart from what tells the titles from each other.
 *
 * Worked out for all `titles` at once, which must be the whole library: a title then looks the same during a search.
 * Titles and beginnings that differ only in case or spaces count as the same one; each title keeps its own spelling.
 */
class SharedBeginnings(titles: Collection<String>) {
    private val partsByTitle: Map<String, TitleParts> = titles.toSet().map { it to split(it) }
        .filter { (_, parts) -> parts.beginning.isNotEmpty() }
        .groupBy { (_, parts) -> comparable(parts.beginning) }.values
        .filter { alike -> alike.distinctBy { (title, _) -> comparable(title) }.size >= FEWEST_TITLES }
        .flatten().toMap()

    fun parts(title: String): TitleParts = partsByTitle[title] ?: whole(title)

    private companion object {
        /** How many different titles have to share a beginning. */
        const val FEWEST_TITLES = 5

        /**
         * A scenario's number without the number sign, such as "4-P1". Its letters are capitals, also in a pattern that
         * ignores case: "3-d Maps" is no scenario.
         */
        const val SCENARIO = """(?-i:[0-9]+[A-Z]?-(?:[0-9]+[A-Z]?|[A-Z][0-9]?)(?:[:\s]|$))"""

        /** Up to the first colon before a space or the first number, "#163" or "4-P1", whichever comes first. */
        val place = TextPattern("""^([\s\S]*?)(?::(?=\s)|(?=\s(?:#[0-9]|$SCENARIO)))([\s\S]*)$""")
        val spaces = TextPattern("""\s+""")

        /** Whole when there is nothing before or after the first place; the next one isn't tried. */
        fun split(title: String): TitleParts {
            val sides = place.captures(title).drop(1).map(String::trimmedSpaces)
            return if (sides.isEmpty() || sides.any(String::isEmpty)) whole(title) else TitleParts(sides[0], sides[1])
        }

        fun whole(title: String) = TitleParts("", title)

        /** Composed, because Swift takes an accent written as one character or as two for the same. */
        fun comparable(text: String): String =
            spaces.replacingMatches(text.composed().lowercased(), " ").trimmedSpaces()
    }
}
