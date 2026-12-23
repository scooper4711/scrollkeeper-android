package io.github.scooper4711.scrollkeeper.library.paizo

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** `values` as JSON: maps, lists, text, numbers, truth values and null. */
fun json(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is Map<*, *> -> JsonObject(value.entries.associate { "${it.key}" to json(it.value) })
    is List<*> -> JsonArray(value.map(::json))
    is Number -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    else -> JsonPrimitive("$value")
}

/** Raw records and pages in Paizo's wire format. None of it is real account data. */
object PaizoPages {
    /** A raw entitlement in Paizo's wire format. */
    fun record(id: String, name: String, sku: String = "PZO1000E", file: String = "book.pdf"): Map<String, Any?> =
        mapOf(
            "DigitalPackageID" to id,
            "PackageDisplayName" to name,
            "CustomerID" to "1001",
            "ProvidedByProductSku" to sku,
            "DateEntitlementGranted" to "2024-11-08 09:45:21",
            "DigitalPackage" to mapOf(
                "File" to file,
                "Filepath" to "https://bucket.example/$file",
                "DisplayName" to name,
                "DigitalAssets" to listOf("asset-1"),
                "Products" to listOf(mapOf("sku" to sku))
            )
        )

    /** Library page HTML carrying the given records, split over two chunks like the real page. */
    fun libraryPageHTML(records: List<Any?>, count: Int, tokenExpired: Boolean = false): String {
        val row = row(mapOf("entitlements" to records, "count" to count, "tokenExpired" to tokenExpired))
        val payload = "1:HL[\"/_next/static/css/app.css\",\"style\"]\n$row"
        val scripts = payload.chunked(payload.length / 2 + 1).joinToString("") { chunk("${json(it)}") }
        return "<!DOCTYPE html><html><body>$scripts</body></html>"
    }

    /** The payload's row that carries the listing. */
    fun row(properties: Map<String, Any?>): String = "4:${json(listOf("$", "\$Lb", null, properties))}\n"

    /** A chunk of the page; `literal` is its string with the quotes. */
    fun chunk(literal: String): String = "<script>self.__next_f.push([1,$literal])</script>"
}
