package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.scrollkeeper.library.paizo.MetadataRequest
import io.github.scooper4711.scrollkeeper.library.paizo.MetadataSynchronizer
import io.github.scooper4711.scrollkeeper.library.paizo.StorefrontClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Asks the storefront what it knows about the titles, and fetches their covers, a batch at a time behind the sync.
 *
 * The storefront is asked about every SKU it is given, so it is never given a built-in title's, which only the app
 * knows, or another store's key.
 */
internal class Artwork(private val core: StoreCore) {
    private val synchronizer = MetadataSynchronizer(
        StorefrontClient(core.environment.http), core.environment.http, core.covers
    )
    private val waiting = ArrayDeque<String>()
    private val asked = mutableSetOf<String>()

    /** The SKUs whose details an older version fetched, with fewer fields. They stay until the new ones arrive. */
    private val outdated = mutableSetOf<String>()
    private var job: Job? = null
    private var coverJob: Job? = null
    private var hasTriedBuiltInCovers = false

    /**
     * Details fetched by a version that knew fewer fields are asked for again. Unlike the Apple app this keeps them
     * meanwhile: a title pulled from sale has no others, and neither has any title while the storefront is down.
     */
    fun noteOlderVersion() {
        if (core.settings.metadataVersion == ProductMetadata.SCHEMA_VERSION) return
        outdated += core.current.titles.map { it.sku }.filter { it in core.snapshot.metadata && isStorefronts(it) }
        keepVersionWhenCurrent()
    }

    /** Queues storefront lookups for titles that have no metadata or whose cover is missing. */
    fun enqueueMissing() {
        val missing = core.current.titles.map { it.sku }.toSet()
            .filter { it.isNotEmpty() && it !in asked && needsMetadata(it) }
        if (missing.isEmpty()) return
        asked += missing
        waiting += missing.sorted()
        core.show { it.copy(artwork = it.artwork.copy(total = it.artwork.total + missing.size)) }
        if (job?.isActive != true) job = core.scope.launch { drain() }
    }

    /**
     * Downloads the covers of the built-in titles that have none stored: each shows the cover of the book it
     * supplements, which the storefront doesn't give it. Once per launch, and only once the library lists them: a
     * failed download leaves the placeholder until the next launch.
     */
    fun downloadMissingBuiltInCovers() {
        val shown = core.current.titles.map { it.sku }.toSet()
        val missing = core.environment.builtInTitles.map { it.metadata }
            .filter { it.sku in shown && it.coverURL.isNotEmpty() && !core.covers.hasCover(it.sku) }
        if (missing.isEmpty() || hasTriedBuiltInCovers) return
        hasTriedBuiltInCovers = true
        coverJob = core.scope.launch {
            missing.forEach { synchronizer.downloadCover(it) }
            core.refreshShelf()
        }
    }

    fun cancel() {
        job?.cancel()
        coverJob?.cancel()
    }

    suspend fun join() {
        job?.join()
        coverJob?.join()
    }

    /** Drops what still waits to be asked, as when the account signs out. Signed in again, it is asked anew. */
    fun rest() {
        waiting.clear()
        asked.clear()
        core.show { it.copy(artwork = ArtworkProgress()) }
    }

    /** Forgets all of it, as when another account signs in: its titles are described afresh. */
    fun forget() {
        rest()
        outdated.clear()
        hasTriedBuiltInCovers = false
    }

    private fun needsMetadata(sku: String): Boolean {
        if (!isStorefronts(sku)) return false
        val known = core.snapshot.metadata[sku] ?: return true
        return sku in outdated || (known.coverURL.isNotEmpty() && !core.covers.hasCover(sku))
    }

    /** False for a key the Paizo storefront can't know: a built-in title's, or one only another store has. */
    private fun isStorefronts(sku: String): Boolean =
        !BuiltInTitles.containsSKU(sku) && otherStoresPrefixes.none(sku::startsWith)

    private suspend fun drain() {
        var batchesSinceSave = 0
        try {
            while (waiting.isNotEmpty()) {
                val batch = List(minOf(StorefrontClient.BATCH_SIZE, waiting.size)) { waiting.removeFirst() }
                keep(synchronizer.fetch(requests(batch)))
                core.show { it.copy(artwork = it.artwork.copy(done = it.artwork.done + batch.size)) }
                core.rebuildTitles()
                batchesSinceSave += 1
                if (batchesSinceSave >= BATCHES_PER_SAVE) {
                    batchesSinceSave = 0
                    core.saveMetadata()
                }
            }
        } finally {
            core.saveMetadata()
            core.show { it.copy(artwork = ArtworkProgress()) }
            keepVersionWhenCurrent()
        }
    }

    /**
     * Takes over what the storefront said. A title it no longer knows, because it was pulled from sale, keeps its
     * earlier details. When the storefront couldn't be reached there is nothing in `found`, and nothing is replaced.
     */
    private fun keep(found: List<ProductMetadata>) {
        val known = core.snapshot.metadata
        val fresh = found.filterNot { it.isEmpty && known[it.sku]?.isEmpty == false }
        core.snapshot = core.snapshot.copy(metadata = known + fresh.associateBy { it.sku })
        outdated -= found.map { it.sku }.toSet()
    }

    private fun requests(skus: List<String>): List<MetadataRequest> {
        val fallbacks = core.current.titles.associate { it.sku to it.fallbackImageURL }
        return skus.map { MetadataRequest(it, fallbacks[it].orEmpty()) }
    }

    /** The stored details count as this version's once none of an older one's is left to ask about. */
    private fun keepVersionWhenCurrent() {
        if (outdated.isNotEmpty() || core.settings.metadataVersion == ProductMetadata.SCHEMA_VERSION) return
        core.changeSettings { it.copy(metadataVersion = ProductMetadata.SCHEMA_VERSION) }
    }

    private companion object {
        const val BATCHES_PER_SAVE = 20

        /** DriveThruRPG's and MyMiniFactory's keys in the Apple app, which Paizo's storefront isn't asked about. */
        val otherStoresPrefixes = listOf("dtrpg-", "mmf-")
    }
}
