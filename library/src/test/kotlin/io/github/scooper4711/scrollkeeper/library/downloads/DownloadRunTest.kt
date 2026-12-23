package io.github.scooper4711.scrollkeeper.library.downloads

import io.github.scooper4711.scrollkeeper.library.stored.DownloadState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** How a run goes on by itself after a lost connection, without a network, and after it was stopped. */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadRunTest {
    @TempDir
    lateinit var temporary: File

    private val harness by lazy { DownloadHarness(temporary) }
    private val core get() = harness.core
    private val book get() = harness.book

    private fun TestScope.runner() = harness.runner(StandardTestDispatcher(testScheduler))

    private fun DownloadRunner.states(): List<JobState> = jobs.value.map { it.state }

    private fun storedStates(): List<DownloadState> = harness.repository.loadQueue().items.map { it.state }

    @Test
    fun aLostConnectionKeepsItsBytesAndIsTriedAgainAfterAPause() = runTest {
        val runner = runner()
        harness.fetcher.script(book, Step.Cut("%PDF"), Step.Whole())
        runner.add(book, core)
        val run = async { runner.run() }
        runCurrent()

        assertEquals(listOf<JobState>(JobState.Interrupted), runner.states())
        assertEquals(listOf(DownloadState.Interrupted), storedStates())
        assertEquals("%PDF", harness.partial(book).readText())

        advanceTimeBy(SECOND * DownloadPace.FIRST_PAUSE_SECONDS - 1)
        runCurrent()
        assertEquals(1, harness.links.asked.size)
        advanceTimeBy(1)

        assertEquals(RunOutcome.Done, run.await())
        assertTrue(harness.shelf.isDownloaded(book))
        assertEquals(listOf(0L, 4L), harness.fetcher.lengthsAtStart)
        // A fresh link at every start of the file.
        val addresses = harness.fetcher.links.map { it.address }
        assertEquals(2, addresses.size)
        assertNotEquals(addresses[0], addresses[1])
    }

    @Test
    fun triesThatBringNothingAreBounded() = runTest {
        val runner = runner()
        harness.fetcher.script(book, *Array(9) { Step.Cut() })
        harness.links.fail(book, ConnectionLost())
        runner.add(book, core)

        assertEquals(RunOutcome.GaveUp, runner.run())

        // The first try got no link, the others no byte: five in all, with a pause that doubles between them.
        assertEquals(DownloadPace.MAXIMUM_IDLE_TRIES, harness.links.asked.size)
        assertEquals(SECOND * (30 + 60 + 120 + 240), currentTime)
        assertEquals(listOf<JobState>(JobState.Interrupted), runner.states())
        assertEquals(listOf(DownloadState.Interrupted), storedStates())

        // Opening the app, or Resume, starts over.
        runner.resume()
        assertEquals(2, harness.starter.starts)
    }

    @Test
    fun triesThatBringBytesDoNotCountTowardTheBound() = runTest {
        val runner = runner()
        harness.fetcher.script(book, *Array(8) { Step.Cut("x") }, Step.Whole())
        runner.add(book, core)

        assertEquals(RunOutcome.Done, runner.run())

        assertEquals(9, harness.links.asked.size)
        assertEquals(SECOND * 8 * DownloadPace.FIRST_PAUSE_SECONDS, currentTime)
    }

    @Test
    fun withoutANetworkTheRunWaitsAndGoesOnWhenItIsBack() = runTest {
        val runner = runner()
        harness.network.isConnected = false
        runner.add(book, core)
        val run = async { runner.run() }
        runCurrent()

        assertEquals(listOf<JobState>(JobState.WaitingForNetwork), runner.states())
        assertTrue(runner.states().single().isPending)
        assertEquals(listOf(DownloadState.Interrupted), storedStates())
        val scenario = harness.scenario(1)
        runner.add(scenario.editions[0], scenario)
        assertEquals(List<JobState>(2) { JobState.WaitingForNetwork }, runner.states())
        assertTrue(harness.links.asked.isEmpty())

        advanceTimeBy(MINUTE * 5)
        harness.network.isConnected = true

        assertEquals(RunOutcome.Done, run.await())
        assertEquals(MINUTE * 5, currentTime)
        assertEquals(1, harness.starter.starts)
    }

    @Test
    fun aConnectionLostWithTheNetworkIsNotATryWithoutProgress() = runTest {
        val runner = runner()
        harness.fetcher.script(book, *Array(7) { Step.Cut() }, Step.Whole())
        runner.add(book, core)
        val run = async { runner.run() }
        repeat(7) {
            // The connection breaks a moment before Android says that the network is gone.
            runCurrent()
            assertEquals(listOf<JobState>(JobState.Interrupted), runner.states())
            harness.network.isConnected = false
            advanceTimeBy(SECOND * DownloadPace.FIRST_PAUSE_SECONDS)
            runCurrent()
            assertEquals(listOf<JobState>(JobState.WaitingForNetwork), runner.states())
            harness.network.isConnected = true
        }

        assertEquals(RunOutcome.Done, run.await())
        assertEquals(8, harness.links.asked.size)
    }

    @Test
    fun aNetworkThatStaysAwayEndsTheRunForAJobThatWaitsForOne() = runTest {
        val runner = runner()
        harness.fetcher.script(book, Step.Cut("%PDF"), Step.Whole())
        runner.add(book, core)
        val run = async { runner.run() }
        runCurrent()
        harness.network.isConnected = false

        assertEquals(RunOutcome.NetworkAway, run.await())

        val waited = SECOND * DownloadPace.FIRST_PAUSE_SECONDS + MINUTE * DownloadPace.NETWORK_WAIT_MINUTES
        assertEquals(waited, currentTime)
        assertEquals(listOf<JobState>(JobState.Interrupted), runner.states())
        assertEquals(4, harness.partial(book).length())

        harness.network.isConnected = true
        assertEquals(RunOutcome.Done, runner.run())
        assertTrue(harness.shelf.isDownloaded(book))
    }

    @Test
    fun cancelingEverythingEndsTheWaitForTheNetwork() = runTest {
        val runner = runner()
        harness.network.isConnected = false
        runner.add(book, core)
        val run = async { runner.run() }
        runCurrent()

        runner.cancelAll()

        assertEquals(RunOutcome.Done, run.await())
        assertEquals(0, currentTime)
        assertTrue(runner.jobs.value.isEmpty())
    }

    @Test
    fun aStoppedRunLeavesItsFilesInterruptedWithTheirBytes() = runTest {
        val runner = runner()
        val hold = Step.Hold(bytes = "%PDF")
        harness.fetcher.script(book, hold)
        runner.add(book, core)
        val run = async { runner.run() }
        hold.reached.await()

        run.cancelAndJoin()

        assertEquals(listOf<JobState>(JobState.Interrupted), runner.states())
        assertEquals(listOf(DownloadState.Interrupted), storedStates())
        assertEquals(4, harness.partial(book).length())
        assertEquals(1, harness.starter.starts)

        assertEquals(RunOutcome.Done, runner.run())
        assertEquals(listOf(0L, 4L), harness.fetcher.lengthsAtStart)
    }

    @Test
    fun aStoppedRunWithFilesStillInLineAsksForANewRun() = runTest {
        val runner = runner()
        val scenarios = (1..6).map(harness::scenario)
        scenarios.forEach { harness.fetcher.script(it.editions[0], Step.Hold()) }
        scenarios.forEach { runner.add(it.editions[0], it) }
        val run = async { runner.run() }
        runCurrent()

        run.cancelAndJoin()

        assertEquals(List<JobState>(5) { JobState.Interrupted } + JobState.Waiting, runner.states())
        assertEquals(2, harness.starter.starts)
    }

    @Test
    fun aSecondRunWaitsForTheFirstSoThatAFileHasOneWriter() = runTest {
        val runner = runner()
        val hold = Step.Hold()
        harness.fetcher.script(book, hold)
        runner.add(book, core)
        val first = async { runner.run() }
        hold.reached.await()
        val second = async { runner.run() }
        runCurrent()
        assertFalse(second.isCompleted)

        hold.release.complete(Unit)

        assertEquals(RunOutcome.Done, first.await())
        assertEquals(RunOutcome.Done, second.await())
        assertEquals(1, harness.links.asked.size)
        assertFalse(harness.fetcher.hadTwoWritersOfOneFile)
    }

    @Test
    fun anotherProcessGoesOnWithWhatTheLastOneLeft() = runTest {
        val hold = Step.Hold(bytes = "%PDF")
        harness.fetcher.script(book, hold)
        val first = runner()
        first.add(book, core)
        val run = async { first.run() }
        hold.reached.await()
        assertEquals(listOf(DownloadState.Running), storedStates())

        // The process ends here. The next one has the same files and nothing else.
        val next = DownloadHarness(temporary)
        val runner = next.runner(StandardTestDispatcher(testScheduler))
        assertTrue(runner.jobs.value.isEmpty())
        assertTrue(runner.hasUnfinished())
        runner.resume()

        assertEquals(listOf<JobState>(JobState.Interrupted), runner.states())
        assertEquals(1, next.starter.starts)
        assertEquals(RunOutcome.Done, runner.run())
        assertEquals(listOf(4L), next.fetcher.lengthsAtStart)
        assertTrue(next.shelf.isDownloaded(next.book))
        run.cancelAndJoin()
    }

    private companion object {
        const val SECOND = 1000L
        const val MINUTE = 60 * SECOND
    }
}
