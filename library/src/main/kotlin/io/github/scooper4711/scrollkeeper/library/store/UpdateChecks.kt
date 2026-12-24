package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.checks.CheckCandidate
import io.github.scooper4711.scrollkeeper.library.checks.UpdateCheckPlan
import io.github.scooper4711.scrollkeeper.library.models.FileStatus
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.paizo.FileStatusFetcher
import io.github.scooper4711.scrollkeeper.library.paizo.FileStatusLookup
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/**
 * Finds out whether Paizo has replaced files that are downloaded here. How much is asked, and how often, is decided
 * by `UpdateCheckPolicy`. Never asked about a built-in title: Paizo's library doesn't know those.
 */
internal class UpdateChecks(
    private val core: StoreCore,
    gate: SignInGate,
    /** Lists the whole library, this many pages at once. */
    private val listLibrary: (pagesAtOnce: Int) -> Unit
) {
    private val policy = core.environment.updateCheckPolicy

    // Asked for by the user, who opened the app or a title.
    private val lookup = FileStatusLookup { packageID ->
        gate.asking(AskedBy.User) { core.environment.provider.fetchFileStatus(packageID) }
    }
    private val running = mutableListOf<Job>()

    /**
     * Checks downloaded editions nobody is waiting for: those most overdue, within the day's allowance. A library
     * downloaded nearly in full is listed again instead, once a month.
     */
    fun checkDownloads() {
        if (!core.current.isSignedIn || !core.isKnownToTheEnd) return
        val plan = policy.backgroundPlan(candidates(core.current.titles), core.checkLog, core.environment.now())
        when (plan) {
            UpdateCheckPlan.Listing -> listLibrary(policy.listingConcurrentPages)
            is UpdateCheckPlan.Lookups -> run(plan.packageIDs)
        }
    }

    /** Checks the downloaded editions of a title the user is looking at, unless they were checked within the day. */
    fun check(titleID: String) {
        val title = core.current.title(titleID) ?: return
        if (core.current.isSignedIn) run(candidates(listOf(title)).map { it.packageID })
    }

    /** Notes that the whole library has just been listed, which checks every edition at once. */
    fun recordListing(seen: Set<String>) {
        core.checkLog = core.checkLog.copy(
            lastChecked = core.checkLog.lastChecked.filterKeys { it in seen },
            lastListing = core.environment.now()
        )
        core.saveCheckLog()
    }

    fun cancel() = running.forEach { it.cancel() }

    suspend fun join() {
        running.toList().joinAll()
        running.removeAll { it.isCompleted }
    }

    /** Checks run one after another, so an edition asked about twice is looked up once. */
    private fun run(packageIDs: List<String>) {
        if (packageIDs.isEmpty()) return
        running.removeAll { it.isCompleted }
        val previous = running.lastOrNull()
        running += core.scope.launch {
            previous?.join()
            val due = policy.checkable(packageIDs, core.checkLog, core.environment.now())
            apply(FileStatusFetcher(lookup, policy.concurrentLookups).fetch(due))
        }
    }

    private fun apply(statuses: List<FileStatus>) {
        if (statuses.isEmpty()) return
        val found = statuses.associateBy { it.packageID }
        val now = core.environment.now()
        val checked = core.snapshot.entitlements.map { it.packageID }.filter { it in found }
        val entitlements = core.snapshot.entitlements.map { found[it.packageID]?.let(it::updated) ?: it }
        core.snapshot = core.snapshot.copy(entitlements = entitlements)
        core.checkLog = core.checkLog.copy(lastChecked = core.checkLog.lastChecked + checked.associateWith { now })
        core.rebuildTitles()
        core.saveEntitlements()
        core.saveCheckLog()
    }

    /** The downloaded editions among those of `titles`. */
    private fun candidates(titles: List<LibraryTitle>): List<CheckCandidate> = titles.flatMap { title ->
        title.editions
            .filter { it.entitlement !in BuiltInTitles && it.id in core.current.books }
            .map { edition ->
                val entitlement = edition.entitlement
                val dates = listOfNotNull(title.metadata.releaseDate, entitlement.dateUpdated, entitlement.dateGranted)
                CheckCandidate(entitlement.packageID, dates.maxOrNull() ?: Instant.EPOCH)
            }
    }
}
