package io.github.scooper4711.scrollkeeper.library.stored

import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Asserts that two JSON texts have the same keys and values, numbers by value: 752751921 is 752751921.0. */
fun assertSameJson(expected: String, actual: String) =
    assertEquals(plain(Json.parseToJsonElement(expected)), plain(Json.parseToJsonElement(actual)))

private fun plain(element: JsonElement): Any = when (element) {
    is JsonObject -> element.mapValues { plain(it.value) }
    is JsonArray -> element.map(::plain)
    is JsonNull -> "null"
    is JsonPrimitive ->
        if (element.isString) "\"${element.content}\""
        else element.content.toBigDecimalOrNull()?.let(::normalized) ?: element.content
}

private fun normalized(number: BigDecimal): BigDecimal = number.stripTrailingZeros()
