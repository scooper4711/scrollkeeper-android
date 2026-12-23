package io.github.scooper4711.scrollkeeper.library.downloads

import io.github.scooper4711.scrollkeeper.library.stored.DownloadState
import io.github.scooper4711.scrollkeeper.library.stored.QueuedDownload

/** How far one download has come, as the downloads list shows it. */
sealed interface JobState {
    /** True while the download is running or will go on without the user: it can be canceled, not dismissed. */
    val isPending: Boolean
        get() = this !is Interrupted && this !is Failed

    /** Queued behind the downloads that are running, or until the run starts. */
    data object Waiting : JobState

    data class InProgress(val fraction: Double) : JobState

    /** The device has no network. The run waits for it, for a while, and then goes on by itself. */
    data object WaitingForNetwork : JobState

    /** Cut off by a lost connection or by the app being stopped. Its bytes stay, and the next run goes on with it. */
    data object Interrupted : JobState

    /** Ended for a reason that trying again by itself won't change. `message` says why, in words for the user. */
    data class Failed(val message: String) : JobState
}

/** One download as the downloads list shows it. */
data class DownloadJob(val packageID: String, val titleID: String, val name: String, val state: JobState) {
    /** As the queue's file keeps it: without how far it is, and without what only lasts as long as the process. */
    internal fun stored(): QueuedDownload = when (state) {
        JobState.Waiting -> queued(DownloadState.Waiting)
        is JobState.InProgress -> queued(DownloadState.Running)
        JobState.WaitingForNetwork, JobState.Interrupted -> queued(DownloadState.Interrupted)
        is JobState.Failed -> queued(DownloadState.Failed).copy(failure = state.message)
    }

    private fun queued(state: DownloadState) = QueuedDownload(packageID, titleID, name, state)

    internal companion object {
        /**
         * A download as it is when the process starts. Nothing runs then, so what the file calls running was cut off
         * when the last process ended; the next run goes on with it.
         */
        fun restored(stored: QueuedDownload): DownloadJob {
            val state = when (stored.state) {
                DownloadState.Waiting -> JobState.Waiting
                DownloadState.Running, DownloadState.Interrupted -> JobState.Interrupted
                DownloadState.Failed -> JobState.Failed(stored.failure)
            }
            return DownloadJob(stored.packageID, stored.titleID, stored.name, state)
        }
    }
}
