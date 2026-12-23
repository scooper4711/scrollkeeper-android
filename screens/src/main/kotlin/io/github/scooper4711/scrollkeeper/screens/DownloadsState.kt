package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.stored.DownloadState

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
        private const val INTERRUPTED = "Interrupted. It resumes by itself when the connection returns."

        internal fun of(job: DownloadJob): DownloadRow {
            val state = job.download.state
            return DownloadRow(
                packageID = job.download.packageID,
                name = job.download.name,
                progress = if (state == DownloadState.Running) Progress.Known(job.fraction) else Progress.None,
                status = when (state) {
                    DownloadState.Running -> ""
                    DownloadState.Waiting -> "Waiting"
                    DownloadState.Interrupted -> INTERRUPTED
                    DownloadState.Failed -> job.download.failure
                },
                isFailure = state == DownloadState.Failed,
                retryLabel = when {
                    job.isPending -> ""
                    state == DownloadState.Interrupted -> "Resume"
                    else -> "Retry"
                },
                isPending = job.isPending
            )
        }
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
        get() = "Up to $AT_A_TIME files download at a time; the rest wait."

    companion object {
        /** At most this many downloads run at once, to go easy on the store's servers. */
        const val AT_A_TIME = 5

        internal fun of(library: LibraryState) = DownloadsState(library.jobs.map(DownloadRow::of))
    }
}
