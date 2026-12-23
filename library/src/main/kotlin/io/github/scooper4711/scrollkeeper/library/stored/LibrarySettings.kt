package io.github.scooper4711.scrollkeeper.library.stored

import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.models.StoredDate
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.query.SortDirection
import io.github.scooper4711.scrollkeeper.library.query.SortKey
import java.time.Instant
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** How the library is shown. `key` is how it is stored; one this version doesn't know is the covers. */
@Serializable(with = LibraryView.Stored::class)
enum class LibraryView(val key: String) {
    Covers("covers"),
    List("list");

    internal object Stored : KSerializer<LibraryView> {
        override val descriptor = PrimitiveSerialDescriptor("LibraryView", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: LibraryView) = encoder.encodeString(value.key)

        override fun deserialize(decoder: Decoder): LibraryView {
            val key = decoder.decodeString()
            return entries.firstOrNull { it.key == key } ?: Covers
        }
    }
}

/** What the app remembers between launches, `settings.json`. */
@Serializable
data class LibrarySettings(
    /** The keys of the stores whose library has been read to its end. As text, so a later version's store stays. */
    val completedFullSync: Set<String> = emptySet(),
    /** The `ProductMetadata.SCHEMA_VERSION` the stored metadata was fetched with; 0 before the first. */
    val metadataVersion: Int = 0,
    val view: LibraryView = LibraryView.Covers,
    @Serializable(with = StoredSort::class) val sort: LibrarySort = LibrarySort(),
    /** True once the user has read that removing the app removes the books. */
    val knowsBooksGoWithApp: Boolean = false,
    /**
     * When Paizo last refused the kept account; null while it hasn't. Until the user signs in anew, work that runs
     * without the user doesn't send that account again. Only the time: nothing of the account is kept beside it.
     */
    @Serializable(with = StoredDate::class) val signInRefused: Instant? = null
) {
    fun hasCompletedFullSync(source: LibrarySource): Boolean = source.key in completedFullSync

    fun withCompletedFullSync(source: LibrarySource): LibrarySettings =
        copy(completedFullSync = completedFullSync + source.key)

    fun withoutCompletedFullSync(source: LibrarySource): LibrarySettings =
        copy(completedFullSync = completedFullSync - source.key)
}

/** Stored as the keys of what it sorts by and the direction. With one this version doesn't know it is the default. */
internal object StoredSort : KSerializer<LibrarySort> {
    @Serializable
    private class Keys(val key: String, val direction: String)

    override val descriptor = Keys.serializer().descriptor

    override fun serialize(encoder: Encoder, value: LibrarySort) =
        encoder.encodeSerializableValue(Keys.serializer(), Keys(value.key.key, value.direction.key))

    override fun deserialize(decoder: Decoder): LibrarySort {
        val stored = decoder.decodeSerializableValue(Keys.serializer())
        val key = SortKey.entries.firstOrNull { it.key == stored.key }
        val direction = SortDirection.entries.firstOrNull { it.key == stored.direction }
        return if (key == null || direction == null) LibrarySort() else LibrarySort(key, direction)
    }
}
