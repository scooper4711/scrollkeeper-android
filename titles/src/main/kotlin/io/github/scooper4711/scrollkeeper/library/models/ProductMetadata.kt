package io.github.scooper4711.scrollkeeper.library.models

import java.time.Instant
import kotlinx.serialization.Serializable

/** What the public storefront knows about a product. Fields missing from an older file take their empty value. */
@Serializable
data class ProductMetadata(
    val sku: String,
    val name: String = "",
    val storePath: String = "",
    val summary: String = "",
    val coverURL: String = "",
    val brand: String = "",
    val categoryPath: List<String> = emptyList(),
    val pageCount: Int = 0,
    val author: String = "",
    /** The storefront's "Starting Level" field, such as `10-14`. */
    val startingLevel: String = "",
    /** The day of release as noon UTC, for the few products whose store page gives one. */
    @Serializable(with = StoredDate::class) val releaseDate: Instant? = null
) {
    /** True when the storefront did not know the product. */
    val isEmpty: Boolean
        get() = name.isEmpty() && summary.isEmpty()

    /** The product's page in the store, or an empty string. */
    val storeURL: String
        get() = if (storePath.isEmpty()) "" else "https://store.paizo.com$storePath"

    companion object {
        /** Raised whenever a field is added, so that metadata stored by an older version is fetched again. */
        const val SCHEMA_VERSION = 4

        val empty = ProductMetadata(sku = "")
    }
}
