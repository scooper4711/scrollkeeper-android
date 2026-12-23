package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.models.LibraryPage
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The library page came, but without the list of titles. */
class PayloadError : Exception("Reading the library page failed: Paizo's page did not contain a list of titles.")

/**
 * Extracts the library listing from the HTML of Paizo's library page.
 *
 * The page embeds its data as React Server Component chunks: `self.__next_f.push([1,"..."])`. Joined together they
 * form newline-separated rows, one of which carries the listing.
 */
class FlightPayloadParser {
    fun parsePage(html: String): LibraryPage =
        payload(html).splitToSequence('\n').firstNotNullOfOrNull(::decodePage) ?: throw PayloadError()

    @Serializable
    private class PageProperties(
        val entitlements: List<JsonElement>,
        val count: Int? = null,
        val tokenExpired: Boolean? = null
    )

    /**
     * The chunks joined into one text. The string literals are joined before they are decoded, so an escape sequence
     * that Paizo's server split across two chunks is whole again.
     *
     * The literals are found by scanning, not with a regular expression: one chunk can hold hundreds of kilobytes,
     * which is more than the regular expression engine will backtrack over.
     */
    private fun payload(html: String): String {
        val literal = StringBuilder("\"")
        var marker = html.indexOf(CHUNK_MARKER)
        while (marker >= 0) {
            val start = marker + CHUNK_MARKER.length
            val end = endOfStringLiteral(html, start)
            if (end < 0) break
            literal.append(html, start, end)
            marker = html.indexOf(CHUNK_MARKER, end)
        }
        return WireJson.decode(String.serializer(), literal.append('"').toString()).orEmpty()
    }

    /** The index of the unescaped quote that closes the string literal starting at `start`, or -1. */
    private fun endOfStringLiteral(html: String, start: Int): Int {
        var index = start
        while (index < html.length) {
            when (html[index]) {
                '"' -> return index
                '\\' -> index += 2
                else -> index += 1
            }
        }
        return -1
    }

    private fun decodePage(row: String): LibraryPage? {
        if (':' !in row || "\"entitlements\"" !in row) return null
        val element = WireJson.decode(JsonElement.serializer(), row.substringAfter(':')) as? JsonArray
        val properties = element?.lastOrNull() as? JsonObject ?: return null
        val page = WireJson.decode(PageProperties.serializer(), properties) ?: return null
        val entitlements = page.entitlements.mapNotNull {
            WireJson.decode(EntitlementRecord.serializer(), it)?.toEntitlement()
        }
        return LibraryPage(entitlements, page.count ?: entitlements.size, page.tokenExpired ?: false)
    }

    private companion object {
        /** What every chunk starts with, up to and including the opening quote of its string literal. */
        const val CHUNK_MARKER = "self.__next_f.push([1,\""
    }
}
