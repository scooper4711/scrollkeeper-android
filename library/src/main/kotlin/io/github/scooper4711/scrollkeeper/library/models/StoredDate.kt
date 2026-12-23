package io.github.scooper4711.scrollkeeper.library.models

import java.time.Instant
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.math.floor

/** A date as the Apple app stores it: the seconds since the start of 2001, UTC, as a number. */
internal object StoredDate : KSerializer<Instant> {
    private const val START_OF_2001 = 978_307_200L
    private const val NANOS = 1_000_000_000.0

    override val descriptor = PrimitiveSerialDescriptor("StoredDate", PrimitiveKind.DOUBLE)

    override fun serialize(encoder: Encoder, value: Instant) =
        encoder.encodeDouble(value.epochSecond - START_OF_2001 + value.nano / NANOS)

    override fun deserialize(decoder: Decoder): Instant {
        val seconds = decoder.decodeDouble()
        val whole = floor(seconds)
        return Instant.ofEpochSecond(START_OF_2001 + whole.toLong(), ((seconds - whole) * NANOS).toLong())
    }
}
