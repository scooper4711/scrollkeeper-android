package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import java.net.URI
import java.net.URISyntaxException

/** Where Paizo's store and library app live. */
data class PaizoEndpoints(
    val store: String,
    val app: String,
    /** Identifies the library app when asking the store for a customer token. */
    val appID: String
) {
    /** The store's library page publishes the app address and id; use them when present. */
    fun applying(libraryPageHTML: String): PaizoEndpoints = copy(
        app = appURLPattern.captures(libraryPageHTML).lastOrNull()?.takeIf(::isWebAddress) ?: app,
        appID = appIDPattern.captures(libraryPageHTML).lastOrNull() ?: appID
    )

    internal fun storeURL(path: String, vararg query: Pair<String, String>): String = url(store, path, query)

    internal fun appURL(path: String, vararg query: Pair<String, String>): String = url(app, path, query)

    /** `path` is plain text: whatever an address can't hold as it is gets encoded. */
    private fun url(base: String, path: String, query: Array<out Pair<String, String>>): String {
        val site = URI(base)
        val address = URI(site.scheme, site.authority, path, null, null).toASCIIString()
        val fields = query.joinToString("&") { (name, value) -> "$name=${PercentEncoding.encode(value)}" }
        return if (fields.isEmpty()) address else "$address?$fields"
    }

    companion object {
        val standard = PaizoEndpoints(
            store = "https://store.paizo.com",
            app = "https://app.paizo.com",
            appID = "rpb6179oxtn7up8olq2q0d8kt0iamgc"
        )

        private val appURLPattern = TextPattern("const\\s+appUrl\\s*=\\s*\"(https://[^\"]+)\"")
        private val appIDPattern = TextPattern("const\\s+appId\\s*=\\s*\"([A-Za-z0-9]+)\"")

        private fun isWebAddress(address: String): Boolean = try {
            URI(address).host != null
        } catch (_: URISyntaxException) {
            false
        }
    }
}
