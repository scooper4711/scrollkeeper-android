package io.github.scooper4711.scrollkeeper

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.store.AccountOutcome
import io.github.scooper4711.scrollkeeper.library.store.AlsoRemoved
import io.github.scooper4711.scrollkeeper.library.store.LibrarySession
import io.github.scooper4711.scrollkeeper.library.store.LibraryStore
import io.github.scooper4711.scrollkeeper.library.stored.LibraryView
import io.github.scooper4711.scrollkeeper.screens.LibraryActions

/** Passes on what the user does to the library that is shown then: their own, or the demo. */
internal class SessionActions(private val session: LibrarySession) : LibraryActions {
    private val store: LibraryStore
        get() = session.store.value

    override fun checkForNewTitles() = store.checkForNewTitles()

    override fun loadLibrary() = store.loadLibrary()

    override fun stopLoading() = store.stopLoading()

    override fun show(view: LibraryView) = store.show(view)

    override fun sortBy(sort: LibrarySort) = store.sortBy(sort)

    override fun startOver() = store.startOver()

    override fun dismissUnreadableNotice() = store.dismissUnreadableNotice()

    override suspend fun signIn(email: String, password: String): AccountOutcome = store.signIn(email, password)

    override suspend fun signOut(): AccountOutcome = store.signOut()

    override suspend fun removeLibrary(also: AlsoRemoved): AccountOutcome = store.removeLibrary(also)

    override fun dismissFormerNotice() = store.dismissFormerNotice()
    override fun recountFormerFiles() = store.recountFormerFiles()

    override fun removeFormerFiles() = store.removeFormerFiles()

    override fun startDemo() = session.startDemo()

    override fun leaveDemo() = session.leaveDemo()

    override fun download(packageID: String) = store.download(packageID)

    override fun retryDownload(packageID: String) = store.retryDownload(packageID)

    override fun cancelDownload(packageID: String) = store.cancelDownload(packageID)

    override fun cancelAllDownloads() = store.cancelAllDownloads()

    override fun dismissDownload(packageID: String) = store.dismissDownload(packageID)

    override fun deleteDownload(packageID: String) = store.deleteDownload(packageID)

    override fun dismissUndeletedNotice() = store.dismissUndeletedNotice()

    override fun acknowledgeBooksGoWithApp() = store.acknowledgeBooksGoWithApp()

    override fun checkForUpdates(titleID: String) = store.checkForUpdates(titleID)

    override fun addTag(tag: String, titleID: String) = store.addTag(tag, titleID)

    override fun removeTag(tag: String, titleID: String) = store.removeTag(tag, titleID)

    override fun chooseType(type: ProductLine, titleID: String) = store.chooseType(type, titleID)

    override fun chooseGame(game: GameSystem, titleID: String) = store.chooseGame(game, titleID)

    override fun nameGame(name: String, titleID: String) = store.nameGame(name, titleID)
}
