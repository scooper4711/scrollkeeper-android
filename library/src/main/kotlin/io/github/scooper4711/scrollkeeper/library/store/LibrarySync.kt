package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.paizo.CatalogSynchronizer
import io.github.scooper4711.scrollkeeper.library.paizo.FailureMessage
import io.github.scooper4711.scrollkeeper.library.paizo.SyncPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What else happens when the library is listed. */
internal class SyncFollowers(
    /** A page has joined the library. */
    val afterPage: () -> Unit,
    /** Every page of the library has been read: `seen` is all it lists. */
    val afterListing: (seen: Set<String>) -> Unit,
    /** A sync ran to its end. Not after one that failed or was stopped, so that stopping one doesn't start another. */
    val afterCompleteSync: () -> Unit
)

/**
 * Lists the account's library: all of it, or only what is newer than what is known. One sync runs at a time. Pages
 * join the library as they arrive, and whatever ends the sync, what it brought is kept and saved.
 */
internal class LibrarySync(
    private val core: StoreCore,
    private val followers: SyncFollowers
) {
    private var job: Job? = null

    /** Fetches every entitlement. What the store no longer lists is dropped when the sync completes. */
    fun startFullSync(pagesAtOnce: Int = CatalogSynchronizer.CONCURRENT_PAGES) {
        if (!core.current.isSignedIn) return
        run(SyncProgress(isRunning = true, total = core.current.sync.total)) {
            val seen = mutableSetOf<String>()
            core.provider.fetchAll(pagesAtOnce) { page ->
                seen += page.entitlements.map { it.packageID }
                merge(page)
            }
            completeFullSync(seen)
        }
    }

    /**
     * Fetches only entitlements newer than the ones already known. A library that isn't known to the end is listed in
     * full instead: a refresh stops at the first known page, so it would miss the rest.
     */
    fun startRefresh() {
        if (!core.current.isSignedIn) return
        if (!core.isKnownToTheEnd) return startFullSync()
        val known = core.snapshot.entitlements.filter { it.source == core.source }.map { it.packageID }.toSet()
        run(SyncProgress(isRunning = true, total = core.current.sync.total, isRefresh = true)) {
            core.provider.fetchNew(known, ::merge)
            core.markKnownToTheEnd(true)
        }
    }

    /** Stops the running sync. What was fetched so far is kept. */
    fun cancel() {
        job?.cancel()
    }

    suspend fun join() {
        job?.join()
    }

    private fun run(started: SyncProgress, work: suspend () -> Unit) {
        if (core.current.sync.isRunning) return
        if (core.isListAnothers) return core.show { it.copy(sync = SyncProgress(failure = StoreWords.NOT_REPLACED)) }
        core.show { it.copy(sync = started.copy(source = core.source)) }
        // Atomic: a sync that is stopped before it has begun still ends as one, and shows that it has.
        job = core.scope.launch(start = CoroutineStart.ATOMIC) {
            var failure = ""
            var leadsToAccounts = false
            var isComplete = false
            try {
                work()
                isComplete = true
            } catch (_: CancellationException) {
                // Stopped by the user or by a sign-out: no failure to tell.
            } catch (error: Exception) {
                failure = StoreWords.text(error, StoreWords.SYNC)
                leadsToAccounts = FailureMessage.leadsToAccounts(error)
            }
            core.show {
                it.copy(sync = it.sync.copy(isRunning = false, failure = failure, leadsToAccounts = leadsToAccounts))
            }
            save()
            if (isComplete) followers.afterCompleteSync()
        }
    }

    /**
     * Saves what the sync brought, and whether the library is known to its end, in the order that keeps the settings
     * from claiming too much if the app ends in between: "known" after the catalog it speaks of, "not known" before
     * the catalog that may have a gap. The mark of `noteGap` may still wait here, behind another file.
     */
    private fun save() {
        val saves = listOf(core::saveEntitlements, core::saveSettings)
        (if (core.isKnownToTheEnd) saves else saves.reversed()).forEach { it() }
    }

    /**
     * Adds a page: known entitlements are updated in place, new ones are added. Each is stamped with the store it was
     * listed by and matched only among that store's.
     */
    private fun merge(page: SyncPage) {
        val listed = core.snapshot.entitlements.toMutableList()
        val positions = listed.withIndex().filter { it.value.source == core.source }
            .associate { it.value.packageID to it.index }
        val added = mutableListOf<Entitlement>()
        for (entitlement in page.entitlements.map { it.copy(source = core.source) }) {
            val position = positions[entitlement.packageID]
            if (position == null) added += entitlement else listed[position] = entitlement
        }
        val progress = core.current.sync
        if (progress.isRefresh && added.isNotEmpty()) noteGap()
        core.snapshot = core.snapshot.copy(entitlements = listed + added)
        core.show { it.copy(sync = progress.counting(page, added.size)) }
        core.rebuildTitles()
        followers.afterPage()
    }

    /**
     * Until the refresh reaches its end, older new titles may be missing below these. Noted, and stored, before these
     * can be saved, because nothing runs at the end of a refresh when Android ends the app (scrollkeeper#177).
     */
    private fun noteGap() {
        core.markKnownToTheEnd(false)
        core.saveSettings()
    }

    /** Pages in order give their number; a full sync's arrive in any order and count by what was fetched. */
    private fun SyncProgress.counting(page: SyncPage, added: Int): SyncProgress = copy(
        pagesChecked = maxOf(pagesChecked, page.pageNumber),
        newDownloads = if (isRefresh) newDownloads + added else newDownloads,
        fetched = page.fetchedCount,
        total = page.totalCount
    )

    /** Called when every page has been fetched: drops what the store no longer lists. */
    private fun completeFullSync(seen: Set<String>) {
        core.markKnownToTheEnd(true)
        core.isLibraryUnknown = false
        val listed = core.snapshot.entitlements.filter { it.source != core.source || it.packageID in seen }
        core.snapshot = core.snapshot.copy(entitlements = listed)
        followers.afterListing(seen)
        core.rebuildTitles()
    }
}
