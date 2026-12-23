package io.github.scooper4711.scrollkeeper.library.stored

import io.github.scooper4711.scrollkeeper.library.models.ClassificationChoice
import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata

/** Everything the library is built from: what the stores list, and what the user added. */
data class CatalogSnapshot(
    val entitlements: List<Entitlement> = emptyList(),
    /** By SKU. */
    val metadata: Map<String, ProductMetadata> = emptyMap(),
    /** By title ID. A title that isn't in the catalog keeps its tags: it may come back. */
    val tags: Map<String, List<String>> = emptyMap(),
    /** The type and game system the user chose, by title ID; kept like the tags. */
    val choices: Map<String, ClassificationChoice> = emptyMap()
)
