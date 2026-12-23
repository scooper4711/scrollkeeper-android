package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.models.LibrarySource

/** A store's sync, running or last run (`SyncProgress`). */
data class SyncProgress(
    val source: LibrarySource = LibrarySource.Paizo,
    val isRunning: Boolean = false,
    val fetched: Int = 0,
    val total: Int = 0,
    /** Why the last sync stopped early; empty when it did not. */
    val failure: String = "",
    /** A refresh checks pages until one holds nothing new, so it can't tell how far it has to go. */
    val isRefresh: Boolean = false,
    val pagesChecked: Int = 0,
    val newDownloads: Int = 0
) {
    /** What a running sync has done so far. */
    val status: String
        get() = when {
            isRefresh -> refreshStatus()
            total > 0 -> "Loading your ${source.label} library: $fetched of $total downloads listed"
            else -> listingStatus()
        }

    /** How far a sync is that knows how far it has to go. */
    val progress: Progress
        get() = if (isRefresh || total <= 0) Progress.Unknown else Progress.Known(fraction(fetched, total))

    private fun refreshStatus(): String {
        if (pagesChecked <= 0) return "Checking ${source.label} for new titles\u2026"
        val found = if (newDownloads == 1) "1 new download" else "$newDownloads new downloads"
        return "Checking ${source.label} for new titles: ${pages()} checked, $found so far\u2026"
    }

    /** For a full sync whose store gives no total to show it against. */
    private fun listingStatus(): String {
        if (pagesChecked <= 0) return "Signing in and asking ${source.label} for your library\u2026"
        val listed = if (fetched == 1) "1 download" else "$fetched downloads"
        return "Loading your ${source.label} library: $listed listed, ${pages()} read\u2026"
    }

    private fun pages(): String = if (pagesChecked == 1) "1 page" else "$pagesChecked pages"
}

/** How many of the titles that lacked a cover or a summary have been asked about (`ArtworkProgress`). */
data class ArtworkProgress(val done: Int = 0, val total: Int = 0) {
    val isRunning: Boolean
        get() = done < total
    val status: String
        get() = "Artwork and summaries: $done of $total titles"
    val progress: Progress
        get() = Progress.Known(fraction(done, total))
}

/** What a progress bar shows. */
sealed interface Progress {
    /** Nothing runs, so there is no bar. */
    data object None : Progress

    /** Something runs, and nobody knows how long. */
    data object Unknown : Progress

    /** `fraction` of it is done, 0 to 1. */
    data class Known(val fraction: Float) : Progress
}

private fun fraction(done: Int, total: Int): Float = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
