package io.github.scooper4711.scrollkeeper.library.downloads

import io.github.scooper4711.scrollkeeper.library.stored.DownloadQueue
import io.github.scooper4711.scrollkeeper.library.stored.LibraryRepository
import io.github.scooper4711.scrollkeeper.library.stored.QueuedDownload
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow

/** What a run has before it. */
internal enum class Standing { Working, Stalled, Finished }

/** How one file's try ended. `gained` is true when it left more of the file on the device than there was. */
internal sealed class TransferEnd(val gained: Boolean) {
    data object Finished : TransferEnd(true)

    /** The connection was lost, or the run was stopped. */
    class Cut(gained: Boolean) : TransferEnd(gained)

    class Failed(val message: String) : TransferEnd(false)
}

/**
 * The downloads asked for and how far each is: the one place that changes them, a step at a time and under one lock,
 * so that a file added just as a run ends is either taken by that run or asks for a new one. Every step may read or
 * write the queue's file: not for the main thread.
 *
 * `discard` deletes a download's partial file. It is called under the lock, when nothing writes that file.
 */
internal class DownloadBoard(private val repository: LibraryRepository, private val discard: (DownloadJob) -> Unit) {
    private enum class Wish { Keep, Drop, Restart }

    private class Entry(var job: DownloadJob, var wish: Wish = Wish.Keep) {
        var state: JobState
            get() = job.state
            set(value) {
                job = job.copy(state = value)
            }
    }

    val jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    val finishedCount = MutableStateFlow(0)

    private val entries = LinkedHashMap<String, Entry>()
    private val writers = HashMap<String, Job>()
    private var stored: List<QueuedDownload>? = null
    private var isRunning = false
    private var isStartAsked = false
    private var isNetworkAway = false
    private var hasGained = false

    /** Adds a download, or moves one that ended to the end of the line. True when a run must be started for it. */
    fun add(job: DownloadJob): Boolean = change {
        val entry = entries[job.packageID]
        when {
            entry == null || !entry.state.isPending -> {
                entries.remove(job.packageID)
                entries[job.packageID] = Entry(job.copy(state = waitingState()))
            }
            // Canceled a moment ago and still being written: it waits again once the writer has stopped.
            entry.wish == Wish.Drop -> entry.wish = Wish.Restart
        }
        needsStart()
    }

    /** Tries a failed or interrupted download again. True when a run must be started for it. */
    fun retry(packageID: String): Boolean = change {
        val job = entries[packageID]?.job?.takeUnless { it.state.isPending }
        job != null && add(job)
    }

    /** True when there is something a run would go on with and none is going: the app asks when it opens. */
    fun wantsRun(): Boolean = change {
        val wanted = !isRunning && hasUnfinished()
        isStartAsked = isStartAsked || wanted
        wanted
    }

    /** The job couldn't be started, so the next download asks again. */
    fun startFailed() = change { isStartAsked = false }

    /** Stops a download and takes it off the list. One that is being written goes once its writer has stopped. */
    fun cancel(packageID: String) = change { entries[packageID]?.let(::cancel) }

    /** Cancels every download that would go on by itself. What failed stays, to be read. */
    fun cancelAll() = change { entries.values.filter { it.state !is JobState.Failed }.forEach(::cancel) }

    /** Clears a download that ended from the list. */
    fun dismiss(packageID: String) = change {
        entries[packageID]?.takeUnless { it.state.isPending }?.let(::forget)
    }

    fun hasUnfinished(): Boolean = change { entries.values.any { it.state !is JobState.Failed } }

    /** A run starts: what was cut off before waits for its turn again. */
    fun beginRun() = change {
        isRunning = true
        isStartAsked = false
        hasGained = false
        entries.values.filter { it.state == JobState.Interrupted }.forEach { it.state = JobState.Waiting }
    }

    /** The next download in line, now in progress, while fewer than the most at once are. */
    fun takeNext(): DownloadJob? = change {
        val inProgress = entries.values.count { it.state is JobState.InProgress }
        entries.values.firstOrNull { it.state == JobState.Waiting }
            ?.takeIf { inProgress < DownloadPace.MAXIMUM_AT_ONCE }
            ?.also { it.state = JobState.InProgress(0.0) }?.job
    }

    /** Names the coroutine that writes a download's file, so that canceling the download stops it. */
    fun register(packageID: String, writer: Job) = change {
        writers[packageID] = writer
        if (entries[packageID]?.wish == Wish.Drop) writer.cancel()
    }

