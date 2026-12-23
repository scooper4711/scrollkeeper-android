package io.github.scooper4711.scrollkeeper.library.models

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** A store whose library the app keeps. Every entitlement comes from exactly one. `key` is how it is stored. */
@Serializable(with = LibrarySource.Stored::class)
enum class LibrarySource(val key: String, val label: String) {
    Paizo("paizo", "Paizo"),
    DriveThruRPG("driveThruRPG", "DriveThruRPG");

    /** Takes an unknown store, written by a newer version, as Paizo's, as the Apple app does. */
    internal object Stored : KSerializer<LibrarySource> {
        override val descriptor = PrimitiveSerialDescriptor("LibrarySource", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: LibrarySource) = encoder.encodeString(value.key)

        override fun deserialize(decoder: Decoder): LibrarySource {
            val key = decoder.decodeString()
            return entries.firstOrNull { it.key == key } ?: Paizo
        }
    }
}
