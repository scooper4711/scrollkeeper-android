package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.downloads.DownloadJob
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.stored.LibraryView
import io.github.scooper4711.scrollkeeper.library.stored.UserDataFile
import java.io.File
import java.time.Instant

/**
 * Everything there is to show of the library, as it is at one moment. The store hands on a new one at each change, and
 * never changes one it has handed on.
 *
 * `titles` keeps its instances while nothing about them changed, so comparing two states is cheap.
 */
data class LibraryState(
    /** True once the stored library and the account have been read. */
    val isLoaded: Boolean = false,
    /** Every title, in any order. */
    val titles: List<LibraryTitle> = emptyList(),
    /** The books on this device, by package ID. */
    val books: Map<String, BookOnDevice> = emptyMap(),
    /** All downloads on this device, those of an earlier account included: what removing them all would delete. */
    val downloaded: DownloadTotal = DownloadTotal(),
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
    /** The user's own files that are there but can't be read. What they hold can't be changed until they can. */
    val unreadableFiles: Set<UserDataFile> = emptySet(),
    /** True while the user should hear about them: at launch, and after a change that was refused. */
    val showsUnreadableNotice: Boolean = false,
    /** True once the user has read that removing the app removes the books. Kept between launches. */
    val knowsBooksGoWithApp: Boolean = false,
    /** What an earlier account left on this device, for the user to remove or keep. */
    val former: FormerFiles = FormerFiles(),
    /** What the user asked to delete and is still there, until they have read it. */
    val undeleted: UndeletedNotice = UndeletedNotice()
) {
    val isSignedIn: Boolean
        get() = account is AccountState.SignedIn

    fun title(id: String): LibraryTitle? = titles.firstOrNull { it.id == id }
}

/** How many downloads there are, an unpacked archive counted as one, and the size of their files together. */
data class DownloadTotal(val count: Int = 0, val bytes: Long = 0)

/** Says that something wasn't deleted, and why. Empty: nothing to say. */
data class UndeletedNotice(val title: String = "", val text: String = "") {
    val isShown: Boolean
        get() = title.isNotEmpty()
}

/** A downloaded book: its file, or an unpacked archive's files, the book itself first. */
data class BookOnDevice(val files: List<File>, val isOutdated: Boolean = false)

/** Whether there is a Paizo account to read the library of. */
sealed interface AccountState {
    data object SignedOut : AccountState

    /** Taken as signed in; the account is checked when it is next used. */
    data class SignedIn(val email: String) : AccountState {
        /** Without the address, so a state may be printed. */
        override fun toString(): String = "SignedIn"
    }
}

/** The store's sync, running or last run. */
data class SyncProgress(
    val source: LibrarySource = LibrarySource.Paizo,
    val isRunning: Boolean = false,
    val fetched: Int = 0,
    val total: Int = 0,
    /** Why the last sync stopped early; empty when it did not. */
    val failure: String = "",
    /** True when what the user can do about the failure is under Accounts. */
    val leadsToAccounts: Boolean = false,
    /** A refresh checks pages until one holds nothing new, so it can't tell how far it has to go. */
    val isRefresh: Boolean = false,
    val pagesChecked: Int = 0,
    val newDownloads: Int = 0
)

/** How many of the titles that lacked a cover or a summary have been asked about. */
data class ArtworkProgress(val done: Int = 0, val total: Int = 0) {
    val isRunning: Boolean
        get() = done < total
}

/** What came of signing in or out. */
sealed interface AccountOutcome {
    data object Done : AccountOutcome

    /** It failed, and the account is as it was. `message` says why, in words for the user. */
    data class Refused(val message: String) : AccountOutcome
}

/** Who wants something of Paizo: the user, by opening the app or by asking in it, or work that runs without them. */
enum class AskedBy { User, Background }
