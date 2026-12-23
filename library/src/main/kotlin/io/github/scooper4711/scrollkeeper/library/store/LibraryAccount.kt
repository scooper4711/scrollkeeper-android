package io.github.scooper4711.scrollkeeper.library.store

/** The account the library is read with: taking the kept one up at launch, signing in and signing out. */
internal class LibraryAccount(private val core: StoreCore) {
    /** Takes the stored account as signed in; it is checked when it is next used. */
    fun restore() {
        val stored = core.environment.credentials.load()?.takeIf { it.isComplete } ?: return
        core.show { it.copy(account = AccountState.SignedIn(stored.email)) }
    }
}
