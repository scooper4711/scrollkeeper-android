package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal class ProductRecord(val name: String? = null, val sku: String? = null, val images: List<String>? = null)

@Serializable
internal class ProductReferenceRecord(val sku: String? = null)

@Serializable
internal class PackageRecord(
    @SerialName("File") val file: String? = null,
    @SerialName("Filepath") val filepath: String? = null,
    @SerialName("DisplayName") val displayName: String? = null,
    @SerialName("DigitalAssets") val digitalAssets: List<FlexibleString>? = null,
    @SerialName("Products") val products: List<ProductReferenceRecord>? = null,
    @SerialName("DateLastUpdated") val dateLastUpdated: String? = null
)

/** The wire format of an entitlement in Paizo's library data. */
@Serializable
internal class EntitlementRecord(
    @SerialName("DigitalPackageID") val packageID: FlexibleString,
    @SerialName("PackageDisplayName") val displayName: String? = null,
    @SerialName("CustomerID") val customerID: FlexibleString? = null,
    @SerialName("ProvidedByProductSku") val providedBySKU: String? = null,
    @SerialName("DateEntitlementGranted") val dateGranted: String? = null,
    @SerialName("PackageDateLastUpdated") val dateUpdated: String? = null,
    @SerialName("CategoryPath") val categoryPath: List<String>? = null,
    @SerialName("Product") val product: ProductRecord? = null,
    @SerialName("DigitalPackage") val digitalPackage: PackageRecord? = null
) {
    fun toEntitlement(): Entitlement = withPackage(
        Entitlement(
            packageID = packageID.value,
            displayName = displayName.orEmpty(),
            customerID = customerID?.value.orEmpty(),
            providedBySKU = providedBySKU.orEmpty(),
            productSKUs = listOfNotNull(product?.sku),
            productName = product?.name.orEmpty(),
            productImageURLs = product?.images.orEmpty(),
            categoryPath = categoryPath.orEmpty(),
            dateGranted = dateGranted?.let(PaizoDateParser::parse),
            dateUpdated = dateUpdated?.let(PaizoDateParser::parse)
        )
    )

    /** What the package says, which gives the name and the date only where the entry itself has none. */
    private fun withPackage(entitlement: Entitlement): Entitlement {
        val details = digitalPackage ?: return entitlement
        return entitlement.copy(
            displayName = displayName ?: details.displayName.orEmpty(),
            productSKUs = entitlement.productSKUs + details.products.orEmpty().mapNotNull { it.sku },
            fileName = details.file.orEmpty(),
            filePath = details.filepath.orEmpty(),
            assetCount = details.digitalAssets.orEmpty().size,
            dateUpdated = (dateUpdated ?: details.dateLastUpdated)?.let(PaizoDateParser::parse)
        )
    }
}

/** The wire format of the single-entitlement lookup, of which only the package is read. */
@Serializable
internal class FileStatusRecord(val data: PackageHolderRecord? = null)

@Serializable
internal class PackageHolderRecord(@SerialName("DigitalPackage") val digitalPackage: PackageRecord? = null)
