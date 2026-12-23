package io.github.scooper4711.scrollkeeper.library.models

import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import io.github.scooper4711.scrollkeeper.library.text.composed
import io.github.scooper4711.scrollkeeper.library.text.lowercased
import java.time.Instant

enum class EditionKind(val label: String) {
    SingleFile("Single File"),
    FilePerChapter("File per Chapter"),
    LiteSingleFile("Lite Single File"),
    LiteFilePerChapter("Lite File per Chapter"),
    Epub("ePub"),
    Other("")
}

/** One entitlement shown inside its title. */
data class Edition(val entitlement: Entitlement, val kind: EditionKind, val label: String) {
    val id: String
        get() = entitlement.packageID

    /**
     * A zip that is only the means of delivering documents, such as the chapters of a book or a scenario with its
     * maps: unpacked after download so the files can be opened.
     */
    val isUnpackedArchive: Boolean
        get() = entitlement.isArchive && !isSavedElsewhere

    /**
     * A zip of material that is not for reading in the app, such as a community use package or a set of images: saved
     * where the user chooses and not kept by the app.
     */
    val isSavedElsewhere: Boolean
        get() = entitlement.isArchive && (assetPackName.matches(entitlement.displayName) ||
            entitlement.categoryPath.any(assetPackCategory::matches))

    private companion object {
        val assetPackName = TextPattern("""Community Use|\bJPE?Gs?\b|\bPNGs?\b|\bLogos?\b|\bIcons?\b|Audiobook""")

        /** DriveThruRPG's product types for art and publishing material. */
        val assetPackCategory = TextPattern("^(Stock Art|Publisher Resources)$")
    }
}

/**
 * One product: all entitlements that come from the same SKU. `classification` is the one shown, the automatic one
 * with the user's `choice` applied.
 */
data class LibraryTitle(
    val id: String,
    val sku: String,
    val title: String,
    val editions: List<Edition>,
    val metadata: ProductMetadata = ProductMetadata.empty,
    val automaticClassification: Classification = Classification(),
    val choice: ClassificationChoice = ClassificationChoice(),
    val tags: List<String> = emptyList()
) {
    val classification: Classification = choice.appliedTo(automaticClassification)

    /** When the newest edition joined the library; the distant past when Paizo doesn't say. */
    val dateAdded: Instant = editions.mapNotNull { it.entitlement.dateGranted }.maxOrNull() ?: Instant.MIN

    /** Lowercased text the search field matches against, each accented letter as one character. */
    val searchText: String by lazy {
        val parts = listOf(
            title, sku, classification.series, metadata.author, metadata.summary,
            classification.productLine.label, classification.gameSystem.label
        ) + editions.map { it.entitlement.displayName } + tags
        parts.joinToString(" ").lowercased().composed()
    }

    /** The title in a form that sorts naturally with plain string comparison: `#2` before `#10`. */
    val titleSortKey: String by lazy { naturalSortKey(title) }

    /** The stores the title's editions come from, in `LibrarySource` order. */
    val sources: List<LibrarySource>
        get() = LibrarySource.entries.filter { source -> editions.any { it.entitlement.source == source } }

    /** Fallback artwork from the entitlement itself when the storefront has no cover. */
    val fallbackImageURL: String
        get() = editions.firstNotNullOfOrNull { it.entitlement.productImageURLs.firstOrNull() }.orEmpty()

    companion object {
        // A digit with a combining mark is another character, and isn't padded.
        private val digits = Regex("(?:[0-9](?![\\p{M}\\u200C\\u200D]))+")
        private const val DIGITS_SORTED = 6

        /** Lowercases and pads every run of digits to six places. */
        fun naturalSortKey(text: String): String =
            digits.replace(text.lowercased()) { it.value.padStart(DIGITS_SORTED, '0') }
    }
}
