package io.github.scooper4711.scrollkeeper.library.downloads

import io.github.scooper4711.scrollkeeper.library.stored.LibraryRepository
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Job
import org.junit.jupiter.api.io.TempDir

/** The steps that a test of the whole runner can't reach one at a time. */
class DownloadBoardTest {
    @TempDir
    lateinit var temporary: File

    private val discarded = mutableListOf<String>()
    private val repository by lazy { LibraryRepository(File(temporary, "data")) }
    private val board by lazy { DownloadBoard(repository) { discarded += it.packageID } }

    private fun job(packageID: String) = DownloadJob(packageID, "PZO1E", "Core Rules PDF", JobState.Waiting)

    private fun states(): List<JobState> = board.jobs.value.map { it.state }

    @Test
    fun aDownloadCanceledAndAddedAgainWaitsOnceItsWriterHasStopped() {
        board.add(job("a"))
        board.beginRun()
        val writer = Job()
        board.register(checkNotNull(board.takeNext()).packageID, writer)

        board.cancel("a")
        assertTrue(writer.isCancelled)
        assertEquals(listOf<JobState>(JobState.InProgress(0.0)), states())
        assertFalse(board.add(job("a")))
        board.settle("a", TransferEnd.Cut(gained = false))

        assertEquals(listOf<JobState>(JobState.Waiting), states())
        assertTrue(discarded.isEmpty())
    }

    @Test
    fun aWriterNamedAfterItsDownloadWasCanceledIsStoppedAtOnce() {
        board.add(job("a"))
        board.beginRun()
        board.takeNext()
        board.cancel("a")
        val writer = Job()

        board.register("a", writer)
        board.settle("a", TransferEnd.Failed("refused"))

        assertTrue(writer.isCancelled)
        assertTrue(board.jobs.value.isEmpty())
        assertEquals(listOf("a"), discarded)
    }

    @Test
    fun aFileThatArrivedStaysEvenWhenItWasCanceledAtTheEnd() {
        board.add(job("a"))
        board.beginRun()
        board.takeNext()
        board.cancel("a")

        board.settle("a", TransferEnd.Finished)
        board.settle("gone", TransferEnd.Finished)

        assertTrue(board.jobs.value.isEmpty())
        assertTrue(discarded.isEmpty())
        assertEquals(1, board.finishedCount.value)
        assertTrue(board.takeGained())
        assertFalse(board.takeGained())
    }

    @Test
    fun aRunDoesNotGiveUpOnADownloadAddedInTheMeantime() {
        board.add(job("a"))
        board.beginRun()
        board.takeNext()
        board.settle("a", TransferEnd.Cut(gained = false))
        assertEquals(Standing.Stalled, board.standing())

        assertFalse(board.add(job("b")))
        assertFalse(board.giveUp())
        board.cancel("b")
        assertTrue(board.giveUp())

        assertTrue(board.add(job("c")))
    }

    @Test
    fun progressOfADownloadThatIsNotRunningIsDropped() {
        board.add(job("a"))
        board.progress("a", 0.5)
        board.progress("gone", 0.5)
        assertEquals(listOf<JobState>(JobState.Waiting), states())
        assertNull(board.jobs.value.firstOrNull { it.state is JobState.InProgress })
    }

    @Test
    fun theListGoesOnWhenTheQueueCannotBeWritten() {
        // A file where the folder should be: nothing can be written below it.
        File(temporary, "blocked").writeText("x")
        val unwritable = DownloadBoard(LibraryRepository(File(temporary, "blocked"))) {}

        assertTrue(unwritable.add(job("a")))
        unwritable.beginRun()

        assertEquals(JobState.InProgress(0.0), unwritable.takeNext()?.state)
        assertEquals(Standing.Working, unwritable.standing())
    }
}
