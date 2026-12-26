package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.downloads.JobState
import io.github.scooper4711.scrollkeeper.library.downloads.Step
import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.paizo.FailureMessage
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoPages
import io.github.scooper4711.tabletopkit.http.ConnectionError
import io.github.scooper4711.tabletopkit.http.ConnectionError.Code
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** The store's side of the downloads. The first tests are ported from the Swift's `LibraryStoreDownloadTests`. */
@OptIn(ExperimentalCoroutinesApi::class)
class StoreDownloadTest {
    @TempDir
    lateinit var temporary: File

    private val single = "ap-single"
    private val tickets = "POST https://app.paizo.com/api/library/download"

    private fun LibraryStore.edition(packageID: String): Edition =
        state.value.titles.flatMap { it.editions }.first { it.id == packageID }

    private fun LibraryStore.jobStates(): List<JobState> = state.value.jobs.map { it.state }

    /** Paizo's link for the one file a test holds or cuts, which the fake fetcher tells files by. */
    private fun StoreHarness.linkTo(packageID: String) = paizo.on(
        "GET https://app.paizo.com/api/library/download/ticket-1",
        """{"data": "https://files.example/$packageID?X-Amz-Signature=hush-hush"}"""
    )

    @Test
    fun `a download saves the file, and the state shows the book`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()

        store.download(single)
        store.download("unknown")
        advanceUntilIdle()

