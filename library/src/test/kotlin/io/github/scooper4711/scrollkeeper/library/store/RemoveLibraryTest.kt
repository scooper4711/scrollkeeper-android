package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.stored.DownloadRecord
import io.github.scooper4711.scrollkeeper.library.stored.UserDataFile
import java.io.File
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** Remove Library from This Device: what goes, and that the rest goes only when it is chosen (scrollkeeper#185). */
class RemoveLibraryTest {
    @TempDir
    lateinit var temporary: File

    private fun StoreHarness.dataFiles(): Set<String> =
        data.walkTopDown().filter { it.isFile }.map { it.relativeTo(data).path }.toSet() - "settings.json"

    private val StoreHarness.book: File
        get() = File(books, "Carnival/Map.pdf")

    private suspend fun TestScope.libraryWithBook(harness: StoreHarness): LibraryStore {
        harness.stored().saveTags(mapOf("PZO1E" to listOf("Favorite")))
        val store = harness.makeSyncedStore()
        harness.book.apply { parentFile.mkdirs() }.writeText("map")
        harness.environment.repository.updateDownloads {
            it.with("map", DownloadRecord("Carnival/Map.pdf", Instant.EPOCH, archive = false))
        }
        testScheduler.advanceUntilIdle()
        return store
    }

    @Test
    fun `the account, the list and the covers go, and the tags and the books stay`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = libraryWithBook(harness)

        assertEquals(AccountOutcome.Done, store.removeLibrary(AlsoRemoved()))
        store.awaitIdle()

        val state = store.state.value
        assertEquals(AccountState.SignedOut, state.account)
        assertTrue(state.titles.isEmpty() && state.covers.isEmpty())
        assertNull(harness.credentials.load())
        assertEquals(setOf("userdata.json", "downloads.json"), harness.dataFiles())
        assertTrue(harness.book.exists())

        store.signIn(FakePaizo.EMAIL, FakePaizo.PASSWORD)
        store.awaitIdle()
        assertEquals(listOf("Favorite"), store.state.value.title("PZO1E")?.tags)
        assertEquals(setOf("map"), store.state.value.books.keys, "the same account finds its book again")
        assertEquals(FormerFiles(), store.state.value.former)
    }

    @Test
    fun `another account is offered the books that were left`() = runTest {
        val harness = StoreHarness(this, temporary).also { TwoCustomers(it.paizo) }
        val store = libraryWithBook(harness)
        store.removeLibrary(AlsoRemoved())

        store.signIn(TwoCustomers.second.email, TwoCustomers.second.password)
        store.awaitIdle()

        assertEquals(1, store.state.value.former.count)
        assertTrue(harness.book.exists())
    }

    @Test
    fun `the tags go when they are chosen, those that couldn't be read too`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.data.mkdirs()
        File(harness.data, "userdata.json").writeText("{")
        val store = harness.makeSyncedStore()
        store.startOver()
        store.addTag("Mine", "PZO1E")
        store.chooseGame(GameSystem.starfinder2, "PZO1E")
        store.awaitIdle()
        assertTrue("userdata-unreadable-1.json" in harness.dataFiles())

        assertEquals(AccountOutcome.Done, store.removeLibrary(AlsoRemoved(userData = true)))

        assertEquals(emptySet(), harness.dataFiles() - "downloads.json")
        assertEquals(emptySet<UserDataFile>(), store.state.value.unreadableFiles)
    }

    @Test
    fun `the books go when they are chosen, and a file the app didn't download stays`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = libraryWithBook(harness)
        File(harness.books, "Carnival/Notes.txt").writeText("the user's own")
        File(harness.books, "Mine.pdf").writeText("the user's own")
        store.signOut()

        assertEquals(AccountOutcome.Done, store.removeLibrary(AlsoRemoved(userData = true, books = true)))

        val left = harness.books.walkTopDown().filter { it.isFile }.map { it.relativeTo(harness.books).path }.toSet()
        assertEquals(setOf("Carnival/Notes.txt", "Mine.pdf"), left)
        assertEquals(DownloadTotal(), store.state.value.downloaded)
        assertTrue(harness.stored().loadDownloads().downloads.isEmpty())
        assertEquals(emptySet(), harness.dataFiles() - setOf("downloads.json", "queue.json"))
    }

    @Test
    fun `what can't be removed is said, and can be asked for again`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = libraryWithBook(harness)
        val metadata = File(harness.data, "metadata.json")
        metadata.delete()
        File(metadata, "in the way").mkdirs()

        val message = "Removing the library failed: some of it is still on this device. Try again."
        assertEquals(AccountOutcome.Refused(message), store.removeLibrary(AlsoRemoved()))
        assertNull(harness.credentials.load())

        metadata.deleteRecursively()
        assertEquals(AccountOutcome.Done, store.removeLibrary(AlsoRemoved()))
        assertTrue(harness.book.exists())
    }

    @Test
    fun `a book that can't be deleted keeps no other, and the reason is said`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = libraryWithBook(harness)
        val other = File(harness.books, "Other/Book.pdf").apply { parentFile.mkdirs() }
        other.writeText("book")
        harness.environment.repository.updateDownloads {
            it.with("other", DownloadRecord("Other/Book.pdf", Instant.EPOCH, archive = false))
        }

        harness.book.parentFile.whileLocked {
            val message = "Removing the library failed: some of it is still on this device. " +
                "Android didn't allow it. Try again."
            assertEquals(AccountOutcome.Refused(message), store.removeLibrary(AlsoRemoved(books = true)))
        }

        assertTrue(harness.book.exists())
        assertFalse(other.exists())
        assertEquals(setOf("map"), harness.stored().loadDownloads().downloads.keys)
        assertEquals(DownloadTotal(1, 3), store.state.value.downloaded, "what is left can be chosen again")

        assertEquals(AccountOutcome.Done, store.removeLibrary(AlsoRemoved(books = true)))
        assertFalse(harness.book.exists())
    }
}
