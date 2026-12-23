package io.github.scooper4711.scrollkeeper.library.downloads

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** Changing the list while a run is going, and just as it ends. */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadListTest {
    @TempDir
    lateinit var temporary: File

    private val harness by lazy { DownloadHarness(temporary) }
    private val core get() = harness.core
    private val book get() = harness.book

    private fun TestScope.runner() = harness.runner(StandardTestDispatcher(testScheduler))

    private fun DownloadRunner.states(): List<JobState> = jobs.value.map { it.state }

    @Test
    fun aFileAddedDuringARunIsTakenByItWithoutANewStart() = runTest {
        val runner = runner()
        val hold = Step.Hold()
        harness.fetcher.script(book, hold)
        runner.add(book, core)
        val run = async { runner.run() }
        hold.reached.await()

        val scenario = harness.scenario(1)
        runner.add(scenario.editions[0], scenario)
        runCurrent()
        assertTrue(harness.shelf.isDownloaded(scenario.editions[0]))
        hold.release.complete(Unit)

        assertEquals(RunOutcome.Done, run.await())
        assertEquals(1, harness.starter.starts)
    }

    @Test
    fun aFileAddedAfterARunEndedAsksForANewRun() = runTest {
        val runner = runner()
        runner.add(book, core)
        runner.run()

        val scenario = harness.scenario(1)
        runner.add(scenario.editions[0], scenario)
        runner.add(harness.chapters, core)

        // One start for both: the job that was asked for hasn't begun its run yet.
        assertEquals(2, harness.starter.starts)
        assertEquals(List<JobState>(2) { JobState.Waiting }, runner.states())
    }

    /** On real threads, many times: the run that is ending takes the file, or a new run is asked for. */
    @Test
    fun aFileAddedJustAsARunEndsIsNeverLost() = runBlocking {
        repeat(RACES) { race ->
            val racing = DownloadHarness(File(temporary, "race$race"))
            val runner = racing.runner(Dispatchers.Default)
            val late = racing.scenario(1)
            runner.add(racing.book, racing.core)

            val run = launch(Dispatchers.Default) { runner.run() }
            val add = launch(Dispatchers.Default) {
                // The moment the run has nothing left, which it is about to find out too.
                runner.jobs.first { it.isEmpty() }
                // A little earlier or later each time, so that both answers come up.
                repeat(race % SPINS * SPIN) { Thread.yield() }
                runner.add(late.editions[0], late)
            }
            run.join()
            add.join()

            val wasTaken = racing.shelf.isDownloaded(late.editions[0])
            assertTrue(wasTaken || racing.starter.starts == 2, "race $race lost the file")
            if (!wasTaken) runner.run()
            assertTrue(racing.shelf.isDownloaded(late.editions[0]))
            assertFalse(racing.fetcher.hadTwoWritersOfOneFile)
        }
    }

    @Test
    fun retryPutsAFailedDownloadBackInLineOfTheRunThatIsGoing() = runTest {
        val runner = runner()
        val scenario = harness.scenario(1)
        val hold = Step.Hold()
        harness.fetcher.script(book, hold)
        harness.fetcher.script(scenario.editions[0], Step.Fail(DownloadFailure("refused")))
        runner.add(book, core)
        runner.add(scenario.editions[0], scenario)
        val run = async { runner.run() }
        hold.reached.await()
        assertEquals(listOf(JobState.InProgress(0.0), JobState.Failed("refused")), runner.states())

        runner.retry(book.id)
        runner.retry("unknown")
        runner.retry(scenario.editions[0].id)
        runCurrent()

        assertTrue(harness.shelf.isDownloaded(scenario.editions[0]))
        hold.release.complete(Unit)
        assertEquals(RunOutcome.Done, run.await())
        assertEquals(1, harness.starter.starts)
        assertEquals(1, harness.links.asked.count { it == book.id })
    }

    @Test
    fun retryOfWhatEndedAsksForARunWhenNoneIsGoing() = runTest {
        val runner = runner()
        harness.fetcher.script(book, Step.Fail(DownloadFailure("refused")))
        runner.add(book, core)
        runner.run()

        runner.retry(book.id)

        assertEquals(listOf<JobState>(JobState.Waiting), runner.states())
        assertEquals(2, harness.starter.starts)
        assertEquals(RunOutcome.Done, runner.run())
        assertTrue(harness.shelf.isDownloaded(book))
    }

    @Test
    fun cancelAllStopsWhatRunsAndWaitsButKeepsWhatFailed() = runTest {
        val runner = runner()
        val scenarios = (1..7).map(harness::scenario)
        val failing = scenarios[0].editions[0]
        harness.fetcher.script(failing, Step.Fail(DownloadFailure("refused")))
        scenarios.drop(1).forEach { harness.fetcher.script(it.editions[0], Step.Hold(bytes = "%PDF")) }
        scenarios.forEach { runner.add(it.editions[0], it) }
        val run = async { runner.run() }
        runCurrent()

        runner.cancelAll()

        assertEquals(RunOutcome.Done, run.await())
        assertEquals(listOf<JobState>(JobState.Failed("refused")), runner.states())
        scenarios.drop(1).forEach { assertFalse(harness.partial(it.editions[0], it).exists(), it.title) }
        assertFalse(harness.fetcher.hadTwoWritersOfOneFile)
    }

    @Test
    fun dismissClearsOnlyWhatEnded() = runTest {
        val runner = runner()
        val scenario = harness.scenario(1)
        val hold = Step.Hold()
        harness.fetcher.script(book, hold)
        harness.fetcher.script(scenario.editions[0], Step.Fail(DownloadFailure("refused")))
        runner.add(book, core)
        runner.add(scenario.editions[0], scenario)
        val run = async { runner.run() }
        hold.reached.await()

        runner.dismiss(book.id)
        runner.dismiss(scenario.editions[0].id)
        runner.dismiss("unknown")
        runner.cancel("unknown")

        assertEquals(listOf<JobState>(JobState.InProgress(0.0)), runner.states())
        hold.release.complete(Unit)
        assertEquals(RunOutcome.Done, run.await())
    }

    @Test
    fun aWaitingDownloadIsCanceledWithoutEverStarting() = runTest {
        val runner = runner()
        runner.add(book, core)

        runner.cancel(book.id)

        assertTrue(runner.jobs.value.isEmpty())
        assertFalse(runner.hasUnfinished())
        assertEquals(RunOutcome.Done, runner.run())
        assertTrue(harness.links.asked.isEmpty())
    }

    @Test
    fun aJobThatCannotBeStartedIsAskedForAgainWithTheNextDownload() = runTest {
        val refusing = DownloadHarness(File(temporary, "refusing"))
        var starts = 0
        val parts = DownloadParts(
            { OwnedEdition(refusing.book, refusing.core) }, refusing.links, refusing.fetcher, refusing.shelf,
            refusing.repository, refusing.network,
            starter = { if (starts++ == 0) error("no job can be started") }
        )
        val runner = DownloadRunner(parts, StandardTestDispatcher(testScheduler))

        assertFailsWith<IllegalStateException> { runner.add(refusing.book, refusing.core) }
        runner.add(refusing.book, refusing.core)

        assertEquals(2, starts)
    }

    private companion object {
        const val RACES = 150
        const val SPINS = 6
        const val SPIN = 40
    }
}
