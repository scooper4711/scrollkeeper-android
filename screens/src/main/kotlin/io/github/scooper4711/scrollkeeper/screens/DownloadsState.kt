package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.downloads.DownloadJob
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadPace
import io.github.scooper4711.scrollkeeper.library.downloads.JobState
import io.github.scooper4711.scrollkeeper.library.store.LibraryState

/** One download in the list: its bar or its state in words, and its buttons (`DownloadJobRow`). */
data class DownloadRow(
    val packageID: String,
    val name: String,
    val progress: Progress,
    /** What is said under the name; empty while a bar shows how far it is. */
    val status: String,
    val isFailure: Boolean,
    /** "Resume" or "Retry"; empty while the download is on its way. */
    val retryLabel: String,
    /** True while the button at the end cancels; it takes the row off the list otherwise. */
    val isPending: Boolean
) {
    /** What the button at the end does, in words. */
    val endLabel: String
        get() = if (isPending) "Cancel this download" else "Remove from the list"

    companion object {
        private const val INTERRUPTED = "Interrupted. It resumes when the connection returns or you open " +
            "Scrollkeeper again."

        internal fun of(job: DownloadJob): DownloadRow {
            val state = job.state
            return DownloadRow(
                packageID = job.packageID,
                name = job.name,
                progress = progress(state),
                status = when (state) {
                    is JobState.InProgress -> ""
                    JobState.Waiting -> "Waiting"
                    JobState.WaitingForNetwork -> "Waiting for the network"
                    JobState.Interrupted -> INTERRUPTED
                    is JobState.Failed -> state.message
                },
                isFailure = state is JobState.Failed,
                retryLabel = when {
                    state.isPending -> ""
                    state == JobState.Interrupted -> "Resume"
                    else -> "Retry"
                },
                isPending = state.isPending
            )
        }

        private fun progress(state: JobState): Progress =
            if (state is JobState.InProgress) Progress.Known(state.fraction.toFloat()) else Progress.None
    }
}

/** The downloads list and the button that opens it (`DownloadsButton`, `DownloadsList`). */
data class DownloadsState(val rows: List<DownloadRow> = emptyList()) {
    /** How many are running or waiting; the button shows it when there are any. */
    val pendingCount: Int
        get() = rows.count { it.isPending }

    val canCancelAll: Boolean
        get() = pendingCount > 0

    val buttonName: String
        get() = if (pendingCount > 0) "Downloads, $pendingCount in progress" else "Downloads"

    val note: String
        get() = "Up to ${DownloadPace.MAXIMUM_AT_ONCE} files download at a time; the rest wait."

    companion object {
        internal fun of(library: LibraryState) = DownloadsState(library.jobs.map(DownloadRow::of))
    }
}
