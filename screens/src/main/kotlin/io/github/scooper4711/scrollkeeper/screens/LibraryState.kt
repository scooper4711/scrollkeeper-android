package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.query.LibraryDownloads
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.stored.DownloadState
import io.github.scooper4711.scrollkeeper.library.stored.LibraryView
import io.github.scooper4711.scrollkeeper.library.stored.QueuedDownload
import io.github.scooper4711.scrollkeeper.library.stored.UserDataFile
import java.io.File
import java.time.Instant

/**
 * Everything the screens show of the library. The store fills it and hands on a new one at each change; what the user
 * searches for and which page is open is `LibraryBrowser`'s, not the store's.
 *
 * `titles` keeps its instances while nothing about them changed (`EntitlementGrouper` reuses them), so comparing two
 * states is cheap.
 */
data class LibraryState(
    /** True once the stored library and the account have been read. */
    val isLoaded: Boolean = false,
    /** Every title, in any order. */
    val titles: List<LibraryTitle> = emptyList(),
    /** The books on this device, by package ID. */
    val books: Map<String, BookOnDevice> = emptyMap(),
    /** The SKUs of the titles whose cover is on this device. */
    val covers: Set<String> = emptySet(),
    /** Every download that is running, waiting, interrupted or failed, in the order they were asked for. */
    val jobs: List<DownloadJob> = emptyList(),
    val account: AccountState = AccountState.SignedOut,
    /** True while this is the demo library. */
    val isDemo: Boolean = false,
    val sync: SyncProgress = SyncProgress(),
    val artwork: ArtworkProgress = ArtworkProgress(),
    val view: LibraryView = LibraryView.Covers,
    val sort: LibrarySort = LibrarySort(),
    /** When Paizo was last asked whether downloaded files have been updated; null when never. */
    val lastUpdateCheck: Instant? = null,
    /** The user's own files that are there but can't be read. */
    val unreadableFiles: Set<UserDataFile> = emptySet(),
    /** True while the user should hear about them: at launch, and after a change that was refused. */
    val showsUnreadableNotice: Boolean = false,
    /** True once the user has read that removing the app removes the books. Kept between launches. */
    val knowsBooksGoWithApp: Boolean = false
) {
    val hasAccount: Boolean
        get() = account != AccountState.SignedOut

    /** The titles with a book on this device, and those with one Paizo has updated since. */
    fun downloads(): LibraryDownloads {
        val downloaded = titles.filter { title -> title.editions.any { it.id in books } }
        val outdated = downloaded.filter { title -> title.editions.any { books[it.id]?.isOutdated == true } }
        return LibraryDownloads(downloaded.map { it.id }.toSet(), outdated.map { it.id }.toSet())
    }
}

/** A downloaded book: its file, or an unpacked archive's files, the book itself first. */
data class BookOnDevice(val files: List<File>, val isOutdated: Boolean = false)

/** One download of the queue. `fraction` is how much of it has arrived, 0 to 1, while it runs. */
data class DownloadJob(val download: QueuedDownload, val fraction: Float = 0f) {
    /** True while the download is running or waiting for its turn. */
    val isPending: Boolean
        get() = download.state == DownloadState.Running || download.state == DownloadState.Waiting
}

/** Whether there is a Paizo account to read the library of. */
sealed interface AccountState {
    data object SignedOut : AccountState

    data class SignedIn(val email: String) : AccountState {
        /** Without the address: the whole state may be printed. */
        override fun toString(): String = "SignedIn"
    }
}
