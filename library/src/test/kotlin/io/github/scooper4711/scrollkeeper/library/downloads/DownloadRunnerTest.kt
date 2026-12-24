package io.github.scooper4711.scrollkeeper.library.downloads

import io.github.scooper4711.scrollkeeper.library.stored.DownloadState
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** Ported from the Swift's `LibraryStoreDownloadTests`, as far as a run in the background does the same. */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadRunnerTest {
    @TempDir
    lateinit var temporary: File

    private val harness by lazy { DownloadHarness(temporary) }
    private val core get() = harness.core
    private val book get() = harness.book
    private val chapters get() = harness.chapters

    private fun TestScope.runner() = harness.runner(StandardTestDispatcher(testScheduler))

    private fun DownloadRunner.states(): List<JobState> = jobs.value.map { it.state }

    @Test
    fun downloadSavesTheFileAndMarksTheTitleDownloaded() = runTest {
        val runner = runner()
        assertFalse(harness.shelf.isDownloaded(book))

        runner.add(book, core)
        runner.add(book, core)
        assertEquals(listOf<JobState>(JobState.Waiting), runner.states())
        assertEquals("Core Rules PDF - Single File", runner.jobs.value.single().name)
        assertEquals(RunOutcome.Done, runner.run())

        assertTrue(harness.shelf.isDownloaded(book))
        assertEquals(Step.PDF, harness.shelf.files(book).single().readText())
        assertTrue(runner.jobs.value.isEmpty())
        assertEquals(1, runner.finishedCount.value)
        assertEquals(setOf(core.id), harness.shelf.downloads(listOf(core)).downloaded)
        assertEquals(harness.now, harness.repository.loadDownloads().downloads.getValue(book.id).downloaded)
        assertEquals(listOf(book.id), harness.links.asked)
        assertEquals(1, harness.starter.starts)
        assertFalse(harness.partial(book).exists())
    }

    @Test
    fun failedDownloadExplainsAndIsNotTriedAgain() = runTest {
        val runner = runner()
        val refusal = "Downloading the file failed: Paizo answered with status 403."
        harness.fetcher.script(book, Step.Fail(DownloadFailure(refusal)))

        runner.add(book, core)
        assertEquals(RunOutcome.Done, runner.run())

        assertEquals(listOf<JobState>(JobState.Failed(refusal)), runner.states())
        assertFalse(harness.shelf.isDownloaded(book))
        assertFalse(harness.partial(book).exists())
        assertEquals(1, harness.links.asked.size)
        val stored = harness.repository.loadQueue().items.single()
        assertEquals(DownloadState.Failed, stored.state)
        assertEquals(refusal, stored.failure)
        // A later run leaves it alone too.
        assertEquals(RunOutcome.Done, runner.run())
        assertEquals(1, harness.links.asked.size)
    }

    @Test
    fun aStoreThatRefusesTheLinkEndsTheDownloadAsFailed() = runTest {
        val runner = runner()
        val rejected = "Signing in failed: Paizo did not accept the email and password."
        harness.links.fail(book, IllegalStateException(rejected))

        runner.add(book, core)
        assertEquals(RunOutcome.Done, runner.run())

        assertEquals(listOf<JobState>(JobState.Failed(rejected)), runner.states())
        assertTrue(harness.fetcher.links.isEmpty())
    }

    /** Work that starts without the user never asks again with an account the store refused. */
    @Test
    fun aRejectedSignInIsAskedOncePerFileAndNeverAgainByARun() = runTest {
        val runner = runner()
        val rejected = "Signing in failed: Paizo did not accept the email and password."
        val scenarios = (1..3).map(harness::scenario)
        scenarios.forEach { harness.links.fail(it.editions[0], IllegalStateException(rejected)) }
        scenarios.forEach { runner.add(it.editions[0], it) }

        assertEquals(RunOutcome.Done, runner.run())
        assertEquals(0, currentTime)
        assertEquals(List<JobState>(3) { JobState.Failed(rejected) }, runner.states())
        assertEquals(3, harness.links.asked.size)

        // Neither a later run nor opening the app goes back to the store with it.
        assertEquals(RunOutcome.Done, runner.run())
        runner.resume()
        assertFalse(runner.hasUnfinished())
        assertEquals(3, harness.links.asked.size)
        assertEquals(1, harness.starter.starts)
    }

    @Test
    fun canceledDownloadLeavesNoFailureAndNoPartialFile() = runTest {
        val runner = runner()
        val hold = Step.Hold(bytes = "%PDF")
        harness.fetcher.script(book, hold)
        runner.add(book, core)
        val run = async { runner.run() }
        hold.reached.await()
        assertEquals(4, harness.partial(book).length())

        runner.cancel(book.id)

        assertEquals(RunOutcome.Done, run.await())
        assertTrue(runner.jobs.value.isEmpty())
        assertFalse(harness.partial(book).exists())
        assertFalse(harness.shelf.isDownloaded(book))
        assertTrue(harness.repository.loadQueue().items.isEmpty())
        assertFalse(harness.fetcher.hadTwoWritersOfOneFile)
    }

    @Test
    fun archiveIsUnpackedIntoItsFolderAndTheZipIsRemoved() = runTest {
        val runner = runner()
        val zip = harness.zip("01 Intro.pdf" to "intro", "02 Classes.pdf" to "classes")
        harness.fetcher.script(chapters, Step.Whole(zip))

        runner.add(chapters, core)
        runner.run()

        val files = harness.shelf.files(chapters)
        assertEquals(listOf("01 Intro.pdf", "02 Classes.pdf"), files.map { it.name })
        assertEquals("intro", files[0].readText())
        assertFalse(harness.partial(chapters).exists())
        assertTrue(harness.shelf.isDownloaded(chapters))
        assertTrue(runner.jobs.value.isEmpty())
    }

    @Test
    fun damagedArchiveIsReportedAndRemoved() = runTest {
        val runner = runner()
        harness.fetcher.script(chapters, Step.Whole("not a zip".toByteArray()))

        runner.add(chapters, core)
        runner.run()

        val state = runner.states().single()
        assertTrue(state is JobState.Failed && state.message.startsWith("Unpacking "), "$state")
        assertFalse(harness.shelf.isDownloaded(chapters))
        assertFalse(harness.partial(chapters).exists())
    }

    @Test
    fun atMostFiveFilesDownloadAtATimeAndTheRestWait() = runTest {
        val runner = runner()
        val scenarios = (1..7).map(harness::scenario)
        val holds = scenarios.map { title -> Step.Hold().also { harness.fetcher.script(title.editions[0], it) } }
        scenarios.forEach { runner.add(it.editions[0], it) }
        val run = async { runner.run() }
        runCurrent()

        val inProgress: JobState = JobState.InProgress(0.0)
        assertEquals(List(5) { inProgress } + List(2) { JobState.Waiting }, runner.states())
        assertEquals(DownloadPace.MAXIMUM_AT_ONCE, harness.fetcher.mostAtOnce)

        holds.first().release.complete(Unit)
        runCurrent()
        assertEquals(List(5) { inProgress } + JobState.Waiting, runner.states())
        holds.forEach { it.release.complete(Unit) }

        assertEquals(RunOutcome.Done, run.await())
        assertEquals(5, harness.fetcher.mostAtOnce)
        assertEquals(7, runner.finishedCount.value)
        assertEquals(1, harness.starter.starts)
    }

    @Test
    fun progressIsShownInStepsOfOnePercent() = runTest {
        val runner = runner()
        val hold = Step.Hold(fractions = listOf(0.004, 0.5, 0.505, 0.2))
        harness.fetcher.script(book, hold)
        runner.add(book, core)
        val run = async { runner.run() }
        hold.reached.await()

        assertEquals(listOf<JobState>(JobState.InProgress(0.5)), runner.states())
        assertEquals(DownloadState.Running, harness.repository.loadQueue().items.single().state)

        hold.release.complete(Unit)
        run.await()
    }

    @Test
    fun aTitleThatLeftTheLibraryFailsInWords() = runTest {
        val runner = runner()
        runner.add(book, core)
        harness.titles.clear()

        runner.run()

        val gone = "Downloading failed: Core Rules PDF - Single File is no longer in your library."
        assertEquals(listOf<JobState>(JobState.Failed(gone)), runner.states())
        runner.dismiss(book.id)
        assertTrue(runner.jobs.value.isEmpty())
    }

    @Test
    fun theLinkIsInNoMessage() = runTest {
        val runner = runner()
        runner.add(book, core)
        harness.fetcher.script(book, Step.Fail(IOException("GET ${FakeLinks.HOST}${book.id}?signature=1 was refused")))

        runner.run()

        val message = (runner.states().single() as JobState.Failed).message
        assertEquals("GET (the download link) was refused", message)
        assertFalse(harness.repository.loadQueue().toString().contains("signature"))
        assertEquals("DownloadLink(Paizo)", harness.fetcher.links.single().toString())
    }

    @Test
    fun aFullDiskIsSaidInWordsAUserUnderstands() = runTest {
        val runner = runner()
        val full = IOException("write failed", IOException("write failed: ENOSPC (No space left on device)"))
        harness.fetcher.script(book, Step.Fail(full), Step.Fail(IllegalStateException()))
        runner.add(book, core)
        runner.run()
        assertEquals(listOf<JobState>(JobState.Failed(FailureWords.FULL_DISK)), runner.states())

        runner.retry(book.id)
        runner.run()
        assertEquals(listOf<JobState>(JobState.Failed("Downloading the file failed.")), runner.states())
    }

    @Test
    fun aFileThatCannotBePutInItsPlaceFailsWithoutItsPath() = runTest {
        val runner = runner()
        runner.add(book, core)
        val place = harness.shelf.placeFor(book, core)
        File(place.file, "in the way").apply { parentFile.mkdirs() }.writeText("x")

        runner.run()

        assertEquals(listOf<JobState>(JobState.Failed(FailureWords.CANNOT_WRITE)), runner.states())
        assertFalse(place.partial.exists())
        assertFalse(harness.shelf.isDownloaded(book))
    }
}
