package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.stored.LibraryView
import io.github.scooper4711.tabletopkit.accounts.Credentials
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    val state: StateFlow<LibraryStoreState> = core.state.asStateFlow()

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
    fun checkForNewTitles() = act { parts.sync.startRefresh() }

    /** Lists the whole library. */
    fun loadLibrary() = act { parts.sync.startFullSync() }

    /** Stops the sync that runs. What it fetched so far is kept. */
    fun stopLoading() = act { parts.sync.cancel() }

    /** Checks the account with Paizo and keeps it only when Paizo accepts it. Canceling it leaves all as it was. */
    suspend fun signIn(email: String, password: String): AccountOutcome =
        withContext(core.confined) { parts.account.signIn(Credentials(email, password)) }

    /** Forgets the account and what was fetched with it. The tags, the choices and the books stay. */
    suspend fun signOut(): AccountOutcome = withContext(core.confined) { parts.account.signOut() }

    fun show(view: LibraryView) = act { core.changeSettings { it.copy(view = view) } }

    fun sortBy(sort: LibrarySort) = act { core.changeSettings { it.copy(sort = sort) } }

    /** The user has read that removing the app removes the books. */
    fun acknowledgeBooksGoWithApp() = act { core.changeSettings { it.copy(knowsBooksGoWithApp = true) } }

    /** Returns once nothing the store started is under way and everything is saved. */
    suspend fun awaitIdle() = withContext(core.confined) { parts.awaitIdle() }

    /** Stops everything the store does, for good. What waits to be saved is dropped. */
    fun close() = core.scope.cancel()

    private fun act(action: suspend () -> Unit) {
        core.scope.launch { action() }
    }
}
