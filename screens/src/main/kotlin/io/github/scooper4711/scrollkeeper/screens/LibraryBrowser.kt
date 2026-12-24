package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.query.LibraryQuery
import io.github.scooper4711.scrollkeeper.library.query.LibraryScope
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.store.AccountOutcome
import io.github.scooper4711.scrollkeeper.library.store.AlsoRemoved
import io.github.scooper4711.scrollkeeper.library.store.LibraryState
import io.github.scooper4711.scrollkeeper.library.stored.LibraryView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the library's page shows around the titles: the view, the sync, the demo and what Check for New Titles may. */
data class LibraryFrame(
    val view: LibraryView = LibraryView.Covers,
    val sort: LibrarySort = LibrarySort(),
    val status: List<StatusLine> = emptyList(),
    val isDemo: Boolean = false,
    /** True while the titles are those of an account that has signed out. */
    val isSignedOut: Boolean = false,
    /** What the account before this one left, said once above the titles; empty for nothing to say. */
    val formerFiles: String = "",
    val canCheckForNewTitles: Boolean = false
) {
    companion object {
        internal fun of(library: LibraryState, hasSeenFormer: Boolean = false) = LibraryFrame(
            view = library.view,
            sort = library.sort,
            status = StatusLine.of(library),
            isDemo = library.isDemo,
            isSignedOut = library.isLoaded && !library.isSignedIn && library.titles.isNotEmpty(),
            formerFiles = if (library.former.isNew && !hasSeenFormer) AccountsState.formerFiles(library.former) else "",
            canCheckForNewTitles = library.isSignedIn && !library.sync.isRunning
        )
    }
}

/**
 * The app's screens, once for its whole run: where the user is and what they look for, and what each screen shows of
 * the library then.
 *
 * `work` is where the screens are worked out, away from the main thread: a library can have 1,500 titles. `main` runs
 * on the main thread, and the functions here are for it. What the user types is in `query` at once, as a text field
 * needs; the titles found for it follow.
 */
