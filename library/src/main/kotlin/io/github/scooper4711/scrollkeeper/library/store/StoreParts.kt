package io.github.scooper4711.scrollkeeper.library.store

import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The store's parts, each of which does one thing, and what they do together: starting, and coming to rest. Used on
 * the core's one thread only.
 */
internal class StoreParts(environment: LibraryEnvironment) {
    val core = StoreCore(environment)
    val artwork = Artwork(core)
    val userData = UserData(core)
    private val gate = SignInGate(core)
    val downloads = StoreDownloads(core, gate, ::load)
    val sync: LibrarySync = LibrarySync(
        core,
        gate,
        SyncFollowers(
            afterPage = ::describeTitles,
            afterListing = { updateChecks.recordListing(it) },
            afterCompleteSync = ::afterCompleteSync
        )
    )
    val updateChecks = UpdateChecks(core, gate, sync::startFullSync)
    val former = FormerFilesOffer(core)
    val account = LibraryAccount(
        core, gate,
        AccountWork(stop = ::stopAccountWork, forget = ::forgetAccountWork, listLibrary = sync::startFullSync)
    )
    private val loading = Mutex()

    /** Reads the stored library and the kept account, once, and goes on with the downloads that were left. */
    suspend fun load() = loading.withLock { if (!core.current.isLoaded) loadNow() }

    private suspend fun loadNow() {
        core.load()
        account.restore()
        core.isLibraryUnknown = core.current.isSignedIn && !core.repository.hasCatalog
        val hasSwitched = account.finishSwitch()
        core.show { it.copy(isLoaded = true) }
        former.refresh()
        downloads.begin()
        // Not waited for: a download that asked for this reading is among those that go.
        if (hasSwitched) core.scope.launch { downloads.clear() }
    }

    /**
     * What happens when the user opens the app: titles without details are described, and an account whose library
     * has never been fetched to the end gets a full sync. A library that is known has its downloads checked.
     */
    fun beginUserSession() {
        if (core.current.isSignedIn) artwork.noteOlderVersion()
        describeTitles()
        if (core.current.isSignedIn && !core.isKnownToTheEnd) sync.startFullSync() else updateChecks.checkDownloads()
    }

    /** Waits for the running sync and artwork fetch, if any, and for what they brought to be saved. */
    suspend fun awaitIdle() {
        // A check can start a sync, and a sync that ends starts a check.
        do {
            sync.join()
            updateChecks.join()
        } while (core.current.sync.isRunning)
        artwork.join()
        core.awaitSaves()
    }

    /** Stops everything that talks to Paizo and waits for it, so that no late page or cover lands afterwards. */
    private suspend fun stopAccountWork() {
        sync.cancel()
        artwork.cancel()
        updateChecks.cancel()
        downloads.clear()
        awaitIdle()
        artwork.rest()
        former.withdraw()
    }

    private fun forgetAccountWork() {
        artwork.forget()
        former.noteReplaced()
    }

    private fun afterCompleteSync() {
        updateChecks.checkDownloads()
        core.scope.launch { former.refresh() }
    }

    /** Signed out, nothing is asked about the account's titles. The free ones need no account. */
    private fun describeTitles() {
        if (core.current.isSignedIn) artwork.enqueueMissing()
        artwork.downloadMissingBuiltInCovers()
    }
}
