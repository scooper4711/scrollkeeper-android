package io.github.scooper4711.scrollkeeper.preview

import io.github.scooper4711.scrollkeeper.library.models.ClassificationChoice
import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.stored.LibraryView
import io.github.scooper4711.scrollkeeper.screens.AccountActions
import io.github.scooper4711.scrollkeeper.screens.AccountOutcome
import io.github.scooper4711.scrollkeeper.screens.AccountState
import io.github.scooper4711.scrollkeeper.screens.DownloadActions
import io.github.scooper4711.scrollkeeper.screens.LibraryActions
import io.github.scooper4711.scrollkeeper.screens.LibraryState
import io.github.scooper4711.scrollkeeper.screens.SyncProgress
import io.github.scooper4711.scrollkeeper.screens.TitleActions
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * A library of made-up titles, in debug builds until there is a store. It lives in memory: nothing is fetched, stored
 * or downloaded, and what is changed is gone when the process ends.
 */
internal class PreviewLibrary private constructor(
    private val shown: MutableStateFlow<LibraryState>, private val downloads: PreviewDownloads
) : LibraryActions,
    DownloadActions by downloads,
    AccountActions by PreviewAccount(shown, downloads),
    TitleActions by PreviewTitles(shown) {
    private constructor(shown: MutableStateFlow<LibraryState>, books: File) :
        this(shown, PreviewDownloads(shown, books))

    constructor(books: File) : this(MutableStateFlow(LibraryState()), books)

    val state: StateFlow<LibraryState> = shown.asStateFlow()

    init {
        reset()
    }

    /** Puts everything back as it was at launch, for the tests, which share the process. */
    fun reset() {
        shown.value = downloads.filled(AccountState.SignedIn("player@example.com"))
    }

    /** Runs until it is stopped, so the status bar can be looked at. */
    override fun checkForNewTitles() =
        shown.update { it.copy(sync = SyncProgress(isRunning = true, isRefresh = true, pagesChecked = 2)) }

    override fun loadLibrary() = shown.update { downloads.filled(it.account) }

    override fun stopLoading() = shown.update { it.copy(sync = SyncProgress()) }

    override fun show(view: LibraryView) = shown.update { it.copy(view = view) }

    override fun sortBy(sort: LibrarySort) = shown.update { it.copy(sort = sort) }

    override fun startOver() = dismissUnreadableNotice()

    override fun dismissUnreadableNotice() = shown.update { it.copy(showsUnreadableNotice = false) }
}

/** Takes any email address and password, but for the password "wrong". */
private class PreviewAccount(
    private val shown: MutableStateFlow<LibraryState>, private val downloads: PreviewDownloads
) : AccountActions {
    override suspend fun signIn(email: String, password: String): AccountOutcome {
        if (password == "wrong") return AccountOutcome.Refused("This is what a refused sign-in looks like.")
        shown.value = downloads.filled(AccountState.SignedIn(email))
        return AccountOutcome.Done
    }

    override suspend fun signOut(): AccountOutcome {
        shown.value = LibraryState(isLoaded = true)
        return AccountOutcome.Done
    }

    override fun startDemo() {
        shown.value = downloads.filled(AccountState.SignedOut).copy(isDemo = true)
    }

    override fun leaveDemo() {
        shown.value = LibraryState(isLoaded = true)
    }
}

private class PreviewTitles(private val shown: MutableStateFlow<LibraryState>) : TitleActions {
    override fun checkForUpdates(titleID: String) = Unit

    override fun addTag(tag: String, titleID: String) {
        val added = tag.trim()
        if (added.isNotEmpty()) change(titleID) { it.copy(tags = (it.tags + added).distinct().sorted()) }
    }

    override fun removeTag(tag: String, titleID: String) = change(titleID) { it.copy(tags = it.tags - tag) }

    override fun chooseType(type: ProductLine, titleID: String) = choose(titleID) { title ->
        title.choice.choosing(type.takeIf { it != title.automaticClassification.productLine })
    }

    override fun chooseGame(game: GameSystem, titleID: String) = choose(titleID) { title ->
        title.choice.choosing(game.takeIf { it != title.automaticClassification.gameSystem })
    }

    override fun nameGame(name: String, titleID: String) {
        if (name.isNotBlank()) chooseGame(GameSystem.named(name), titleID)
    }

    private fun choose(titleID: String, choice: (LibraryTitle) -> ClassificationChoice) =
        change(titleID) { it.copy(choice = choice(it)) }

    private fun change(titleID: String, change: (LibraryTitle) -> LibraryTitle) = shown.update { library ->
        library.copy(titles = library.titles.map { if (it.id == titleID) change(it) else it })
    }
}
