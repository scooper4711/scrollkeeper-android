package io.github.scooper4711.scrollkeeper.library.paizo

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** Paizo's JSON, of which only the fields the app needs are read. */
internal object WireJson {
    private val format = Json { ignoreUnknownKeys = true }

    /**
     * The value in `text`, or null when it isn't one. The library's exception goes no further: its message quotes the
     * text, which can hold a token.
     */
    fun <T> decode(type: DeserializationStrategy<T>, text: String): T? = readable {
        format.decodeFromString(type, text)
    }

    fun <T> decode(type: DeserializationStrategy<T>, element: JsonElement): T? = readable {
        format.decodeFromJsonElement(type, element)
    }

    private fun <T> readable(read: () -> T): T? = try {
        read()
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

/** A string that Paizo sometimes sends as a number. Anything else is an empty one. */
@Serializable(with = FlexibleString.Wire::class)
internal class FlexibleString(val value: String) {
    object Wire : KSerializer<FlexibleString> {
        override val descriptor = PrimitiveSerialDescriptor("FlexibleString", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: FlexibleString) = encoder.encodeString(value.value)

        override fun deserialize(decoder: Decoder): FlexibleString {
            val element = (decoder as JsonDecoder).decodeJsonElement()
            return FlexibleString((element as? JsonPrimitive)?.let(::textOf).orEmpty())
        }

        private fun textOf(primitive: JsonPrimitive): String =
            if (primitive.isString) primitive.content else wholeNumber(primitive.content)

        private fun wholeNumber(text: String): String {
            text.toLongOrNull()?.let { return it.toString() }
            val whole = text.toDoubleOrNull()?.takeIf { it % 1.0 == 0.0 } ?: return ""
            return whole.toLong().toString()
        }
    }
}
