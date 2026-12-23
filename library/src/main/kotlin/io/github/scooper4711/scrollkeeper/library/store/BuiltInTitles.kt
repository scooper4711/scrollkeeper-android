package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.scrollkeeper.library.stored.CatalogSnapshot

/** A title every library offers: its download and what the store would say about it. */
data class BuiltInTitle(val entitlement: Entitlement, val metadata: ProductMetadata)

/**
 * Free Paizo downloads that every library offers, though Paizo's library doesn't list them: they are added when the
 * library is built, never stored with what Paizo lists, and downloaded from their public address without signing in.
 */
object BuiltInTitles {
    /** The prefix of a built-in title's package ID, which no package from Paizo has. */
    internal const val PACKAGE_PREFIX = "builtin-"

    /**
     * The Divine Mysteries Web Supplement: every deity's edicts, anathema and other stat lines in one table, which
     * Field Guide reads.
     */
    const val WEB_SUPPLEMENT_SKU = "PZO13003WS"

    /**
     * The Gods & Magic Web Supplement: divine intercessions (boons and curses) for twenty deities, written before the
     * remaster.
     */
    const val GODS_AND_MAGIC_SUPPLEMENT_SKU = "PZO9303WS"

    private const val COVERS = "https://cdn11.bigcommerce.com/s-e0sdfpgiwh/images/stencil/480w/products/"

    val webSupplement = title(
        ProductMetadata(
            sku = WEB_SUPPLEMENT_SKU,
            name = "Pathfinder Lost Omens Divine Mysteries Web Supplement",
            brand = "Pathfinder 2E Remaster",
            categoryPath = listOf("Pathfinder", "Lost Omens Campaign Setting", "Digital Editions"),
            summary = "A free table of every deity's title, areas of concern, edicts, anathema and devotee " +
                "benefits, from the gods of Lost Omens Divine Mysteries to those only named in it.",
            pageCount = 23,
            // The cover of the book it supplements, Lost Omens Divine Mysteries (PZO13003E), unaltered.
            coverURL = COVERS + "14392/19239/PZO13003-HC_Divine_Mysteries_2D-Print_1__89498.1755128616.jpg"
        ),
        fileName = "PZO13003_SupplementalGodTable.pdf",
        address = "https://downloads.paizo.com/PZO13003_SupplementalGodTable.pdf"
    )

    val godsAndMagicSupplement = title(
        ProductMetadata(
            sku = GODS_AND_MAGIC_SUPPLEMENT_SKU,
            name = "Pathfinder Lost Omens Gods & Magic Web Supplement",
            brand = "Pathfinder 2E",
            categoryPath = listOf("Pathfinder", "Lost Omens Campaign Setting", "Digital Editions"),
            summary = "Free divine intercessions, boons and curses, for twenty more deities of Lost Omens Gods " +
                "& Magic, with advice on creating new ones.",
            pageCount = 10,
            // The cover of the book it supplements, Lost Omens Gods & Magic (PZO9303E), unaltered.
            coverURL = COVERS + "5912/18260/PZO9303__99639.1755531483.jpg"
        ),
        fileName = "PZO9303 Gods & Magic Web Supplement.pdf",
        address = "https://paizo-images.s3-us-west-2.amazonaws.com/image/download/" +
            "PZO9303+Gods+%26+Magic+Web+Supplement.pdf"
    )

    /** The titles the app adds. */
    val all: List<BuiltInTitle> = listOf(webSupplement, godsAndMagicSupplement)

    /** True for an entitlement the app adds itself, rather than Paizo's library. */
    operator fun contains(entitlement: Entitlement): Boolean = entitlement.packageID.startsWith(PACKAGE_PREFIX)

    /** True for the SKU of a built-in title, whose metadata Paizo's store doesn't have. */
    fun containsSKU(sku: String): Boolean = all.any { it.metadata.sku == sku }

    private fun title(metadata: ProductMetadata, fileName: String, address: String) = BuiltInTitle(
        Entitlement(
            packageID = PACKAGE_PREFIX + metadata.sku,
            displayName = metadata.name,
            providedBySKU = metadata.sku,
            productSKUs = listOf(metadata.sku),
            productName = metadata.name,
            fileName = fileName,
            filePath = address,
            assetCount = 1
        ),
        metadata
    )
}

/**
 * The snapshot with `titles` added, and their metadata where none is stored; unchanged while it lists nothing, so a
 * library that hasn't been read yet still reads as empty. What it returns is for showing, not for storing.
 */
fun CatalogSnapshot.adding(titles: List<BuiltInTitle>): CatalogSnapshot {
    if (entitlements.isEmpty()) return this
    val listed = entitlements.map { it.packageID }.toSet()
    val added = titles.filter { it.entitlement.packageID !in listed }
    return copy(
        entitlements = entitlements + added.map { it.entitlement },
        metadata = added.associate { it.metadata.sku to it.metadata } + metadata
    )
}
