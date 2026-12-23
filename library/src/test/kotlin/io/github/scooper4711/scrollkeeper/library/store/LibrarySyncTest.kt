package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoPages
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** Ported from the Swift's `LibraryStoreSyncTests`. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibrarySyncTest {
    @TempDir
    lateinit var temporary: File

    private val lookups = FakePaizo.GRAPHQL

    private fun TestScope.harness() = StoreHarness(this, temporary)

    private fun StoreHarness.isKnownToTheEnd() = stored().loadSettings().hasCompletedFullSync(LibrarySource.Paizo)

    @Test
    fun `the first launch with an account syncs catalog, artwork and summaries`() = runTest {
        val state = harness().makeSyncedStore().state.value

        assertEquals(AccountState.SignedIn("gamer@example.com"), state.account)
        assertEquals(listOf("Pathfinder Adventure", "Pathfinder Flip-Mat: Carnival"), state.titles.map { it.title })
        assertEquals(SyncProgress(fetched = 3, total = 3), state.sync)
        assertFalse(state.artwork.isRunning)

        val adventure = assertNotNull(state.title("PZO1E"))
        assertEquals(listOf("Single File", "File per Chapter"), adventure.editions.map { it.label })
        assertEquals(64, adventure.metadata.pageCount)
        assertEquals(3..5, adventure.classification.levelRange)
        assertEquals(setOf("PZO1E"), state.covers)
        assertEquals(true, state.title("PZO2E")?.metadata?.isEmpty)
    }

    @Test
    fun `the catalog is loaded from disk without contacting Paizo`() = runTest {
        val harness = harness()
        harness.makeSyncedStore()
        val requestsBefore = harness.paizo.requests.size

        val relaunched = harness.makeSyncedStore().state.value

        assertEquals(2, relaunched.titles.size)
        assertEquals("Pathfinder Adventure PDF", relaunched.title("PZO1E")?.metadata?.name)
        assertEquals(requestsBefore, harness.paizo.requests.size)
    }

    @Test
    fun `metadata from an older version is fetched again, but covers are kept`() = runTest {
        val harness = harness()
        harness.makeSyncedStore()
        val asked = harness.paizo.count(lookups)
        harness.stored().updateSettings { it.copy(metadataVersion = ProductMetadata.SCHEMA_VERSION - 1) }

        val relaunched = harness.makeSyncedStore().state.value

        assertEquals(asked + 1, harness.paizo.count(lookups))
        assertEquals(1, harness.paizo.count("https://cdn.example/PZO1E.jpg"))
        assertEquals(64, relaunched.title("PZO1E")?.metadata?.pageCount)
        assertEquals(ProductMetadata.SCHEMA_VERSION, harness.stored().loadSettings().metadataVersion)
    }

    @Test
    fun `an older version's details stay while the storefront is down, and are asked for at the next launch`() =
        runTest {
            val harness = harness()
            harness.makeSyncedStore()
            harness.stored().updateSettings { it.copy(metadataVersion = ProductMetadata.SCHEMA_VERSION - 1) }
            harness.paizo.on(lookups, "", 500)

            val refused = harness.makeSyncedStore().state.value

            assertEquals(64, refused.title("PZO1E")?.metadata?.pageCount)
            assertEquals(64, harness.stored().load().metadata["PZO1E"]?.pageCount)
            assertEquals(ProductMetadata.SCHEMA_VERSION - 1, harness.stored().loadSettings().metadataVersion)

            harness.paizo.installStorefront(emptyMap())
            val pulled = harness.makeSyncedStore().state.value

            assertEquals(64, pulled.title("PZO1E")?.metadata?.pageCount, "a title pulled from sale keeps its details")
            assertEquals(ProductMetadata.SCHEMA_VERSION, harness.stored().loadSettings().metadataVersion)
        }

    @Test
    fun `without an account nothing is fetched`() = runTest {
        val signedOut = StoreHarness(this, temporary, account = null)
        signedOut.builtInTitles = BuiltInTitles.all
        val store = signedOut.makeSyncedStore()

        store.checkForNewTitles()
        store.loadLibrary()
        advanceUntilIdle()

        assertEquals(AccountState.SignedOut, store.state.value.account)
        assertTrue(store.state.value.titles.isEmpty())
        assertEquals(emptyList(), signedOut.paizo.requests)
    }

    @Test
    fun `a refresh adds only new entitlements`() = runTest {
        val harness = harness()
        val store = harness.makeSyncedStore()
        val newest = PaizoPages.record("new", "Pathfinder Bounty #1: The Whitefang Wyrm", "PZO3E")
        harness.paizo.installLibrary(listOf(newest) + StoreHarness.records)

        store.checkForNewTitles()
        advanceUntilIdle()

        val state = store.state.value
        assertEquals(3, state.titles.size)
        assertEquals(ProductLine.Bounty, state.title("PZO3E")?.classification?.productLine)
        val refreshed = SyncProgress(fetched = 4, total = 4, isRefresh = true, pagesChecked = 2, newDownloads = 1)
        assertEquals(refreshed, state.sync)
    }

    @Test
    fun `a full sync drops entitlements Paizo no longer lists`() = runTest {
        val harness = harness()
        val store = harness.makeSyncedStore()
        harness.paizo.installLibrary(StoreHarness.records.take(2))

        store.loadLibrary()
        advanceUntilIdle()

        assertEquals(listOf("PZO1E"), store.state.value.titles.map { it.id })
        assertEquals(listOf("ap-single", "ap-chapters"), harness.stored().load().entitlements.map { it.packageID })
    }

    @Test
    fun `a failed sync says why and keeps what it had`() = runTest {
        val harness = harness()
        val store = harness.makeSyncedStore()
        harness.paizo.on("https://app.paizo.com/customer-library", "", 502)

        store.loadLibrary()
        store.loadLibrary()
        advanceUntilIdle()

        val sync = store.state.value.sync
        assertEquals(
            "Loading library page 1 failed: Paizo's website is not working right now (status 502). Try again later.",
            sync.failure
        )
        assertFalse(sync.isRunning)
        assertEquals(2, store.state.value.titles.size)
        assertEquals(3, harness.stored().load().entitlements.size)
    }

    @Test
    fun `a failure that isn't the app's own is told without its message`() = runTest {
        val harness = harness()
        val store = harness.makeSyncedStore()
        harness.paizo.on("https://app.paizo.com/customer-library") {
            throw IllegalStateException("unexpected answer from https://alpha.example.org/?token=hush")
        }

        store.loadLibrary()
        store.awaitIdle()

        assertEquals("Loading your library failed.", store.state.value.sync.failure)
        assertEquals(2, store.state.value.titles.size)
    }

    @Test
    fun `an interrupted first sync is started again at the next launch`() = runTest {
        val harness = harness()
        var isRepaired = false
        val secondPage = PaizoPages.libraryPageHTML(listOf(StoreHarness.records[2]), 3)
        harness.paizo.on("customer-library?token=${FakePaizo.TOKEN}&page=2") {
            FakePaizo.answer(it, secondPage, if (isRepaired) 200 else 500)
        }
        val interrupted = harness.makeSyncedStore().state.value
        assertEquals(1, interrupted.titles.size)
        assertTrue(interrupted.sync.failure.isNotEmpty())
        assertFalse(harness.isKnownToTheEnd())

        isRepaired = true
        val relaunched = harness.makeSyncedStore().state.value

        assertEquals(2, relaunched.titles.size)
        assertEquals("", relaunched.sync.failure)
        assertTrue(harness.isKnownToTheEnd())
    }

    @Test
    fun `a stopped sync ends quietly and keeps what it had`() = runTest {
        val harness = harness()
        val store = harness.makeSyncedStore()

        store.loadLibrary()
        store.stopLoading()
        advanceUntilIdle()

        assertEquals(SyncProgress(total = 3), store.state.value.sync)
        assertEquals(2, store.state.value.titles.size)
        assertTrue(harness.isKnownToTheEnd())
    }

    @Test
    fun `an unreachable storefront leaves the titles without metadata`() = runTest {
        val harness = harness()
        harness.paizo.on(lookups, "", 500)
        val state = harness.makeSyncedStore().state.value

        assertEquals(2, state.titles.size)
        assertEquals(true, state.title("PZO1E")?.metadata?.isEmpty)
        assertEquals(ArtworkProgress(), state.artwork)
    }

    @Test
    fun `a title only another store knows is never asked of Paizo's storefront`() = runTest {
        val records = listOf("dtrpg-900001", "mmf-12", "PZO5E").map { PaizoPages.record("p-$it", "Book $it PDF", it) }
        val harness = StoreHarness(this, temporary, records = records)

        val state = harness.makeSyncedStore().state.value

        assertEquals(3, state.titles.size)
        val asked = harness.paizo.requests.filter { FakePaizo.line(it) == lookups }.map(FakePaizo::bodyOf)
        assertEquals(1, asked.size)
        assertTrue("PZO5E" in asked.single())
        assertFalse(asked.single().contains("dtrpg-") || asked.single().contains("mmf-"))
    }
}
