package io.github.scooper4711.scrollkeeper.library.downloads

import kotlin.math.roundToInt

/** What the notification of the background job says while a run is going. */
data class DownloadNotice(
    val title: String,
    val text: String,
    /** How far the files are that the run goes on with, together; 0 while none is being fetched. */
    val percent: Int,
    /** True while files arrive, so that `percent` means something. */
    val showsProgress: Boolean
) {
    companion object {
        /** The name of the notification's channel in the system's settings. */
        const val CHANNEL_NAME = "Downloads"

        /** The notification's button. */
        const val CANCEL_ALL = "Cancel All"

        private const val WHOLE = 100

        fun of(jobs: List<DownloadJob>): DownloadNotice {
            val unfinished = jobs.filter { it.state !is JobState.Failed }
            val fractions = unfinished.map { (it.state as? JobState.InProgress)?.fraction ?: 0.0 }
            val running = unfinished.filter { it.state is JobState.InProgress }
            return when {
                unfinished.any { it.state == JobState.WaitingForNetwork } -> waitingForNetwork(unfinished.size)
                running.isEmpty() -> DownloadNotice("Downloads interrupted", "Trying again in a moment.", 0, false)
                else -> DownloadNotice(
                    title = if (unfinished.size == 1) "Downloading 1 file" else "Downloading ${unfinished.size} files",
                    text = names(running.first().name, unfinished.size - 1),
                    percent = (fractions.average() * WHOLE).roundToInt(),
                    showsProgress = true
                )
            }
        }

        private fun waitingForNetwork(count: Int): DownloadNotice {
            val downloads = if (count == 1) "1 download goes" else "$count downloads go"
            return DownloadNotice("Waiting for the network", "$downloads on when it is back.", 0, false)
        }

        private fun names(first: String, others: Int): String = if (others == 0) first else "$first and $others more"
    }
}
