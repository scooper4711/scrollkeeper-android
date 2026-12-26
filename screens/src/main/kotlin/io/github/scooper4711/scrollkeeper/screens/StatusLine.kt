package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.store.ArtworkProgress
import io.github.scooper4711.scrollkeeper.library.store.LibraryState
import io.github.scooper4711.scrollkeeper.library.store.SyncProgress

/** One line of the status bar (`SyncStatusBar`). */
data class StatusLine(
    val text: String,
    val progress: Progress = Progress.None,
    val canStop: Boolean = false,
    val isFailure: Boolean = false,
    /** True when a button leads to the accounts, where the user can do something about the failure. */
    val leadsToAccounts: Boolean = false
) {
    companion object {
        /** The sync while it runs or after it failed, and the artwork while it is fetched. None: no bar. */
        fun of(library: LibraryState): List<StatusLine> = syncLines(library.sync) + artworkLines(library.artwork)

        private fun syncLines(sync: SyncProgress): List<StatusLine> = when {
            sync.isRunning -> listOf(StatusLine(sync.status, sync.progress, canStop = true))
            sync.failure.isNotEmpty() ->
                listOf(StatusLine(sync.failure, isFailure = true, leadsToAccounts = sync.leadsToAccounts))
            else -> emptyList()
        }

        private fun artworkLines(artwork: ArtworkProgress): List<StatusLine> =
            if (artwork.isRunning) listOf(StatusLine(artwork.status, artwork.progress)) else emptyList()
    }
}
