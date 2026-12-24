package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoPages
import io.github.scooper4711.scrollkeeper.library.stored.AccountRecords
import io.github.scooper4711.scrollkeeper.library.stored.DownloadRecord
import io.github.scooper4711.scrollkeeper.library.stored.FormerFile
import io.github.scooper4711.tabletopkit.accounts.Credentials
import java.io.File
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** The offer to remove what an earlier account left on this device (scrollkeeper#185). */
class FormerFilesTest {
    @TempDir
    lateinit var temporary: File

    private val nothing = FormerFiles()

    /** The first customer's library with a book of five bytes and an unpacked set of seven. */
    private suspend fun TestScope.harness(): StoreHarness {
        val harness = StoreHarness(this, temporary).also { TwoCustomers(it.paizo) }
        harness.makeSyncedStore().close()
        harness.hasBook("first-1", "First/Book.pdf", "12345")
        harness.hasBook("first-set", "First/Set", "1234567", archive = true)
        return harness
    }

    private fun StoreHarness.hasBook(id: String, path: String, text: String, archive: Boolean = false) {
        val file = File(books, if (archive) "$path/One.pdf" else path)
        file.apply { parentFile.mkdirs() }.writeText(text)
        // The store's own repository: there is one per process, and it remembers what it read.
        environment.repository.updateDownloads { it.with(id, DownloadRecord(path, Instant.EPOCH, archive)) }
    }

    private fun StoreHarness.files(): List<String> =
        books.walkTopDown().filter { it.isFile }.map { it.relativeTo(books).path }.sorted().toList()

    private suspend fun LibraryStore.signIn(account: Credentials) {
        assertEquals(AccountOutcome.Done, signIn(account.email, account.password))
        awaitIdle()
    }

    @Test
    fun `after another account's list is complete, what the first one left is offered, and nothing is deleted`() =
        runTest {
            val harness = harness()
            val store = harness.makeSyncedStore()
            assertEquals(nothing, store.state.value.former)

            store.signIn(TwoCustomers.second)

            assertEquals(FormerFiles(2, 12, isNew = true), store.state.value.former)
            assertEquals(DownloadTotal(2, 12), store.state.value.downloaded, "an unpacked archive is one")
            assertEquals(listOf("First/Book.pdf", "First/Set/One.pdf"), harness.files())
            store.dismissFormerNotice()
            store.loadLibrary()
            store.awaitIdle()
            testScheduler.advanceUntilIdle()
            assertEquals(FormerFiles(2, 12, isNew = false), store.state.value.former, "read once, and still offered")
            val reopened = harness.makeSyncedStore()
            assertEquals(FormerFiles(2, 12, isNew = false), reopened.state.value.former, "said once, offered always")
        }

    @Test
    fun `removing deletes what is offered and nothing else`() = runTest {
        val harness = harness()
        val store = harness.makeSyncedStore()
        store.signIn(TwoCustomers.second)
        harness.hasBook("second-1", "Second/Map.pdf", "map")
        File(harness.books, "Mine.pdf").writeText("not the app's to know")

        store.removeFormerFiles()
        store.awaitIdle()
        testScheduler.advanceUntilIdle()

        assertEquals(nothing, store.state.value.former)
        assertEquals(DownloadTotal(1, 3), store.state.value.downloaded)
        assertEquals(listOf("Mine.pdf", "Second/Map.pdf"), harness.files())
        assertEquals(setOf("second-1"), harness.stored().loadDownloads().downloads.keys)
        assertEquals(emptyList(), AccountRecords(harness.data).formerDownloads())
    }

    @Test
    fun `a file that has changed since, or is gone, is neither offered nor removed`() = runTest {
        val harness = harness()
        val store = harness.makeSyncedStore()
        store.signIn(TwoCustomers.second)
        File(harness.books, "First/Book.pdf").writeText("changed by the user")
        File(harness.books, "First/Set").deleteRecursively()

        store.removeFormerFiles()
        testScheduler.advanceUntilIdle()

        assertEquals(nothing, store.state.value.former)
        assertEquals(listOf("First/Book.pdf"), harness.files())
    }

    @Test
    fun `a book the new account owns too isn't offered`() = runTest {
        val harness = harness()
        val store = harness.makeSyncedStore()
        val both = PaizoPages.libraryPageHTML(listOf(PaizoPages.record("first-1", "A Book of Both", "PZO1E")), 1)
        harness.paizo.on("https://app.paizo.com/customer-library") { FakePaizo.answer(it, both) }

        store.signIn(TwoCustomers.second)

        assertEquals(FormerFiles(1, 7, isNew = true), store.state.value.former)
        store.removeFormerFiles()
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("First/Book.pdf"), harness.files())
        assertEquals(1, store.state.value.books.size)
    }

    @Test
    fun `nothing is offered while signed out, to the account the files are of, or before the list is complete`() =
        runTest {
            val harness = harness()
            val store = harness.makeSyncedStore()
            store.signIn(TwoCustomers.second)
            store.signOut()
            assertEquals(nothing, store.state.value.former)
            store.removeFormerFiles()
            testScheduler.advanceUntilIdle()
            assertEquals(2, harness.files().size, "nor removed")

            store.signIn(TwoCustomers.first)
            assertEquals(nothing, store.state.value.former)

            store.signIn(TwoCustomers.second)
            store.close()
            harness.stored().updateSettings { it.withoutCompletedFullSync(LibrarySource.Paizo) }
            val background = harness.makeStore()
            background.start(AskedBy.Background)
            assertEquals(nothing, background.state.value.former)
        }

    @Test
    fun `a list that can't be trusted offers nothing outside the books, and nothing a present book is in`() = runTest {
        val harness = harness()
        val store = harness.makeSyncedStore()
        store.signIn(TwoCustomers.second)
        harness.hasBook("second-1", "Second/Map.pdf", "map")
        val outside = File(harness.data, "outside.pdf").apply { writeText("123") }
        val files = listOf("../Library/outside.pdf", "Second", "Second/Map.pdf", "").map { FormerFile(it, 3) }
        AccountRecords(harness.data).noteFormerDownloads(LibrarySource.Paizo, "someone", files, emptyList())

        store.removeFormerFiles()
        testScheduler.advanceUntilIdle()

        assertTrue(outside.exists())
        assertEquals(listOf("Second/Map.pdf"), harness.files())
        assertFalse(store.state.value.former.count > 0)
    }
}
