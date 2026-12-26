package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.store.AccountOutcome
import io.github.scooper4711.scrollkeeper.library.store.AlsoRemoved
import io.github.scooper4711.scrollkeeper.library.stored.LibraryView

/** Notes what it is asked to do, and answers a sign-in with `outcome`. */
class RecordingActions : LibraryActions {
    val calls = mutableListOf<String>()
    var outcome: AccountOutcome = AccountOutcome.Done
    var beforeAnswer: suspend () -> Unit = {}

    override fun checkForNewTitles() = note("checkForNewTitles")
    override fun loadLibrary() = note("loadLibrary")
    override fun stopLoading() = note("stopLoading")
    override fun show(view: LibraryView) = note("show $view")
    override fun sortBy(sort: LibrarySort) = note("sortBy $sort")
    override fun startOver() = note("startOver")
    override fun dismissUnreadableNotice() = note("dismissUnreadableNotice")
    override suspend fun signIn(email: String, password: String): AccountOutcome {
        note("signIn $email")
        beforeAnswer()
        return outcome
    }

    override suspend fun signOut(): AccountOutcome = outcome.also { note("signOut") }
    override suspend fun removeLibrary(also: AlsoRemoved): AccountOutcome =
        outcome.also { note("removeLibrary tags=${also.userData} books=${also.books}") }
    override fun dismissFormerNotice() = note("dismissFormerNotice")
    override fun recountFormerFiles() = note("recountFormerFiles")
    override fun removeFormerFiles() = note("removeFormerFiles")
    override fun startDemo() = note("startDemo")
    override fun leaveDemo() = note("leaveDemo")
    override fun download(packageID: String) = note("download $packageID")
    override fun retryDownload(packageID: String) = note("retry $packageID")
    override fun cancelDownload(packageID: String) = note("cancel $packageID")
    override fun cancelAllDownloads() = note("cancelAll")
    override fun dismissDownload(packageID: String) = note("dismiss $packageID")
    override fun deleteDownload(packageID: String) = note("delete $packageID")
    override fun dismissUndeletedNotice() = note("dismissUndeletedNotice")
    override fun acknowledgeBooksGoWithApp() = note("acknowledge")
    override fun checkForUpdates(titleID: String) = note("checkForUpdates $titleID")
    override fun addTag(tag: String, titleID: String) = note("addTag $tag $titleID")
    override fun removeTag(tag: String, titleID: String) = note("removeTag $tag $titleID")
    override fun chooseType(type: ProductLine, titleID: String) = note("chooseType $type $titleID")
    override fun chooseGame(game: GameSystem, titleID: String) = note("chooseGame $game $titleID")
    override fun nameGame(name: String, titleID: String) = note("nameGame $name $titleID")

    private fun note(call: String) {
        calls.add(call)
    }
}
