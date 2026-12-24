package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.store.ArtworkProgress
import io.github.scooper4711.scrollkeeper.library.store.SyncProgress

/** What a running sync has done so far, in words. */
internal val SyncProgress.status: String
    get() = when {
        isRefresh -> refreshStatus()
        total > 0 -> "Loading your ${source.label} library: $fetched of $total downloads listed"
        else -> listingStatus()
    }

/** How far a sync is that knows how far it has to go. */
internal val SyncProgress.progress: Progress
    get() = if (isRefresh || total <= 0) Progress.Unknown else Progress.Known(fraction(fetched, total))

internal val ArtworkProgress.status: String
    get() = "Artwork and summaries: $done of $total titles"

internal val ArtworkProgress.progress: Progress
    get() = Progress.Known(fraction(done, total))

private fun SyncProgress.refreshStatus(): String {
    if (pagesChecked <= 0) return "Checking ${source.label} for new titles\u2026"
    val found = if (newDownloads == 1) "1 new download" else "$newDownloads new downloads"
    return "Checking ${source.label} for new titles: ${pages()} checked, $found so far\u2026"
}

/** For a full sync whose store gives no total to show it against. */
private fun SyncProgress.listingStatus(): String {
    if (pagesChecked <= 0) return "Signing in and asking ${source.label} for your library\u2026"
    val listed = if (fetched == 1) "1 download" else "$fetched downloads"
    return "Loading your ${source.label} library: $listed listed, ${pages()} read\u2026"
}

private fun SyncProgress.pages(): String = if (pagesChecked == 1) "1 page" else "$pagesChecked pages"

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
