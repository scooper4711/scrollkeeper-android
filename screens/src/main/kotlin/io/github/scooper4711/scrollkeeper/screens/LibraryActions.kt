package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.store.AccountOutcome
import io.github.scooper4711.scrollkeeper.library.store.AlsoRemoved
import io.github.scooper4711.scrollkeeper.library.stored.LibraryView

/**
 * What the user can do to the library; the store does it. Every function returns at once and may be called on the
 * main thread, but for the two that suspend, and what came of it shows in the next `LibraryState`.
 */
interface LibraryActions : AccountActions, DownloadActions, TitleActions {
    /** Asks Paizo for titles added since the last sync. */
    fun checkForNewTitles()

    /** Lists the whole library. */
    fun loadLibrary()

    /** Stops the sync that runs. */
    fun stopLoading()

    fun show(view: LibraryView)

    fun sortBy(sort: LibrarySort)

    /** Sets the files that can't be read aside under another name, and begins empty ones. */
    fun startOver()

    /** The user has read about the files that can't be read. */
    fun dismissUnreadableNotice()
}

interface AccountActions {
    /** Checks the account with Paizo and keeps it only when Paizo accepts it. Canceling it leaves all as it was. */
    suspend fun signIn(email: String, password: String): AccountOutcome

    /** Forgets the account. What was fetched with it stays until another account signs in; the books stay then too. */
    suspend fun signOut(): AccountOutcome

    /** Removes the account, its list and its covers from this device; the tags and the books only when chosen. */
    suspend fun removeLibrary(also: AlsoRemoved): AccountOutcome

    /** The user has read that an earlier account left books on this device. */
    fun dismissFormerNotice()

    /** Counts those books again, as the user is asked whether to delete them. */
    fun recountFormerFiles()

    /** Deletes the books an earlier account left on this device. */
    fun removeFormerFiles()

    /** Shows the demo library in place of the signed-out one. */
    fun startDemo()

    /** Leaves the demo library, removing its data. */
    fun leaveDemo()
}

/** Downloads, each named by its edition's package ID. */
interface DownloadActions {
    /** Downloads the edition, again if it is on this device; nothing happens while it is on its way. */
    fun download(packageID: String)

    /** Tries a failed or interrupted download again. */
    fun retryDownload(packageID: String)

    /** Stops a running download, or takes a waiting one out of the line. */
    fun cancelDownload(packageID: String)

    fun cancelAllDownloads()

    /** Takes a failed or interrupted download off the list. */
    fun dismissDownload(packageID: String)

    /** Deletes the book from this device. */
    fun deleteDownload(packageID: String)

    /** The user has read what wasn't deleted, and why. */
    fun dismissUndeletedNotice()

    /** The user has read that removing the app removes the books. */
    fun acknowledgeBooksGoWithApp()
}

/** What can be done with one title. */
interface TitleActions {
    /** The user looks at the title: the moment to learn whether its downloads are still current. */
    fun checkForUpdates(titleID: String)

    /** Adds the tag without the spaces around it; an empty one, or one the title has, changes nothing. */
    fun addTag(tag: String, titleID: String)

    fun removeTag(tag: String, titleID: String)

    /** Sets the title's type. Choosing the automatic one undoes the user's choice. */
    fun chooseType(type: ProductLine, titleID: String)

    /** Sets the title's game. Choosing the automatic one undoes the user's choice. */
    fun chooseGame(game: GameSystem, titleID: String)

    /**
     * Sets the title's game to the one called `name`; one that is in the library already takes that game's spelling.
     * An empty name changes nothing.
     */
    fun nameGame(name: String, titleID: String)
}
