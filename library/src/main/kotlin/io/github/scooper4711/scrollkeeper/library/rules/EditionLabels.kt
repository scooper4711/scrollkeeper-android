package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.models.EditionKind
import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import io.github.scooper4711.scrollkeeper.library.text.TitleNormalizer
import io.github.scooper4711.scrollkeeper.library.text.codePointTexts
import io.github.scooper4711.scrollkeeper.library.text.composed
import io.github.scooper4711.scrollkeeper.library.text.isLetterOrNumber
import java.util.Locale

/** Makes a title's editions, each labeled by what tells it from the others. */
internal object EditionLabels {
    private val formatPrefix = TextPattern("""^(\(?download\)?|pdf)\s*-\s*""")
    private val separators = charArrayOf(' ', '-', ':', '\u2013')

    /** One edition for each entitlement, by kind and then by label. */
    fun makeEditions(entitlements: List<Entitlement>, title: String): List<Edition> = entitlements
        .map { makeEdition(it, title) }
        .sortedWith(compareBy({ it.kind }, { it.label.composed() }))

    private fun makeEdition(entitlement: Entitlement, title: String): Edition {
        val kind = TitleNormalizer.editionKind(entitlement.displayName, entitlement.fileExtension)
        val remainder = distinguishingPart(entitlement.displayName, title)
        val label = when {
            kind == EditionKind.Other -> remainder.ifEmpty { fallbackLabel(entitlement) }
            remainder.isEmpty() -> kind.label
            // "Single File (updated 2026-09-21)" already says what kind of edition it is.
            remainder.contains(kind.label, ignoreCase = true) -> remainder
            else -> "$remainder \u2013 ${kind.label}"
        }
        return Edition(entitlement, kind, label)
    }

    /**
     * What the entitlement name says beyond the title: `Dark Archive Remastered` gives `Remastered`. Names are
     * compared without punctuation, because Paizo spells the same title several ways.
     */
    private fun distinguishingPart(displayName: String, title: String): String {
        val name = TitleNormalizer.baseTitle(displayName)
        val nameKey = TitleNormalizer.comparisonKey(name)
        val titleKey = TitleNormalizer.comparisonKey(title)
        return when {
            titleKey.composed().startsWith(nameKey.composed()) -> ""
            nameKey.composed().startsWith(titleKey.composed()) ->
                tidyLabel(dropLeading(name, titleKey.codePointTexts().size))
            else -> name
        }
    }

    /** `(Download) - JPGs` gives `JPGs`, `(S2)` gives `S2`, `PDF - Assembled Maps` gives `Assembled Maps`. */
    private fun tidyLabel(text: String): String {
        // A title ending in a parenthesis leaves its closing parenthesis at the front of the remainder.
        val remainder = text.trimStart(')', *separators).trimEnd(*separators)
        val label = formatPrefix.removingMatches(remainder)
        val isInParentheses = label.startsWith("(") && label.endsWith(")") && label.count { it == '(' } == 1
        return (if (isInParentheses) label.drop(1).dropLast(1) else label).trim(*separators)
    }

    /** Drops characters from the front of `text` until `count` letters and digits are gone. */
    private fun dropLeading(text: String, count: Int): String {
        var remaining = count
        return text.codePointTexts().dropWhile { character ->
            val isDropped = remaining > 0
            if (isLetterOrNumber(character.codePointAt(0))) remaining -= 1
            isDropped
        }.joinToString("")
    }

    private fun fallbackLabel(entitlement: Entitlement): String =
        entitlement.fileExtension.uppercase(Locale.ROOT).ifEmpty { "Unavailable" }
}
