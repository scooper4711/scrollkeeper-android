package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.downloads.DownloadRunner
import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.stored.LibraryView
import io.github.scooper4711.tabletopkit.accounts.Credentials
import java.io.File
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The library as the app shows it: the catalog, the account and everything in progress, in one `state`. Screens read
 * the state and call the functions; the work is done by the store's parts, each of which does one thing.
 *
 * Every function may be called from any thread. Those that don't suspend return at once, and what came of them shows
 * in a later state. Nothing here reads a file or waits for Paizo on the caller's thread.
 */
class LibraryStore(environment: LibraryEnvironment) {
    private val parts = StoreParts(environment)
    private val core = parts.core

    val state: StateFlow<LibraryState> = core.state.asStateFlow()

    /** True for the demo library, whose data is thrown away when it ends. */
    val isDemo: Boolean = environment.isDemo

    /**
     * The downloads' runner, for the background job alone, which calls its `run`. It may do so in a process that
     * Android started for it, before anything else has used the store: the runner then reads the library itself.
     */
    val downloads: DownloadRunner
        get() = parts.downloads.runner

    /**
     * Reads the stored library, once. When it is the user who opens the app, the library is then brought up to date,
     * as at every launch of the Apple app. Work that Android starts without the user only reads: it calls this before
     * it asks the store for anything, and waits for it.
     */
    suspend fun start(by: AskedBy) = withContext(core.confined) {
        parts.load()
        if (by == AskedBy.User) parts.beginUserSession()
    }

    /** Asks Paizo for titles added since the last sync. */
    fun checkForNewTitles() = act {
        core.environment.password.userAsked()
        parts.sync.startRefresh()
    }

    /** Lists the whole library. */
    fun loadLibrary() = act {
        core.environment.password.userAsked()
        parts.sync.startFullSync()
    }

    /** Stops the sync that runs. What it fetched so far is kept. */
    fun stopLoading() = act { parts.sync.cancel() }

    /** Checks the account with Paizo and keeps it only when Paizo accepts it. Canceling it leaves all as it was. */
    suspend fun signIn(email: String, password: String): AccountOutcome =
        changingAccount { signIn(Credentials(email, password)) }

    /** Forgets the account. What was fetched with it stays until another account signs in; the books stay then too. */
    suspend fun signOut(): AccountOutcome = changingAccount { signOut() }

    /** Removes the account, its list and its covers from this device; the tags and the books only when chosen. */
    suspend fun removeLibrary(also: AlsoRemoved): AccountOutcome =
        changingAccount { removeLibrary(also) }

    /** The user looks at the title: the moment to learn whether its downloads are still current. */
    fun checkForUpdates(titleID: String) = act { parts.updateChecks.check(titleID) }

    /** Adds the tag without the spaces around it; an empty one, or one the title has, changes nothing. */
    fun addTag(tag: String, titleID: String) = act { parts.userData.addTag(tag, titleID) }

    fun removeTag(tag: String, titleID: String) = act { parts.userData.removeTag(tag, titleID) }

    /** Sets the title's type. Choosing the automatic one undoes the user's choice. */
    fun chooseType(type: ProductLine, titleID: String) = act { parts.userData.chooseType(type, titleID) }

    /** Sets the title's game. Choosing the automatic one undoes the user's choice. */
    fun chooseGame(game: GameSystem, titleID: String) = act { parts.userData.chooseGame(game, titleID) }

    /** Sets the title's game by its name; one that is in the library already takes that game's spelling. */
    fun nameGame(name: String, titleID: String) = act { parts.userData.nameGame(name, titleID) }

    /** Sets the files that can't be read aside under another name, and begins empty ones. */
    fun startOver() = act { parts.userData.startOver() }

    /** The user has read about the files that can't be read. */
    fun dismissUnreadableNotice() = act { parts.userData.dismissUnreadableNotice() }

    /** Downloads the edition, again if it is on this device; nothing happens while it is on its way. */
    fun download(packageID: String) = parts.downloads.download(packageID)

    /** Tries a failed or interrupted download again. */
    fun retryDownload(packageID: String) = parts.downloads.retry(packageID)

    /** Stops a running download, or takes a waiting one out of the line. */
    fun cancelDownload(packageID: String) = parts.downloads.cancel(packageID)

    fun cancelAllDownloads() = parts.downloads.cancelAll()

    /** Takes a failed or interrupted download off the list. */
    fun dismissDownload(packageID: String) = parts.downloads.dismiss(packageID)

    /** Deletes the book from this device. When that fails, `LibraryState.undeleted` says why. */
    fun deleteDownload(packageID: String) = parts.downloads.delete(packageID)

    /** The user has read what wasn't deleted, and why. */
    fun dismissUndeletedNotice() = act { core.show { it.copy(undeleted = UndeletedNotice()) } }

    /** The user has been where the earlier account's files can be removed: they aren't mentioned elsewhere any more. */
    fun dismissFormerNotice() = act { parts.former.dismissNotice() }

    /** Counts the earlier account's files again, as the user is asked whether to delete them. */
    fun recountFormerFiles() = act { parts.former.recount() }

    /** Deletes the books of `LibraryState.former`, and no others. `LibraryState.undeleted` says what stayed. */
    fun removeFormerFiles() = act { parts.former.remove() }

    /**
     * A downloaded zip of material that isn't for reading in the app, with the name to suggest when the user is asked
     * where to save it; null for any other edition, or while it isn't downloaded. The app copies it to where the user
     * chose and then calls `deleteDownload`: such a zip isn't kept in the app.
     */
    suspend fun fileToSaveElsewhere(packageID: String): SaveElsewhere? =
        withContext(core.confined) { parts.downloads.fileToSaveElsewhere(packageID) }

    fun show(view: LibraryView) = act { core.changeSettings { it.copy(view = view) } }

    fun sortBy(sort: LibrarySort) = act { core.changeSettings { it.copy(sort = sort) } }

    /** The user has read that removing the app removes the books. */
    fun acknowledgeBooksGoWithApp() = act { core.changeSettings { it.copy(knowsBooksGoWithApp = true) } }

    /**
     * Where the cover of a title is kept; it is there while the state lists the SKU among `covers`. Only names the
     * file: the app reads and decodes it away from the main thread.
     */
    fun coverFile(sku: String): File = core.covers.file(sku)

    /** Returns once nothing the store started is under way and everything is saved. */
    suspend fun awaitIdle() = withContext(core.confined) { parts.awaitIdle() }

    /** Stops everything the store does, for good, and waits for it. What waits to be saved is dropped. */
    suspend fun close() = core.scope.coroutineContext.job.cancelAndJoin()

    /** After the stored library has been read: until then nobody knows whose list there is to keep or replace. */
    private suspend fun changingAccount(change: suspend LibraryAccount.() -> AccountOutcome): AccountOutcome =
        withContext(core.confined) {
            parts.load()
            parts.account.change()
        }

    private fun act(action: suspend () -> Unit) {
        core.scope.launch { action() }
    }
}
