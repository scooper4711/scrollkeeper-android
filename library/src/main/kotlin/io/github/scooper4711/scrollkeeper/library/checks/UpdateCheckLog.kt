package io.github.scooper4711.scrollkeeper.library.checks

import io.github.scooper4711.scrollkeeper.library.models.StoredDate
import java.time.Instant
import kotlinx.serialization.Serializable

/** When each edition was last checked for an update. Stored as the Apple app stores it. */
@Serializable
data class UpdateCheckLog(
    /** The time of the last single lookup, by package identifier. */
    val lastChecked: Map<String, @Serializable(with = StoredDate::class) Instant> = emptyMap(),
    /** When the whole library was last listed, which checks every edition at once. */
    @Serializable(with = StoredDate::class) val lastListing: Instant? = null
) {
    /** The most recent check of any kind, or null when there has been none. */
    val latest: Instant?
        get() = (lastChecked.values + listOfNotNull(lastListing)).maxOrNull()

    /** When the edition was last checked, by a lookup or by a listing; null when never. */
    internal fun lastCheck(packageID: String): Instant? =
        listOfNotNull(lastChecked[packageID], lastListing).maxOrNull()

    internal fun lookupCount(since: Instant): Int = lastChecked.values.count { it > since }
}
