package io.github.scooper4711.scrollkeeper.library.downloads

import io.github.scooper4711.scrollkeeper.library.stored.DownloadState
import io.github.scooper4711.scrollkeeper.library.stored.QueuedDownload
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadTypesTest {
    private fun job(state: JobState) = DownloadJob("pkg", "PZO1E", "Core Rules PDF", state)

    private fun queued(state: DownloadState, failure: String = "") =
        QueuedDownload("pkg", "PZO1E", "Core Rules PDF", state, failure)

    @Test
    fun aJobIsStoredWithoutWhatOnlyLastsAsLongAsTheProcess() {
        assertEquals(queued(DownloadState.Waiting), job(JobState.Waiting).stored())
        assertEquals(queued(DownloadState.Running), job(JobState.InProgress(0.4)).stored())
        assertEquals(queued(DownloadState.Interrupted), job(JobState.Interrupted).stored())
        assertEquals(queued(DownloadState.Interrupted), job(JobState.WaitingForNetwork).stored())
        assertEquals(queued(DownloadState.Failed, "refused"), job(JobState.Failed("refused")).stored())
    }

    @Test
    fun whatWasRunningWhenTheProcessEndedGoesOnByItself() {
        assertEquals(job(JobState.Waiting), DownloadJob.restored(queued(DownloadState.Waiting)))
        assertEquals(job(JobState.Interrupted), DownloadJob.restored(queued(DownloadState.Running)))
        assertEquals(job(JobState.Interrupted), DownloadJob.restored(queued(DownloadState.Interrupted)))
        assertEquals(job(JobState.Failed("refused")), DownloadJob.restored(queued(DownloadState.Failed, "refused")))
    }

    @Test
    fun pendingIsWhatGoesOnWithoutTheUser() {
        val pending = listOf(JobState.Waiting, JobState.InProgress(0.0), JobState.WaitingForNetwork)
        assertTrue(pending.all { it.isPending })
        assertFalse(JobState.Interrupted.isPending)
        assertFalse(JobState.Failed("refused").isPending)
    }

    @Test
    fun aLinkShowsItsStoreAndNeverItsAddress() {
        val address = "https://files.example/book.pdf?signature=abc"
        val link = DownloadLink(address, "Paizo")
        assertEquals("DownloadLink(Paizo)", link.toString())
        assertEquals("", link.checksum)
        assertEquals("(the download link) timed out", link.hiddenIn("$address timed out"))
        assertEquals("timed out", DownloadLink("", "Paizo").hiddenIn("timed out"))
    }

    @Test
    fun errorsKeepNoCauseThatCouldHoldAnAddress() {
        assertNull(ConnectionLost().cause)
        assertEquals("The connection was lost.", ConnectionLost().message)
        assertEquals("refused", DownloadFailure("refused").message)
    }

    @Test
    fun aFullDiskIsKnownByItsWordsAlsoInACause() {
        assertTrue(FailureWords.isFullDisk(IOException("write failed: ENOSPC (No space left on device)")))
        assertTrue(FailureWords.isFullDisk(IOException("There is not enough space on the disk")))
        assertTrue(FailureWords.isFullDisk(IllegalStateException("copy", IOException("no space left on device"))))
        assertFalse(FailureWords.isFullDisk(IOException()))
        assertFalse(FailureWords.isFullDisk(IOException("Permission denied")))
    }

    @Test
    fun idleTriesAreCountedInARowAndThePauseDoubles() {
        val tries = IdleTries()
        assertEquals(30, tries.pauseSeconds)
        assertFalse(tries.ended(gained = false))
        assertEquals(30, tries.pauseSeconds)
        assertFalse(tries.ended(gained = false))
        assertEquals(60, tries.pauseSeconds)
        assertFalse(tries.ended(gained = true))
        assertEquals(30, tries.pauseSeconds)
        repeat(4) { assertFalse(tries.ended(gained = false)) }
        assertEquals(240, tries.pauseSeconds)
        assertTrue(tries.ended(gained = false))
    }

    @Test
    fun aTryThatTheMissingNetworkExplainsIsTakenBack() {
        val tries = IdleTries()
        repeat(4) { tries.ended(gained = false) }
        tries.networkWasAway()
        tries.networkWasAway()
        assertFalse(tries.ended(gained = false))
        assertTrue(tries.ended(gained = false))

        val progressing = IdleTries()
        progressing.ended(gained = true)
        progressing.networkWasAway()
        assertEquals(30, progressing.pauseSeconds)
    }
}