        val book = File(harness.books, "Pathfinder Adventure/Pathfinder Adventure PDF - Single File.pdf")
        assertEquals(mapOf(single to BookOnDevice(listOf(book))), store.state.value.books)
        assertEquals(Step.PDF, book.readText())
        assertEquals(emptyList(), store.state.value.jobs)
        assertEquals(listOf(FakePaizo.SIGNED), harness.fetcher.links.map { it.address })
        assertEquals(1, harness.runStarts)
    }

    @Test
    fun `a refused download explains, stays to be read and can be dismissed`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.paizo.on(tickets, """{"error": "No such file"}""")
        val store = harness.makeSyncedStore()

        store.download(single)
        advanceUntilIdle()

        assertEquals(listOf(JobState.Failed("Requesting the download failed: No such file")), store.jobStates())
        assertTrue(store.state.value.books.isEmpty())
        assertEquals(emptyList(), harness.books.walkTopDown().filter { it.isFile }.toList())

        store.cancelAllDownloads()
        advanceUntilIdle()
        assertEquals(1, store.state.value.jobs.size, "what failed stays, to be read")
        store.dismissDownload(single)
        advanceUntilIdle()
        assertEquals(emptyList(), store.state.value.jobs)
    }

    @Test
    fun `an update is flagged, and cleared by downloading again`() = runTest {
        val harness = StoreHarness(this, temporary)
        val updated = "Wed Sep 02 2099 20:52:57 GMT+0000 (Coordinated Universal Time)"
        harness.paizo.installFileStatus(mapOf(single to updated))
        val store = harness.makeSyncedStore()
        store.download(single)
        advanceUntilIdle()

        delay(2.days)
        store.checkForUpdates("PZO1E")
        store.awaitIdle()
        assertEquals(true, store.state.value.books[single]?.isOutdated)

        // Downloaded again, later than Paizo's update.
        delay((80 * 365).days)
        store.download(single)
        advanceUntilIdle()

        assertEquals(false, store.state.value.books[single]?.isOutdated)
    }

    @Test
    fun `deleting a download removes it from this device`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        store.download(single)
        advanceUntilIdle()
        val file = store.state.value.books.getValue(single).files.single()

        store.deleteDownload(single)
        store.deleteDownload("unknown")
        advanceUntilIdle()

        assertFalse(file.exists())
        assertTrue(store.state.value.books.isEmpty())
        assertTrue(harness.stored().loadDownloads().downloads.isEmpty())
    }

    @Test
    fun `a download that can't be deleted stays, and the reason is said until it is read`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        store.download(single)
        advanceUntilIdle()
        val file = store.state.value.books.getValue(single).files.single()

        file.parentFile.whileLocked {
            store.deleteDownload(single)
            advanceUntilIdle()
        }

        assertTrue(file.exists())
        assertEquals(setOf(single), store.state.value.books.keys)
        val name = store.edition(single).entitlement.displayName
        val text = "\u201C$name\u201D is still on this device. Android didn't allow it."
        assertEquals(UndeletedNotice("The Download Wasn't Deleted", text), store.state.value.undeleted)

        store.dismissUndeletedNotice()
        store.deleteDownload(single)
        advanceUntilIdle()
        assertFalse(store.state.value.undeleted.isShown)
        assertFalse(file.exists())
    }

    @Test
    fun `nothing is said of a book whose file is gone when only its record can't be changed`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        store.download(single)
        advanceUntilIdle()

        harness.data.whileLocked {
            store.deleteDownload(single)
            advanceUntilIdle()
        }

        assertTrue(store.state.value.books.isEmpty())
        assertFalse(store.state.value.undeleted.isShown)
    }

    @Test
    fun `a canceled download leaves no failure and no bytes`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.linkTo(single)
        val store = harness.makeSyncedStore()
        val hold = Step.Hold("half")
        harness.fetcher.script(store.edition(single), hold)

        store.download(single)
        advanceUntilIdle()
        assertEquals(listOf(JobState.InProgress(0.0)), store.jobStates())
        store.cancelDownload(single)
        advanceUntilIdle()

        assertEquals(emptyList(), store.state.value.jobs)
        assertEquals(emptyList(), harness.books.walkTopDown().filter { it.isFile }.toList())
        assertTrue(store.state.value.books.isEmpty())
    }

    @Test
    fun `what the user asks for happens in the order it was asked`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.runsDownloads = false
        val store = harness.makeSyncedStore()

        store.download(single)
        store.cancelDownload(single)
        store.download("map")
        store.download(single)
        store.cancelDownload("map")
        advanceUntilIdle()

        assertEquals(listOf(single), store.state.value.jobs.map { it.packageID })
        assertEquals(listOf(JobState.Waiting), store.jobStates())
    }

    @Test
    fun `an interrupted download resumes by itself, with what it had`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.linkTo(single)
        val store = harness.makeSyncedStore()
        harness.fetcher.script(store.edition(single), Step.Cut("half"), Step.Whole())

        store.download(single)
        advanceUntilIdle()

        assertEquals(setOf(single), store.state.value.books.keys)
        assertEquals(listOf(0L, 4L), harness.fetcher.lengthsAtStart)
        assertEquals(2, harness.paizo.count(tickets), "a link is asked for at every try")
    }

    @Test
    fun `only a connection that a later try can get past leaves a download interrupted`() = runTest {
        val passing = setOf(
            Code.NetworkConnectionLost, Code.NotConnectedToInternet, Code.TimedOut, Code.CannotConnectToHost,
            Code.CannotFindHost, Code.DnsLookupFailed, Code.DataNotAllowed, Code.InternationalRoamingOff
        )
        for (code in Code.entries) {
            val harness = StoreHarness(this, File(temporary, code.name))
            val store = harness.makeSyncedStore()
            harness.paizo.on(tickets) { throw ConnectionError(code) }

            store.download(single)
            advanceUntilIdle()

            val state = store.jobStates().single()
            val failed = JobState.Failed(FailureMessage.text(ConnectionError(code)))
            assertEquals(if (code in passing) JobState.Interrupted else failed, state, "$code")
            store.close()
        }
    }

    @Test
    fun `an error that isn't the app's own never brings its message into the list or its file`() = runTest {
        val errors = listOf(
            IOException("alpha.example.org: nodename nor servname provided"),
            IllegalStateException("unexpected answer from https://alpha.example.org/api?token=hush")
        )
        for ((index, error) in errors.withIndex()) {
            val harness = StoreHarness(this, File(temporary, "$index"))
            val store = harness.makeSyncedStore()
            harness.paizo.on(tickets) { throw error }

            store.download(single)
            advanceUntilIdle()

            assertEquals(listOf(JobState.Failed("Downloading the file failed.")), store.jobStates())
            assertFalse("example.org" in File(harness.data, "queue.json").readText())
            store.close()
        }
    }

    @Test
    fun `a free file of the app's own is fetched from its public address without asking Paizo`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.builtInTitles = BuiltInTitles.all
        val store = harness.makeSyncedStore()
        val supplement = BuiltInTitles.webSupplement.entitlement
        val asked = harness.paizo.requests.size

        store.download(supplement.packageID)
        advanceUntilIdle()

        assertEquals(setOf(supplement.packageID), store.state.value.books.keys)
        assertEquals(listOf(supplement.filePath), harness.fetcher.links.map { it.address })
        assertEquals(asked, harness.paizo.requests.size)
    }

    @Test
    fun `a zip that isn't for reading is offered to be saved elsewhere, and then removed`() = runTest {
        val pack = PaizoPages.record("pack", "Pathfinder Community Use Package", "PZO7E", "community.zip")
        val harness = StoreHarness(this, temporary, records = StoreHarness.records + pack)
        val store = harness.makeSyncedStore()
        assertNull(store.fileToSaveElsewhere("pack"), "not downloaded yet")

        store.download("pack")
        store.download(single)
        advanceUntilIdle()

        val offered = checkNotNull(store.fileToSaveElsewhere("pack"))
        assertEquals("Pathfinder Community Use Package.zip", offered.suggestedName)
        assertEquals(Step.PDF, offered.file.readText(), "the zip as it came, not unpacked")
        assertNull(store.fileToSaveElsewhere(single))
        assertNull(store.fileToSaveElsewhere("unknown"))

        store.deleteDownload("pack")
        advanceUntilIdle()
        assertFalse(offered.file.exists())
        assertEquals(setOf(single), store.state.value.books.keys)
    }

    @Test
    fun `downloads need the account`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        harness.credentials.delete()
        val relaunched = harness.makeStore()
        relaunched.start(AskedBy.Background)
        runCurrent()

        relaunched.download(single)
        advanceUntilIdle()

        assertEquals(2, store.state.value.titles.size)
        assertEquals(emptyList(), relaunched.state.value.jobs)
        assertEquals(0, harness.paizo.count(tickets))
    }
}
