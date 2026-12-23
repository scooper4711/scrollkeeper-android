package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import io.github.scooper4711.tabletopkit.http.HttpClient
import io.github.scooper4711.tabletopkit.http.HttpMethod
import io.github.scooper4711.tabletopkit.http.HttpRequest
import io.github.scooper4711.tabletopkit.http.HttpResponse
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Reads product metadata from the public Paizo storefront. No sign-in is needed. */
class StorefrontClient(
    private val http: HttpClient,
    private val endpoints: PaizoEndpoints = PaizoEndpoints.standard
) {
    private val tokenLock = Mutex()
    private var token = ""

    /** Metadata for up to `BATCH_SIZE` SKUs. SKUs the storefront does not know are left out. */
    suspend fun fetchMetadata(skus: List<String>): List<ProductMetadata> {
        val current = storefrontToken()
        val response = sendQuery(skus, current)
        if (response.statusCode != UNAUTHORIZED) return decode(response, skus)
        return decode(sendQuery(skus, storefrontToken(refused = current)), skus)
    }

    private suspend fun sendQuery(skus: List<String>, token: String): HttpResponse {
        val body = buildJsonObject {
            put("query", makeQuery(skus.size))
            putJsonObject("variables") { skus.forEachIndexed { index, sku -> put("s$index", sku) } }
        }
        val request = HttpRequest(
            url = endpoints.storeURL("/graphql"),
            method = HttpMethod.Post,
            headers = mapOf("Content-Type" to "application/json", "Authorization" to "Bearer $token"),
            body = body.toString().toByteArray(Charsets.UTF_8)
        )
        return http.send(request)
    }

    private fun decode(response: HttpResponse, skus: List<String>): List<ProductMetadata> {
        val operation = "Loading product details"
        val answer = WireJson.decode(QueryAnswer.serializer(), response.validated(operation).text)
        val site = answer?.data?.site ?: throw PaizoError.UnexpectedResponse(operation)
        return skus.mapIndexedNotNull { index, sku ->
            site["p$index"]?.let { WireJson.decode(ProductNode.serializer(), it) }?.metadata(requestedSKU = sku)
        }
    }

    /** The anonymous token the storefront embeds in its home page, loaded once however many ask for it. */
    private suspend fun storefrontToken(refused: String = ""): String = tokenLock.withLock {
        if (token == refused) token = loadToken()
        token
    }

    private suspend fun loadToken(): String {
        val operation = "Opening the Paizo store"
        val page = http.send(HttpRequest(endpoints.storeURL("/"))).validated(operation)
        return tokenPattern.captures(page.text).lastOrNull() ?: throw PaizoError.UnexpectedResponse(operation)
    }

    @Serializable
    private class QueryAnswer(val data: SiteContainer? = null)

    @Serializable
    private class SiteContainer(val site: Map<String, JsonElement>)

    companion object {
        /** The storefront limits query complexity; ten products per request fits. */
        const val BATCH_SIZE = 10
        private const val UNAUTHORIZED = 401
        private const val COVER_WIDTH = 480

        /**
         * Descriptions are fetched whole. Some end in copyright notices, which Paizo's terms forbid removing, so they
         * must never be cut short. The longest known description is under 10,000 characters; the storefront requires
         * some limit to be given.
         */
        private const val DESCRIPTION_LIMIT = 1_000_000

        private val tokenPattern = TextPattern("graphql_token\\\\?\"\\s*:\\s*\\\\?\"([^\"\\\\]+)")
        private const val DETAILS_FRAGMENT =
            "fragment Details on Product { sku name path " +
                "plainTextDescription(characterLimit: $DESCRIPTION_LIMIT) " +
                "brand { name } defaultImage { url(width: $COVER_WIDTH) } " +
                "categories { edges { node { breadcrumbs(depth: 5) { edges { node { name } } } } } } " +
                "customFields(first: 30) { edges { node { name value } } } }"

        internal fun makeQuery(count: Int): String {
            val variables = (0 until count).joinToString(", ") { "\$s$it: String!" }
            val products = (0 until count).joinToString(" ") { "p$it: product(sku: \$s$it) { ...Details }" }
            return "query Products($variables) { site { $products } } $DETAILS_FRAGMENT"
        }
    }
}
