package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.paizo.now
import io.github.scooper4711.scrollkeeper.library.stored.DownloadQueue
import io.github.scooper4711.scrollkeeper.library.stored.DownloadRecord
import io.github.scooper4711.scrollkeeper.library.stored.DownloadState
import io.github.scooper4711.scrollkeeper.library.stored.QueuedDownload
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** Partial downloads that no download owns any more are deleted when the store starts, and nothing else is. */
@OptIn(ExperimentalCoroutinesApi::class)
class PartialSweepTest {
    @TempDir
    lateinit var temporary: File

    private val owned = "Pathfinder Adventure/Pathfinder Adventure PDF - Single File.pdf.download"
    private val queued = QueuedDownload(
        "ap-single", "PZO1E", "Pathfinder Adventure PDF - Single File", DownloadState.Interrupted
    )

    /** The files a test leaves around, and what each is. */
    private val leftovers = mapOf(
        owned to "the queue's download goes on with it",
        "Pathfinder Adventure/Old Name.pdf.download" to "nobody's",
        "Gone Title/Gone.pdf.download" to "nobody's",
        "Top.zip.download" to "nobody's",
        "Pathfinder Adventure/Finished.pdf" to "a book",
        "Chapters/notes.download" to "a file of an unpacked archive",
        ".hidden/part.download" to "in a hidden folder, as an archive being unpacked is",
        "../Library/keep.download" to "not below the books' folder"
    )

    private suspend fun TestScope.harnessWithLeftovers(queue: List<QueuedDownload>): StoreHarness {
        val harness = StoreHarness(this, temporary)
        harness.runsDownloads = false
        harness.makeSyncedStore().close()
        for (path in leftovers.keys) File(harness.books, path).apply { parentFile.mkdirs() }.writeText("bytes")
        harness.stored().updateDownloads { it.with("ap-chapters", DownloadRecord("Chapters", now, true)) }
        harness.stored().updateQueue { DownloadQueue(queue) }
        return harness
    }

    private fun StoreHarness.remaining(): Set<String> = leftovers.keys.filter { File(books, it).exists() }.toSet()

    private suspend fun TestScope.start(harness: StoreHarness, by: AskedBy) {
        harness.makeStore().start(by)
        advanceUntilIdle()
    }

    @Test
    fun `only partial files that no download owns are deleted, whoever starts the store`() = runTest {
        for (starter in AskedBy.entries) {
            val harness = harnessWithLeftovers(listOf(queued))

            start(harness, starter)

            assertEquals(leftovers.filterValues { it != "nobody's" }.keys, harness.remaining(), "$starter")
            assertEquals(3, harness.fetcher.discarded.size)
            harness.books.deleteRecursively()
        }
    }

    @Test
    fun `removing the library deletes all that is unfinished, also what a killed app left, and no book`() = runTest {
        val harness = harnessWithLeftovers(listOf(queued))
        val cutOff = File(harness.books, "Gone Title/.Maps.unpacking/one.pdf")
        cutOff.apply { parentFile.mkdirs() }.writeText("bytes")
        val store = harness.makeStore()
        store.start(AskedBy.Background)

        assertEquals(AccountOutcome.Done, store.removeLibrary(AlsoRemoved()))

        val kept = setOf(
            "Pathfinder Adventure/Finished.pdf", "Chapters/notes.download", ".hidden/part.download",
            "../Library/keep.download"
        )
        assertEquals(kept, harness.remaining())
        assertFalse(File(harness.books, "Gone Title").exists())
    }

    @Test
    fun `nothing is swept while the queue has a download of a title that isn't known`() = runTest {
        val unknown = queued.copy(packageID = "gone", titleID = "PZO9E", name = "Gone PDF")
        val harness = harnessWithLeftovers(listOf(queued, unknown))

        start(harness, AskedBy.Background)

        assertEquals(leftovers.keys, harness.remaining())
    }

    @Test
    fun `without a queue every partial file is nobody's`() = runTest {
        val harness = harnessWithLeftovers(emptyList())

        start(harness, AskedBy.User)

        assertEquals(leftovers.filterValues { it != "nobody's" }.keys - owned, harness.remaining())
    }
}
