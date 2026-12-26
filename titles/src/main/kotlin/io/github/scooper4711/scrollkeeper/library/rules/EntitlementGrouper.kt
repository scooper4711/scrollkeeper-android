package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.models.ClassificationChoice
import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.scrollkeeper.library.text.TitleNormalizer
import io.github.scooper4711.scrollkeeper.library.text.characterCount
import io.github.scooper4711.scrollkeeper.library.text.composed
import java.util.Locale

/**
 * The data titles are built from. `metadata` is by SKU, `tags` and `choices` (the type and game system the user chose)
 * by title ID. Tags and choices stay here when their title isn't in the library: it may come back.
 */
data class CatalogSnapshot(
    val entitlements: List<Entitlement> = emptyList(),
    val metadata: Map<String, ProductMetadata> = emptyMap(),
    val tags: Map<String, List<String>> = emptyMap(),
    val choices: Map<String, ClassificationChoice> = emptyMap()
)

/** Groups entitlements into titles by product SKU and classifies them. */
object EntitlementGrouper {
    /** Paizo cuts product names off at this many characters. */
    private const val TRUNCATED_NAME_LENGTH = 50

    /**
     * Builds the titles, reusing those in `previous` whose entitlements, metadata, tags and choices are unchanged.
     * Classifying is the costly part, so this keeps rebuilds during a sync cheap.
     */
    fun makeTitles(snapshot: CatalogSnapshot, previous: List<LibraryTitle> = emptyList()): List<LibraryTitle> {
        val reusable = previous.associateBy { it.id }
        return snapshot.entitlements.groupBy { it.resolvedSKU.ifEmpty { it.packageID } }.map { (id, entitlements) ->
            val group = TitleGroup(id, PlaceholderNames.repairing(entitlements), snapshot)
            reusable[id]?.takeIf(group::matches) ?: makeTitle(group)
        }
    }

    /** Everything one title is built from. */
    private class TitleGroup(val id: String, val entitlements: List<Entitlement>, snapshot: CatalogSnapshot) {
        val sku: String = entitlements.first().resolvedSKU
        val metadata: ProductMetadata = snapshot.metadata[sku] ?: ProductMetadata.empty
        val tags: List<String> = snapshot.tags[id].orEmpty()
        val choice: ClassificationChoice = snapshot.choices[id] ?: ClassificationChoice()

        fun matches(title: LibraryTitle): Boolean =
            title.metadata == metadata && title.tags == tags && title.choice == choice &&
                title.editions.map { it.entitlement }.sortedBy { it.packageID } ==
                entitlements.sortedBy { it.packageID }
    }

    private fun makeTitle(group: TitleGroup): LibraryTitle {
        val name = titleName(group.entitlements)
        val formats = group.entitlements.map { it.fileExtension }.filter(String::isNotEmpty).distinct().sorted()
        val input = ClassificationInput(name, group.sku, group.metadata, formats.map { it.uppercase(Locale.ROOT) })
        return LibraryTitle(
            id = group.id,
            sku = group.sku,
            title = name,
            editions = EditionLabels.makeEditions(group.entitlements, name),
            metadata = group.metadata,
            automaticClassification = Classifier.classify(input),
            choice = group.choice,
            tags = group.tags
        )
    }

    /** The product name when Paizo gives one, otherwise the shortest normalized entitlement name. */
    private fun titleName(entitlements: List<Entitlement>): String {
        val displayTitles = entitlements.map { TitleNormalizer.baseTitle(it.displayName) }.filter(String::isNotEmpty)
        val productName = entitlements.map { it.productName }.firstOrNull(String::isNotEmpty).orEmpty()
        val productTitle = TitleNormalizer.baseTitle(productName)
        return when {
            productTitle.isEmpty() -> displayTitles.minByOrNull(String::characterCount) ?: "Untitled"
            productName.characterCount() < TRUNCATED_NAME_LENGTH -> productTitle
            else -> untruncated(productTitle, displayTitles)
        }
    }

    /** Paizo cuts product names off at fifty characters; an entitlement name usually has the rest. */
    private fun untruncated(productTitle: String, displayTitles: List<String>): String {
        val key = TitleNormalizer.comparisonKey(productTitle).composed()
        return displayTitles.filter { TitleNormalizer.comparisonKey(it).composed().startsWith(key) }
            .minByOrNull(String::characterCount) ?: productTitle
    }
}
