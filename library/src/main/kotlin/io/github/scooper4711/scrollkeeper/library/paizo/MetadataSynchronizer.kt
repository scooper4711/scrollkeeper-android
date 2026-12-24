package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.tabletopkit.http.HttpClient
import io.github.scooper4711.tabletopkit.http.HttpRequest
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** A title that needs metadata, and the image to use when the storefront has no cover for it. */
data class MetadataRequest(val sku: String, val fallbackImageURL: String = "")

/** Fetches storefront metadata and cover artwork for batches of SKUs. */
class MetadataSynchronizer(
    private val storefront: StorefrontClient,
    private val http: HttpClient,
    private val covers: CoverStore
) {
    /**
     * Metadata for every requested SKU. One the storefront doesn't know gets a record with only the fallback image,
     * so it is not asked for again. Returns nothing when the storefront cannot be reached, so that the batch is tried
     * again later.
     */
    suspend fun fetch(requests: List<MetadataRequest>): List<ProductMetadata> {
        if (requests.isEmpty()) return emptyList()
        val found = answerOrNull { storefront.fetchMetadata(requests.map { it.sku }) } ?: return emptyList()
        val bySKU = found.filterNot { it.isEmpty }.associateBy { it.sku }
        val metadata = requests.map { request ->
            val product = bySKU[request.sku] ?: ProductMetadata(sku = request.sku)
            if (product.coverURL.isEmpty()) product.copy(coverURL = request.fallbackImageURL) else product
        }
        downloadCovers(metadata)
        return metadata
    }

    private suspend fun downloadCovers(metadata: List<ProductMetadata>) = coroutineScope {
        metadata.filter { it.coverURL.isNotEmpty() && !covers.hasCover(it.sku) }
            .forEach { launch { downloadCover(it) } }
    }

    /** Downloads and stores the product's cover; does nothing when the download fails. */
    internal suspend fun downloadCover(product: ProductMetadata) {
        val response = answerOrNull { http.send(HttpRequest(product.coverURL)) } ?: return
        if (response.isSuccess && response.data.isNotEmpty()) covers.store(response.data, product.sku)
    }
}
