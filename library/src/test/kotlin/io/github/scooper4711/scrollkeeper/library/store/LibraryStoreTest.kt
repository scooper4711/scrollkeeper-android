package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.Fixtures
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.paizo.FileCoverStore
import io.github.scooper4711.scrollkeeper.library.paizo.START
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.query.SortDirection
import io.github.scooper4711.scrollkeeper.library.query.SortKey
import io.github.scooper4711.scrollkeeper.library.stored.DownloadRecord
import io.github.scooper4711.scrollkeeper.library.stored.LibraryView
import io.github.scooper4711.tabletopkit.accounts.InMemoryCredentialStore
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** What the store reads when it starts, and the settings it keeps. No account here: nothing is asked of Paizo. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryStoreTest {
    @TempDir
    lateinit var temporary: File

    private val book = Fixtures.entitlement("Book PDF", sku = "PZO1E")
    private val map = Fixtures.entitlement("Map PDF", sku = "PZO2E", file = "map.pdf")

    private fun TestScope.harness() = StoreHarness(this, temporary, account = null)

    /** Started as work without the user starts it, which only reads. */
    private suspend fun TestScope.started(harness: StoreHarness, by: AskedBy = AskedBy.Background): LibraryStore {
        val store = harness.makeStore()
        store.start(by)
        advanceUntilIdle()
        return store
    }

    @Test
    fun `a store that hasn't started shows nothing`() = runTest {
        val state = harness().makeStore().state.value
        assertEquals(LibraryState(), state)
        assertFalse(state.isLoaded || state.isSignedIn || state.artwork.isRunning)
    }

    @Test
    fun `the stored library is shown, and work that starts without the user asks Paizo nothing`() = runTest {
        val harness = harness()
        harness.stored().saveEntitlements(listOf(book, map))
        harness.stored().saveMetadata(mapOf("PZO1E" to Fixtures.metadata("PZO1E")))
        harness.stored().saveTags(mapOf("PZO2E" to listOf("Played")))

        val state = started(harness).state.value

        assertTrue(state.isLoaded)
        assertEquals(listOf("Book", "Map"), state.titles.map { it.title })
        assertEquals("Product PZO1E", state.title("PZO1E")?.metadata?.name)
        assertEquals(listOf("Played"), state.title("PZO2E")?.tags)
        assertEquals(AccountState.SignedOut, state.account)
        assertEquals(emptyList(), harness.paizo.requestLines)
    }

    @Test
    fun `when the user opens the app, titles without details are described, once there is an account`() = runTest {
        val harness = harness()
        harness.stored().saveEntitlements(listOf(book.copy(providedBySKU = "PZO1E")))
        harness.stored().updateSettings { it.withCompletedFullSync(LibrarySource.Paizo) }
        harness.makeSyncedStore()
        assertEquals(emptyList(), harness.paizo.requests)

        harness.credentials = InMemoryCredentialStore(FakePaizo.ACCOUNT)
        val store = harness.makeSyncedStore()

        assertEquals("Pathfinder Adventure PDF", store.state.value.title("PZO1E")?.metadata?.name)
        assertEquals(setOf("PZO1E"), store.state.value.covers)
        assertEquals(0, harness.paizo.count("customer-library"))
    }

    @Test
    fun `books and covers on this device show in the state`() = runTest {
        val harness = harness()
        harness.stored().saveEntitlements(listOf(book, map))
        val file = File(harness.books, "Book/Book PDF.pdf").apply { parentFile.mkdirs() }
        file.writeText("%PDF")
        harness.stored().updateDownloads { it.with(book.packageID, DownloadRecord("Book/Book PDF.pdf", START, false)) }
        FileCoverStore(File(harness.data, "Covers")).store(byteArrayOf(1), "PZO2E")

        val state = started(harness).state.value

        assertEquals(mapOf(book.packageID to BookOnDevice(listOf(file))), state.books)
        assertEquals(setOf("PZO2E"), state.covers)
        assertEquals(File(harness.data, "Covers/PZO2E.jpg"), harness.makeStore().coverFile("PZO2E"))
    }

    @Test
    fun `a book Paizo has updated since shows as out of date`() = runTest {
        val harness = harness()
        harness.stored().saveEntitlements(listOf(book.copy(dateUpdated = START.plusSeconds(60))))
        File(harness.books, "Book.pdf").apply { parentFile.mkdirs() }.writeText("%PDF")
        harness.stored().updateDownloads { it.with(book.packageID, DownloadRecord("Book.pdf", START, false)) }

        assertEquals(true, started(harness).state.value.books[book.packageID]?.isOutdated)
    }

    @Test
    fun `the view, the order and what the user has read are kept between launches`() = runTest {
        val harness = harness()
        val store = started(harness)
        val byPages = LibrarySort(SortKey.Pages, SortDirection.Descending)

        store.show(LibraryView.List)
        store.sortBy(byPages)
        store.acknowledgeBooksGoWithApp()
        store.awaitIdle()

        val shown = store.state.value
        assertEquals(listOf(LibraryView.List, byPages, true), listOf(shown.view, shown.sort, shown.knowsBooksGoWithApp))
        val relaunched = started(harness).state.value
        assertEquals(shown.copy(titles = relaunched.titles), relaunched)
    }

    @Test
    fun `a closed store does nothing more`() = runTest {
        val harness = harness()
        val store = started(harness)

        store.close()
        store.show(LibraryView.List)
        advanceUntilIdle()

        assertEquals(LibraryView.Covers, store.state.value.view)
        assertEquals(LibraryView.Covers, harness.stored().loadSettings().view)
    }
}
