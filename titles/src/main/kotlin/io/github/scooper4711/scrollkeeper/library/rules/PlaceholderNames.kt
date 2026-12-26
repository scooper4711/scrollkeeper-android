package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import io.github.scooper4711.scrollkeeper.library.text.firstCharacters
import io.github.scooper4711.scrollkeeper.library.text.trimmedSpaces

/**
 * Gives sensible names to editions whose name in Paizo's library is a placeholder, such as "Test" or "Accidental
 * duplicate package - disregard", while the files behind them are the real thing.
 *
 * A placeholder edition takes the name of a properly named edition of the same product with the same kind of file
 * (same file type and number of files), with the start of its package ID added so the two can be told apart (the
 * placeholder edition is sometimes the newer one). Not its update date: that changes when Paizo updates the file, and
 * the name is also the file's name on disk. Without such an edition, the name is built from the product name the way
 * Paizo names editions: "<product> - Single File" for a PDF, the product name otherwise.
 *
 * Only the products listed in `affectedSKUs` are repaired, the two where Stephen met such names (scrollkeeper#40), so
 * no other edition anywhere is renamed by a guess.
 */
internal object PlaceholderNames {
    /** Starfinder Player Core and Pathfinder Lost Omens: Draconic Codex. */
    val affectedSKUs = setOf("PZO22001E", "PZO13007E")

    private const val PACKAGE_ID_LENGTH = 8
    private val placeholder = TextPattern(
        """^\s*(test|tbd|placeholder)\s*$|\bdisregard\b|\bdo not (use|download)\b""" +
            """|\baccidental(ly)? (duplicate|upload)"""
    )

    fun isPlaceholder(displayName: String): Boolean = placeholder.matches(displayName)

    /** `entitlements` (one product's) with placeholder names replaced. */
    fun repairing(entitlements: List<Entitlement>): List<Entitlement> {
        if (entitlements.none(::isRepaired)) return entitlements
        val named = entitlements.filterNot { isPlaceholder(it.displayName) }
        return entitlements.map {
            if (isRepaired(it)) it.copy(displayName = repairedName(it, named)) else it
        }
    }

    /** True when `entitlement` is one whose name `repairing` replaces. */
    fun isRepaired(entitlement: Entitlement): Boolean = entitlement.resolvedSKU in affectedSKUs &&
        isPlaceholder(entitlement.displayName) && entitlement.productName.isNotEmpty()

    private fun repairedName(entitlement: Entitlement, named: List<Entitlement>): String {
        val twin = named.firstOrNull { isSameKind(it, entitlement) }
        return when {
            // The package, which never changes, and not the update date, which does: the name is the file's path.
            twin != null ->
                "${twin.displayName.trimmedSpaces()} (${entitlement.packageID.firstCharacters(PACKAGE_ID_LENGTH)})"
            entitlement.fileExtension == "pdf" -> "${entitlement.productName} - Single File"
            else -> entitlement.productName
        }
    }

    private fun isSameKind(first: Entitlement, second: Entitlement): Boolean =
        first.fileExtension == second.fileExtension && first.assetCount == second.assetCount
}
