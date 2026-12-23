package io.github.scooper4711.scrollkeeper.library.stored

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How far a download in the queue has come. */
@Serializable
enum class DownloadState {
    @SerialName("waiting")
    Waiting,

    @SerialName("running")
    Running,

    /** The app ended, or the connection was lost, before it was done. */
    @SerialName("interrupted")
    Interrupted,

    @SerialName("failed")
    Failed
}

/** A download asked for. It holds neither the link nor the customer's number: both are asked for when it starts. */
@Serializable
data class QueuedDownload(
    val packageID: String,
    val titleID: String,
    val name: String,
    val state: DownloadState,
    /** Why it failed, in words for the user; empty in every other state. */
    val failure: String = ""
)

/** The downloads asked for and not done, in the order they were asked for, `queue.json`. */
@Serializable
data class DownloadQueue(val items: List<QueuedDownload> = emptyList()) {
    /** The queue as it is after the process ended: what was running then isn't anymore. */
    fun afterRestart(): DownloadQueue = DownloadQueue(
        items.map { if (it.state == DownloadState.Running) it.copy(state = DownloadState.Interrupted) else it }
    )
}
