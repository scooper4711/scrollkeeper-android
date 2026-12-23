package io.github.scooper4711.scrollkeeper.library.models

/** Builders for test data modeled on Paizo's. None of it is real account data. */
object Samples {
    fun entitlement(displayName: String, sku: String = "", file: String = "book.pdf") = Entitlement(
        packageID = "pkg-$displayName",
        displayName = displayName,
        customerID = "1001",
        providedBySKU = sku,
        fileName = file,
        filePath = if (file.isEmpty()) "" else "https://bucket.example/$file",
        assetCount = if (file.endsWith(".zip")) 3 else 1
    )

    fun edition(entitlement: Entitlement) = Edition(entitlement, EditionKind.Other, "")

    fun title(name: String, vararg entitlements: Entitlement) = LibraryTitle(
        id = entitlements.first().providedBySKU,
        sku = entitlements.first().providedBySKU,
        title = name,
        editions = entitlements.map(::edition)
    )

    fun metadata(sku: String, summary: String = "") = ProductMetadata(
        sku = sku, name = "Product $sku", summary = summary, coverURL = "https://cdn.example/$sku.jpg"
    )
}
