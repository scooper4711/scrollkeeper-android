package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoPages
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/**
 * A refresh that is cut off after its first page keeps that page. The next refresh would find nothing new there and
 * stop, so it lists the whole library instead (scrollkeeper#177). Ported from the Swift's `CutOffRefreshTests`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CutOffRefreshTest {
    @TempDir
    lateinit var temporary: File

    /** Four new titles, which fill two pages. */
    private val bundle = (1..4).map { PaizoPages.record("new$it", "Pathfinder Bounty #$it PDF", "PZO1${it}E") }

    private fun StoreHarness.isKnownToTheEnd() = stored().loadSettings().hasCompletedFullSync(LibrarySource.Paizo)

    /** The library page's address, as the made-up Paizo matches it. */
    private fun page(number: Int) = "https://app.paizo.com/customer-library?token=${FakePaizo.TOKEN}&page=$number"

    /** A synced store whose refresh got the first page of the bundle, and a server error for the second. */
    private suspend fun TestScope.storeWithACutOffRefresh(harness: StoreHarness): LibraryStore {
        val store = harness.makeSyncedStore()
        assertTrue(harness.isKnownToTheEnd())
        harness.paizo.installLibrary(bundle + StoreHarness.records)
        harness.paizo.on(page(2), "", 500)
        store.checkForNewTitles()
        advanceUntilIdle()
        return store
    }

    private fun StoreHarness.restoreSecondPage() =
        paizo.on(page(2), PaizoPages.libraryPageHTML(bundle.drop(2), 7))

    @Test
    fun `the next refresh finds the rest`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = storeWithACutOffRefresh(harness)
        assertEquals(4, store.state.value.titles.size)
        assertTrue(store.state.value.sync.failure.isNotEmpty())

        harness.restoreSecondPage()
        store.checkForNewTitles()
        advanceUntilIdle()

        assertEquals(6, store.state.value.titles.size)
        assertEquals("", store.state.value.sync.failure)
        assertTrue(harness.isKnownToTheEnd())
    }

    @Test
    fun `the next launch finds the rest`() = runTest {
        val harness = StoreHarness(this, temporary)
        storeWithACutOffRefresh(harness)

        harness.restoreSecondPage()
        val relaunched = harness.makeSyncedStore()

        assertEquals(6, relaunched.state.value.titles.size)
        assertTrue(harness.isKnownToTheEnd())
    }

    /** Android can end the app in the middle of a refresh, when no code runs at its end. */
    @Test
    fun `the gap is stored while the refresh still runs, before any of its titles`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        harness.paizo.installLibrary(bundle + StoreHarness.records)
        harness.paizo.on(page(2)) { CompletableDeferred<Nothing>().await() }

        store.checkForNewTitles()
        advanceUntilIdle()

        assertTrue(store.state.value.sync.isRunning)
        assertEquals(4, store.state.value.titles.size)
        assertFalse(harness.isKnownToTheEnd())
        assertEquals(3, harness.stored().load().entitlements.size)

        // The app ends here. The next launch lists everything.
        harness.restoreSecondPage()
        assertEquals(6, harness.makeSyncedStore().state.value.titles.size)
        assertTrue(harness.isKnownToTheEnd())
    }

    @Test
    fun `a refresh that finds nothing before it fails leaves no gap`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        harness.paizo.on(page(1), "", 500)

        store.checkForNewTitles()
        advanceUntilIdle()

        assertTrue(store.state.value.sync.failure.isNotEmpty())
        assertTrue(harness.isKnownToTheEnd())
    }

    @Test
    fun `a refresh that runs to its end is not followed by a full sync`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        harness.paizo.installLibrary(bundle + StoreHarness.records)
        store.checkForNewTitles()
        advanceUntilIdle()
        assertEquals(6, store.state.value.titles.size)
        assertTrue(harness.isKnownToTheEnd())

        val asked = harness.paizo.count("customer-library")
        store.checkForNewTitles()
        advanceUntilIdle()

        assertEquals(asked + 1, harness.paizo.count("customer-library"))
    }
}
