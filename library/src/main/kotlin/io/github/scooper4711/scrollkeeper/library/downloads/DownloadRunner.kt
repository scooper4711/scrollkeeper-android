package io.github.scooper4711.scrollkeeper.library.downloads

import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The downloads of this app: the list a screen shows and changes, and the run that empties it, a few files at a time.
 * The run is called by a background job, so that it goes on with the screen off; adding a file starts that job
 * through `DownloadParts.starter` when no run is going. There is one runner per process, and so one writer per file.
 *
 * What the Apple app does when the user comes back to it happens here by itself: a run that loses its connections
 * waits for the network or pauses, and then tries again with what it has, for as long as `DownloadPace` allows.
 */
class DownloadRunner(private val parts: DownloadParts, private val io: CoroutineDispatcher = Dispatchers.IO) {
    private val board = DownloadBoard(parts.repository, ::discardPartial)
    private val transfer = FileTransfer(parts)
    private val oneRun = Mutex()

    /** Told of every change that the run may have to look at. One telling is kept while the run is busy. */
    private val changes = Channel<Unit>(Channel.CONFLATED)

    /** Every download that is running, waiting, interrupted or has failed, in the order they were asked for. */
    val jobs: StateFlow<List<DownloadJob>> = board.jobs.asStateFlow()

    /** How many downloads this process has finished: a change tells a screen to look at the shelf again. */
    val finishedCount: StateFlow<Int> = board.finishedCount.asStateFlow()

    /** Downloads the edition unless it is already on its way. Adding it twice is one download. */
    suspend fun add(edition: Edition, title: LibraryTitle) = startingIfAsked {
        board.add(DownloadJob(edition.id, title.id, edition.entitlement.displayName, JobState.Waiting))
    }

    /** Tries a failed or interrupted download again. */
    suspend fun retry(packageID: String) = startingIfAsked { board.retry(packageID) }

    /** Goes on with what an earlier process or run left. The app calls it when it opens, which also fills `jobs`. */
    suspend fun resume() = startingIfAsked { board.wantsRun() }

    /** Stops a running download, or takes any other out of the list. Its partial file is deleted. */
    suspend fun cancel(packageID: String) = changing { board.cancel(packageID) }

    /** Cancels every download but those that failed. */
    suspend fun cancelAll() = changing { board.cancelAll() }

    /** Clears a failed or interrupted download from the list. */
    suspend fun dismiss(packageID: String) = changing { board.dismiss(packageID) }

    /** True when a run would find something to do. */
    suspend fun hasUnfinished(): Boolean = withContext(io) { board.hasUnfinished() }

    /**
     * Downloads what is in the list until nothing is left that a run can do. Called by the background job, and by
     * nothing else; a second call waits for the first to end. Canceling it stops the files where they are: their
     * bytes stay, and the next run goes on with them.
     */
    suspend fun run(): RunOutcome = withContext(io) {
        oneRun.withLock {
            try {
                coroutineScope { emptyTheList(this) }
            } finally {
                if (board.stopRun()) startRun()
            }
        }
    }

    private suspend fun emptyTheList(scope: CoroutineScope): RunOutcome {
        val idleTries = IdleTries()
        board.beginRun()
        while (true) {
            val isConnected = parts.network.isConnected
            if (isConnected) startWaitingFiles(scope)
            when (board.standing()) {
                Standing.Finished -> return RunOutcome.Done
                Standing.Working -> changes.receive()
                Standing.Stalled -> if (isConnected) {
                    if (!triesAgain(idleTries)) return RunOutcome.GaveUp
                } else if (!networkReturns(idleTries)) {
                    return RunOutcome.NetworkAway
                }
            }
        }
    }

    /** False when enough tries in a row brought nothing, and the run gives up. */
    private suspend fun triesAgain(idleTries: IdleTries): Boolean {
        if (idleTries.ended(board.takeGained()) && board.giveUp()) return false
        pause(idleTries.pauseSeconds)
        return true
    }

    /** False when the network stayed away, and the run ends. */
    private suspend fun networkReturns(idleTries: IdleTries): Boolean {
        idleTries.networkWasAway()
        if (waitForNetwork()) return true
        board.endRun()
        return false
    }

    private fun startWaitingFiles(scope: CoroutineScope) {
        while (true) {
            val job = board.takeNext() ?: return
            // Lazy, so that the board knows the writer before it writes: a cancel in between still stops it.
            val writer = scope.launch(start = CoroutineStart.LAZY) { download(job) }
            board.register(job.packageID, writer)
            writer.start()
        }
    }

    private suspend fun download(job: DownloadJob) {
        var end: TransferEnd = TransferEnd.Cut(gained = false)
        try {
            end = transfer.run(job) { board.progress(job.packageID, it) }
        } finally {
            board.settle(job.packageID, end)
            changes.trySend(Unit)
        }
    }

    /** Waits before the next try, or until the user changes something, and then lets what was cut off try again. */
    private suspend fun pause(seconds: Long) {
        withTimeoutOrNull(TimeUnit.SECONDS.toMillis(seconds)) { changes.receive() }
        board.resumeInterrupted()
    }

    /** False when the network stayed away for as long as a run waits for it. */
    private suspend fun waitForNetwork(): Boolean = coroutineScope {
        board.networkAway()
        val watcher = launch {
            parts.network.awaitConnected()
            changes.trySend(Unit)
        }
        try {
            withTimeoutOrNull(TimeUnit.MINUTES.toMillis(DownloadPace.NETWORK_WAIT_MINUTES)) {
                while (!parts.network.isConnected && board.hasUnfinished()) changes.receive()
            } != null
        } finally {
            watcher.cancel()
            board.networkWaitOver()
        }
    }

    private suspend fun startingIfAsked(change: () -> Boolean) = withContext(io) {
        val needsRun = change()
        changes.trySend(Unit)
        if (needsRun) startRun()
    }

    private fun startRun() = try {
        parts.starter.startRun()
    } catch (error: RuntimeException) {
        board.startFailed()
        throw error
    }

    private suspend fun changing(change: () -> Unit) = withContext(io) {
        change()
        changes.trySend(Unit)
    }

    /**
     * A download leaves the list for good, with the bytes it had so far. Those of a title that has left the library
     * stay: the shelf lists no partial file as a book.
     */
    private fun discardPartial(job: DownloadJob) {
        val owned = parts.library.find(job) ?: return
        parts.fetcher.discard(parts.shelf.placeFor(owned.edition, owned.title).partial)
    }
}