class LibraryBrowser(
    private val library: StateFlow<LibraryState>,
    val actions: LibraryActions,
    private val formats: DayFormats,
    private val work: CoroutineScope,
    private val main: CoroutineScope
) {
    private val mutableQuery = MutableStateFlow(LibraryQuery())
    val query: StateFlow<LibraryQuery> = mutableQuery.asStateFlow()

    private val mutablePlace = MutableStateFlow(Place())
    val place: StateFlow<Place> = mutablePlace.asStateFlow()

    private val mutableNotice = MutableStateFlow("")

    /** The package ID of the download that waits for the user to read `BooksNotice`; empty for none. */
    val awaitingNotice: StateFlow<String> = mutableNotice.asStateFlow()

    private val mutableSignOutProblem = MutableStateFlow("")

    /** Why signing out, or removing the library, failed; empty when it didn't. */
    val signOutProblem: StateFlow<String> = mutableSignOutProblem.asStateFlow()

    /** True once the user has been where the earlier account's files can be removed. Signing in anew resets it. */
    private val hasSeenFormer = MutableStateFlow(false)

    val signIn = SignInForm(actions, main) { move { it.copy(page = Page.Accounts) } }

    private val arranged = library.map(CatalogSource::of).distinctUntilChanged().map { it.arranged() }
        .shown(ArrangedTitles.none)
    val catalog = combine(arranged, query, CatalogState::of).shown(CatalogState.Starting)
    val scopes = combine(arranged, query) { titles, query -> ScopesState.of(titles.facets, query.scope) }
        .shown(ScopesState("", emptyList()))
    val filters = combine(arranged, query) { titles, query -> FiltersState.of(titles.facets, query) }
        .shown(FiltersState())
    val details = combine(library, arranged, openTitle()) { library, titles, id ->
        DetailsState.of(id, library, titles.facets, formats)
    }.shown(DetailsState.NoTitle)
    val downloads = library.map(DownloadsState::of).shown(DownloadsState())
    val frame = combine(library, hasSeenFormer, LibraryFrame::of).shown(LibraryFrame())
    val accounts = library.map(AccountsState::of).shown(AccountsState())
    val settings = library.map { SettingsState.of(it, formats) }.shown(SettingsState())
    val unreadable = library.map(UnreadableNotice::of).shown(UnreadableNotice())

    fun search(text: String) = mutableQuery.update { it.copy(searchText = text) }

    /** Shows a part of the library, and closes the sheet it was chosen in. */
    fun show(scope: LibraryScope) {
        mutableQuery.update { it.copy(scope = scope) }
        closeSheet()
    }

    fun toggle(choice: FilterChoice) = mutableQuery.update { it.toggling(choice) }

    fun clear(filter: FilterKind) = mutableQuery.update { it.clearing(filter) }

    fun clearFilters() = mutableQuery.update { it.withoutFilters() }

    /** Opens a title's details, which is the moment to learn whether its downloads are still current. */
    fun openTitle(id: String) {
        move { it.copy(titleID = id) }
        actions.checkForUpdates(id)
    }

    fun closeTitle() = move { it.copy(titleID = "") }

    fun open(sheet: Sheet) = move { it.copy(sheet = sheet) }

    fun closeSheet() = open(Sheet.None)

    /** Opens a page over the library. */
    fun open(page: Page) {
        mutableSignOutProblem.value = ""
        if (page == Page.SignIn) signIn.open(accounts.value.email)
        hasSeenFormer.value = page == Page.Accounts && library.value.former.count > 0
        move { it.copy(page = page, sheet = Sheet.None) }
    }

    fun back() {
        if (place.value.page == Page.SignIn) signIn.close()
        move(Place::back)
    }

    fun act(action: EmptyAction) = when (action) {
        EmptyAction.OpenAccounts -> open(Page.Accounts)
        EmptyAction.TryDemo -> startDemo()
        EmptyAction.LoadLibrary -> actions.loadLibrary()
        EmptyAction.ClearFilters -> clearFilters()
    }

    /** Shows the demo library, all of it. */
    private fun startDemo() {
        startAfresh()
        actions.startDemo()
    }

    /** Goes back to the user's own library, all of it. */
    fun leaveDemo() {
        startAfresh()
        actions.leaveDemo()
    }

    /** Another library has other titles, tags and games, so nothing looked for in the one before is kept. */
    private fun startAfresh() {
        mutableQuery.value = LibraryQuery()
        mutablePlace.value = Place()
    }

    /** Downloads an edition, but first says once that removing the app removes the books. */
    fun download(packageID: String) {
        if (library.value.knowsBooksGoWithApp) actions.download(packageID) else mutableNotice.value = packageID
    }

    /** The user has read the notice and still wants the book. */
    fun downloadAfterNotice() {
        val packageID = awaitingNotice.value
        mutableNotice.value = ""
        if (packageID.isEmpty()) return
        actions.acknowledgeBooksGoWithApp()
        actions.download(packageID)
    }

    fun dismissNotice() {
        mutableNotice.value = ""
    }

    fun signOut() = leaving { actions.signOut() }

    /** Removes the library from this device. What was looked for in it is forgotten too. */
    fun removeLibrary(also: AlsoRemoved) = leaving {
        mutableQuery.value = LibraryQuery()
        actions.removeLibrary(also)
    }

    private fun leaving(leave: suspend () -> AccountOutcome) {
        main.launch {
            val outcome = leave()
            mutableSignOutProblem.value = if (outcome is AccountOutcome.Refused) outcome.message else ""
        }
    }

    /** What to keep for when Android ends the process: where the user was and the search. Never what they signed in. */
    fun saved(): SavedPlace = SavedPlace(place.value.page.name, place.value.titleID, query.value.searchText)

    /** Shows what was kept, in a browser that is new; one that already shows something is left as it is. */
    fun restore(saved: SavedPlace) {
        if (place.value != Place() || query.value != LibraryQuery()) return
        val page = Page.entries.firstOrNull { it.name == saved.page && it != Page.SignIn } ?: Page.Library
        mutablePlace.value = Place(page, saved.titleID)
        search(saved.searchText)
    }

    private fun openTitle(): Flow<String> = place.map { it.titleID }.distinctUntilChanged()

    private fun move(change: (Place) -> Place) = mutablePlace.update(change)

    private fun <T> Flow<T>.shown(initial: T): StateFlow<T> = stateIn(work, SharingStarted.Eagerly, initial)
}

data class SavedPlace(val page: String, val titleID: String, val searchText: String)
