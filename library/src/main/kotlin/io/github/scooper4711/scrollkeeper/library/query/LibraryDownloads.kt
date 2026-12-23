package io.github.scooper4711.scrollkeeper.library.query

import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle

/** Which titles have files on disk, and which of those Paizo has updated since, by title ID. */
data class LibraryDownloads(
    /** Titles with at least one file downloaded. */
    val downloaded: Set<String> = emptySet(),
    /** Titles with a download that is older than Paizo's current file. */
    val outdated: Set<String> = emptySet()
)

/** Which titles to keep by the state of their downloads. */
enum class DownloadFilter(val label: String) {
    Downloaded("Downloaded"),
    NotDownloaded("Not Downloaded"),
    UpdateAvailable("Update Available");

    fun matches(title: LibraryTitle, downloads: LibraryDownloads): Boolean = when (this) {
        Downloaded -> title.id in downloads.downloaded
        NotDownloaded -> title.id !in downloads.downloaded
        UpdateAvailable -> title.id in downloads.outdated
    }
}
