package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.scrollkeeper.library.rules.AuthorParser
import io.github.scooper4711.scrollkeeper.library.text.trimmedBlanks
import io.github.scooper4711.scrollkeeper.library.text.wholeNumber
import kotlinx.serialization.Serializable

/** A GraphQL connection: `{ edges: [{ node }] }`. */
@Serializable
internal class GraphEdges<Node>(private val edges: List<Edge<Node>>) {
    @Serializable
    class Edge<Node>(val node: Node)

    val nodes: List<Node>
        get() = edges.map { it.node }
}

/** The storefront's GraphQL shape for one product. */
@Serializable
internal class ProductNode(
    val name: String? = null,
    val path: String? = null,
    val plainTextDescription: String? = null,
    val brand: Named? = null,
    val defaultImage: Image? = null,
    val categories: GraphEdges<Category>? = null,
    val customFields: GraphEdges<Named>? = null
) {
    @Serializable
    class Named(val name: String? = null, val value: String? = null)

    @Serializable
    class Image(val url: String? = null)

    @Serializable
    class Category(val breadcrumbs: GraphEdges<Named>? = null) {
        val path: List<String>
            get() = breadcrumbs?.nodes.orEmpty().mapNotNull { it.name }
    }

    fun metadata(requestedSKU: String): ProductMetadata {
        val summary = plainTextDescription.orEmpty().trimmedBlanks()
        return ProductMetadata(
            sku = requestedSKU,
            name = name.orEmpty(),
            storePath = path.orEmpty(),
            summary = summary,
            coverURL = defaultImage?.url.orEmpty(),
            brand = brand?.name.orEmpty(),
            categoryPath = categories?.nodes?.firstOrNull()?.path.orEmpty(),
            pageCount = customField("Page Count").wholeNumber() ?: 0,
            author = customField("Author(s)").ifEmpty { AuthorParser.parse(summary) },
            startingLevel = customField("Starting Level"),
            releaseDate = PaizoDateParser.parseReleaseDay(customField("Release Date"))
        )
    }

    private fun customField(name: String): String =
        customFields?.nodes?.firstOrNull { it.name == name }?.value.orEmpty().trimmedBlanks()
}
