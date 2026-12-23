package io.github.scooper4711.scrollkeeper.library

import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata

/** Builders for test data modeled on Paizo's responses. None of it is real account data. */
object Fixtures {
    fun entitlement(
        displayName: String,
        sku: String = "",
        file: String = "book.pdf",
        productName: String = ""
    ) = Entitlement(
        packageID = "pkg-$displayName",
        displayName = displayName,
        customerID = "1001",
        providedBySKU = sku,
        productName = productName,
        fileName = file,
        filePath = if (file.isEmpty()) "" else "https://bucket.example/$file",
        assetCount = if (file.endsWith(".zip")) 3 else 1
    )

    fun metadata(sku: String, brand: String = "", summary: String = "") = ProductMetadata(
        sku = sku, name = "Product $sku", brand = brand, summary = summary, coverURL = "https://cdn.example/$sku.jpg"
    )
}
