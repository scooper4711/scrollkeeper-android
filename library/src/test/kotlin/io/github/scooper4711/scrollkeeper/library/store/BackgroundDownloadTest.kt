package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.downloads.JobState
import io.github.scooper4711.scrollkeeper.library.downloads.RunOutcome
import io.github.scooper4711.scrollkeeper.library.downloads.Step
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.stored.DownloadQueue
import io.github.scooper4711.scrollkeeper.library.stored.DownloadState
import io.github.scooper4711.scrollkeeper.library.stored.QueuedDownload
import io.github.scooper4711.tabletopkit.accounts.Credentials
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/**
 * Android can start the app's process for the download job alone, with no screen and no user. The job then runs the
 * downloads before anything else has used the store.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BackgroundDownloadTest {
    @TempDir
    lateinit var temporary: File

    private val single = "ap-single"
    private val refusal =
        "Signing in failed: Paizo did not accept the email and password. Update your password under Accounts."
    private val queued =
        QueuedDownload(single, "PZO1E", "Pathfinder Adventure PDF - Single File", DownloadState.Waiting)

    /** The files of a library that was synced by an earlier process, with a download left in the queue. */
    private suspend fun TestScope.harnessWithQueue(): StoreHarness {
        val harness = StoreHarness(this, temporary)
        harness.makeSyncedStore().close()
        harness.stored().updateQueue { DownloadQueue(listOf(queued)) }
        return harness
    }

    /** A new process, in which the job is the first and only one to use the store. */
    private suspend fun TestScope.runAlone(harness: StoreHarness): Pair<LibraryStore, RunOutcome> {
        val store = harness.makeStore()
        val outcome = store.downloads.run()
        advanceUntilIdle()
        return store to outcome
    }

    @Test
    fun `a run that is the first to use the store reads the library itself`() = runTest {
        val harness = harnessWithQueue()

        val (store, outcome) = runAlone(harness)

        assertEquals(RunOutcome.Done, outcome)
        assertEquals(setOf(single), store.state.value.books.keys)
        assertEquals(emptyList(), store.state.value.jobs)
        assertTrue(harness.stored().loadQueue().items.isEmpty())
        assertEquals(0, harness.paizo.count("action=check_login"), "the store session was still signed in")
    }

    @Test
    fun `a library that can't be read leaves the download waiting, and the next sync lets it go on`() = runTest {
        val harness = harnessWithQueue()
        File(harness.data, "catalog.json").writeText("not JSON")

        val (store, outcome) = runAlone(harness)

        assertEquals(RunOutcome.GaveUp, outcome)
        assertEquals(listOf(queued.copy(state = DownloadState.Interrupted)), harness.stored().loadQueue().items)
        assertEquals(0, harness.fetcher.links.size)

        // The user opens the app: the library is listed again, and the download goes on.
        store.start(AskedBy.User)
        advanceUntilIdle()

        assertEquals(setOf(single), store.state.value.books.keys)
        assertEquals(emptyList(), store.state.value.jobs)
    }

    @Test
    fun `a download of a library that can't be read can still be taken off the list`() = runTest {
        val harness = harnessWithQueue()
        val others = listOf("map", "ap-chapters").map { queued.copy(packageID = it) }
        harness.stored().updateQueue { DownloadQueue(listOf(queued) + others) }
        File(harness.data, "catalog.json").writeText("not JSON")
        harness.runsDownloads = false
        val store = harness.makeStore()
        store.start(AskedBy.Background)
        advanceUntilIdle()
        assertEquals(3, store.state.value.jobs.size)

        store.cancelDownload(single)
        advanceUntilIdle()
        assertEquals(listOf("map", "ap-chapters"), store.state.value.jobs.map { it.packageID })
        assertEquals(listOf("map", "ap-chapters"), harness.stored().loadQueue().items.map { it.packageID })

        store.cancelAllDownloads()
        advanceUntilIdle()
        assertEquals(emptyList(), store.state.value.jobs)
        assertEquals(emptyList(), harness.stored().loadQueue().items)
    }

    @Test
    fun `a title that has left a library that was read ends its download`() = runTest {
        val harness = harnessWithQueue()
        harness.stored().updateQueue { DownloadQueue(listOf(queued.copy(packageID = "gone", name = "Gone PDF"))) }

        val (store, _) = runAlone(harness)

        val failed = JobState.Failed("Downloading failed: Gone PDF is no longer in your library.")
        assertEquals(listOf(failed), store.downloads.jobs.value.map { it.state })
    }

    @Test
    fun `a password that Paizo refused is not sent by a run without the user, in a later process either`() = runTest {
        val harness = harnessWithQueue()
        harness.credentials.save(Credentials(FakePaizo.EMAIL, "changed on another device"))
        harness.paizo.on("GET https://store.paizo.com/customer/current.jwt", "", 401)
        harness.runsDownloads = false
        val refused = harness.makeSyncedStore()
        refused.checkForNewTitles()
        refused.awaitIdle()
        refused.close()
        assertEquals(1, harness.paizo.count("action=check_login"))
        val asked = harness.paizo.requests.size

        val (store, outcome) = runAlone(harness)

        assertEquals(RunOutcome.Done, outcome)
        assertEquals(listOf(JobState.Failed(refusal)), store.state.value.jobs.map { it.state })
        assertEquals(asked, harness.paizo.requests.size)

        // Nor does opening the app go on with it, or the user's own retry.
        harness.runsDownloads = true
        val opened = harness.makeStore()
        opened.start(AskedBy.Background)
        advanceUntilIdle()
        assertEquals(asked, harness.paizo.requests.size)
        opened.retryDownload(single)
        advanceUntilIdle()

        assertEquals(listOf(JobState.Failed(refusal)), opened.state.value.jobs.map { it.state })
        assertEquals(1, harness.paizo.count("action=check_login"))
    }

    @Test
    fun `a run without the user that meets a refusal keeps it, and ends the download for good`() = runTest {
        val harness = harnessWithQueue()
        harness.credentials.save(Credentials(FakePaizo.EMAIL, "changed on another device"))
        harness.paizo.on("GET https://store.paizo.com/customer/current.jwt", "", 401)

        val (store, _) = runAlone(harness)

        assertEquals(listOf(JobState.Failed(refusal)), store.state.value.jobs.map { it.state })
        assertEquals(1, harness.paizo.count("action=check_login"))
        assertTrue(harness.stored().loadSettings().signInRefused != null)
        assertEquals(0, harness.fetcher.links.size)
    }

    @Test
    fun `signing out empties the list, stops the file on its way and asks Paizo nothing more`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.paizo.on(
            "GET https://app.paizo.com/api/library/download/ticket-1",
            """{"data": "https://files.example/$single?X-Amz-Signature=hush-hush"}"""
        )
        val store = harness.makeSyncedStore()
        val edition = store.state.value.titles.flatMap { it.editions }.first { it.id == single }
        harness.fetcher.script(edition, Step.Hold("half"))
        harness.paizo.on("POST https://app.paizo.com/api/library/download") { request ->
            val isMap = "map.pdf" in FakePaizo.bodyOf(request)
            FakePaizo.answer(request, if (isMap) """{"error": "No such file"}""" else """{"data": "ticket-1"}""")
        }
        store.download(single)
        store.download("map")
        advanceUntilIdle()
        assertEquals(2, store.state.value.jobs.size)

        assertEquals(AccountOutcome.Done, store.signOut())
        val asked = harness.paizo.requests.size
        store.download(single)
        advanceUntilIdle()

        assertEquals(emptyList(), store.state.value.jobs)
        assertTrue(harness.stored().loadQueue().items.isEmpty())
        assertEquals(emptyList(), harness.books.walkTopDown().filter { it.isFile }.toList())
        assertEquals(asked, harness.paizo.requests.size)
    }
}
