package io.github.scooper4711.scrollkeeper.library.downloads

import kotlin.test.Test
import kotlin.test.assertEquals

class DownloadNoticeTest {
    private fun job(name: String, state: JobState) = DownloadJob("pkg-$name", "PZO1E", name, state)

    @Test
    fun oneFileIsNamedWithItsProgress() {
        val notice = DownloadNotice.of(listOf(job("Core Rules PDF", JobState.InProgress(0.254))))
        assertEquals(DownloadNotice("Downloading 1 file", "Core Rules PDF", 25, true), notice)
    }

    @Test
    fun severalFilesAreCountedAndTheirProgressIsShared() {
        val jobs = listOf(
            job("Failed PDF", JobState.Failed("refused")),
            job("Waiting PDF", JobState.Waiting),
            job("Core Rules PDF", JobState.InProgress(0.5)),
            job("Flip-Mat PDF", JobState.InProgress(1.0)),
            job("Interrupted PDF", JobState.Interrupted)
        )
        val notice = DownloadNotice.of(jobs)
        assertEquals(DownloadNotice("Downloading 4 files", "Core Rules PDF and 3 more", 38, true), notice)
    }

    @Test
    fun waitingForTheNetworkSaysSo() {
        val one = listOf(job("Core Rules PDF", JobState.WaitingForNetwork))
        val two = one + job("Flip-Mat PDF", JobState.WaitingForNetwork)
        assertEquals(
            DownloadNotice("Waiting for the network", "1 download goes on when it is back.", 0, false),
            DownloadNotice.of(one)
        )
        assertEquals("2 downloads go on when it is back.", DownloadNotice.of(two).text)
    }

    @Test
    fun betweenTwoTriesNothingIsInProgress() {
        val paused = DownloadNotice("Downloads interrupted", "Trying again in a moment.", 0, false)
        assertEquals(paused, DownloadNotice.of(listOf(job("Core Rules PDF", JobState.Interrupted))))
        assertEquals(paused, DownloadNotice.of(emptyList()))
    }

    @Test
    fun theButtonAndTheChannelHaveTheListsWords() {
        assertEquals("Cancel All", DownloadNotice.CANCEL_ALL)
        assertEquals("Downloads", DownloadNotice.CHANNEL_NAME)
    }
}
