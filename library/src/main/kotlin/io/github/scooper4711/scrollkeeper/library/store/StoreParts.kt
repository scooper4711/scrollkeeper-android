package io.github.scooper4711.scrollkeeper.library.store

/**
 * The store's parts, each of which does one thing, and what they do together: starting, and coming to rest. Used on
 * the core's one thread only.
 */
internal class StoreParts(environment: LibraryEnvironment) {
    val core = StoreCore(environment)
    val artwork = Artwork(core)
    val userData = UserData(core)
    private val gate = SignInGate(core)
    val sync = LibrarySync(
        core, gate, SyncFollowers(afterPage = ::describeTitles, afterListing = {}, afterCompleteSync = {})
    )
    val account = LibraryAccount(
        core, gate, AccountWork(stop = ::stopAccountWork, forget = artwork::forget, listLibrary = sync::startFullSync)
    )

    /** Reads the stored library and the kept account, once. */
    fun load() {
        if (core.current.isLoaded) return
        core.load()
        account.restore()
        core.show { it.copy(isLoaded = true) }
    }

    /**
     * What happens when the user opens the app: titles without details are described, and an account whose library
     * has never been fetched to the end gets a full sync.
     */
    fun beginUserSession() {
        artwork.noteOlderVersion()
        describeTitles()
        if (!core.isKnownToTheEnd) sync.startFullSync()
    }

    /** Waits for the running sync and artwork fetch, if any, and for what they brought to be saved. */
    suspend fun awaitIdle() {
        do sync.join() while (core.current.sync.isRunning)
        artwork.join()
        core.awaitSaves()
    }

    /** Stops everything that talks to Paizo and waits for it, so that no late page or cover lands afterwards. */
    private suspend fun stopAccountWork() {
        sync.cancel()
        artwork.cancel()
        awaitIdle()
    }

    private fun describeTitles() {
        artwork.enqueueMissing()
        artwork.downloadMissingBuiltInCovers()
    }
}