    /** Steps smaller than one percent are dropped: the network reports far more often than a screen needs. */
    fun progress(packageID: String, fraction: Double) = change {
        val entry = entries[packageID] ?: return@change
        val shown = (entry.state as? JobState.InProgress)?.fraction ?: return@change
        if (fraction >= 1 || fraction - shown >= SMALLEST_STEP) {
            entry.state = JobState.InProgress(fraction.coerceIn(0.0, 1.0))
        }
    }

    /** A download's writer has stopped, however it ended. */
    fun settle(packageID: String, end: TransferEnd) = change {
        writers.remove(packageID)
        hasGained = hasGained || end.gained
        val entry = entries[packageID] ?: return@change
        val wish = entry.wish.also { entry.wish = Wish.Keep }
        when {
            end is TransferEnd.Finished -> {
                entries.remove(packageID)
                finishedCount.value += 1
            }
            wish == Wish.Drop -> forget(entry)
            wish == Wish.Restart -> entry.state = waitingState()
            end is TransferEnd.Failed -> entry.state = JobState.Failed(end.message)
            else -> entry.state = JobState.Interrupted
        }
    }

    /**
     * What the run has before it. When nothing is left the run has ended, in this same step: a download added after
     * it asks for a new run, and one added before it was seen here.
     */
    fun standing(): Standing = change {
        when {
            entries.values.any { it.state is JobState.InProgress } -> Standing.Working
            hasUnfinished() -> Standing.Stalled
            else -> Standing.Finished.also { isRunning = false }
        }
    }

    /** True when a file gained bytes or was finished since this was last asked. */
    fun takeGained(): Boolean = change { hasGained.also { hasGained = false } }

    /** The run starts waiting for the network, and the downloads show it. */
    fun networkAway() = change {
        isNetworkAway = true
        entries.values.filter { it.state == JobState.Waiting || it.state == JobState.Interrupted }
            .forEach { it.state = JobState.WaitingForNetwork }
    }

    /** The run has stopped waiting for the network, whether or not it is back. */
    fun networkWaitOver() = change {
        isNetworkAway = false
        entries.values.filter { it.state == JobState.WaitingForNetwork }.forEach { it.state = JobState.Waiting }
    }

    /** What was cut off waits for its turn again. */
    fun resumeInterrupted() = change {
        entries.values.filter { it.state == JobState.Interrupted }.forEach { it.state = JobState.Waiting }
    }

    /** Ends a run that leaves downloads behind, which then count as interrupted until the next run. */
    fun endRun() = change {
        isRunning = false
        entries.values.filter { it.state == JobState.Waiting }.forEach { it.state = JobState.Interrupted }
    }

    /**
     * Ends a run that gives up, unless a download was added in the meantime, which deserves its try: then false.
     */
    fun giveUp(): Boolean = change {
        val isOver = entries.values.none { it.state == JobState.Waiting }
        if (isOver) isRunning = false
        isOver
    }

    /**
     * A run is over, however it ended. True when it was stopped from outside with downloads still waiting, one of
     * which may have been added while it stopped: a new run must be asked for, or that one would wait for nothing.
     */
    fun stopRun(): Boolean = change {
        val wasStopped = isRunning
        isRunning = false
        wasStopped && entries.values.any { it.state == JobState.Waiting } && needsStart()
    }

    private fun waitingState(): JobState = if (isNetworkAway) JobState.WaitingForNetwork else JobState.Waiting

    private fun needsStart(): Boolean {
        if (isRunning || isStartAsked) return false
        isStartAsked = true
        return true
    }

    private fun cancel(entry: Entry) {
        if (entry.state is JobState.InProgress) {
            entry.wish = Wish.Drop
            writers[entry.job.packageID]?.cancel()
        } else {
            forget(entry)
        }
    }

    private fun forget(entry: Entry) {
        entries.remove(entry.job.packageID)
        discard(entry.job)
    }

    private fun <T> change(step: () -> T): T = synchronized(this) {
        if (stored == null) load()
        step().also { publish() }
    }

    private fun load() {
        val queue = repository.loadQueue()
        queue.afterRestart().items.forEach { entries[it.packageID] = Entry(DownloadJob.restored(it)) }
        stored = queue.items
    }

    private fun publish() {
        jobs.value = entries.values.map { it.job }
        val queue = jobs.value.map { it.stored() }
        if (queue == stored) return
        try {
            repository.updateQueue { DownloadQueue(queue) }
            stored = queue
        } catch (_: IOException) {
            // The list in memory is the one that counts. The file is written again at the next change; until then a
            // new process would go on with an older list, which costs a download at most.
        }
    }

    private companion object {
        const val SMALLEST_STEP = 0.01
    }
}
