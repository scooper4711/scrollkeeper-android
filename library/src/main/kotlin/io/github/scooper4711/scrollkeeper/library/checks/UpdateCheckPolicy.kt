package io.github.scooper4711.scrollkeeper.library.checks

import java.time.Duration
import java.time.Instant

/** A downloaded edition as the policy sees it. */
data class CheckCandidate(
    val packageID: String,
    /** The latest of its release, its last update and the day it joined the library. */
    val lastActivity: Instant
)

/** What a background check should do. */
sealed interface UpdateCheckPlan {
    /** Ask about these editions one by one. May be empty. */
    data class Lookups(val packageIDs: List<String>) : UpdateCheckPlan

    /** List the whole library again. */
    data object Listing : UpdateCheckPlan
}

/**
 * Decides which downloaded editions to ask Paizo about, so that the load stays the same however much of the library
 * has been downloaded.
 */
data class UpdateCheckPolicy(
    /** Lookups allowed in any 24 hours. */
    val dailyLookups: Int = 50,
    /** Lookups in flight at once. */
    val concurrentLookups: Int = 2,
    /** An edition is not asked about more often than this. */
    val minimumInterval: Duration = day,
    /** How often a recent edition is due. */
    val recentInterval: Duration = Duration.ofDays(7),
    /** How often any other edition is due. */
    val olderInterval: Duration = Duration.ofDays(30),
    /** An edition is recent when its last activity is at most this long ago. */
    val recentAge: Duration = Duration.ofDays(365),
    /**
     * With more downloaded editions than this, listing the library costs Paizo less than asking about each: about 900
     * lookups of a second against 61 pages of fifteen.
     */
    val listingThreshold: Int = 900,
    /** Time between the full syncs made in place of lookups. */
    val listingInterval: Duration = Duration.ofDays(30),
    /** Pages fetched at once in such a sync. */
    val listingConcurrentPages: Int = 2
) {
    /**
     * The plan for a check nobody is waiting for: the most overdue editions that fit in what is left of the day's
     * allowance, or a listing when there are too many to ask about singly.
     */
    fun backgroundPlan(candidates: List<CheckCandidate>, log: UpdateCheckLog, now: Instant): UpdateCheckPlan {
        if (candidates.size > listingThreshold) {
            return if (isListingDue(log, now)) UpdateCheckPlan.Listing else UpdateCheckPlan.Lookups(emptyList())
        }
        val allowance = maxOf(0, dailyLookups - log.lookupCount(since = now - day))
        val ranked = candidates.filter { isCheckable(it.packageID, log, now) }
            .map { it.packageID to overdue(it, log, now) }
            .sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first })
        return UpdateCheckPlan.Lookups(ranked.take(allowance).map { it.first })
    }

    /** The editions among `packageIDs` that have not been checked within the minimum interval. */
    fun checkable(packageIDs: List<String>, log: UpdateCheckLog, now: Instant): List<String> =
        packageIDs.filter { isCheckable(it, log, now) }

    private fun isCheckable(packageID: String, log: UpdateCheckLog, now: Instant): Boolean {
        val last = log.lastCheck(packageID) ?: return true
        return Duration.between(last, now) >= minimumInterval
    }

    private fun isListingDue(log: UpdateCheckLog, now: Instant): Boolean {
        val last = log.lastListing ?: return true
        return Duration.between(last, now) >= listingInterval
    }

    /** How long ago the edition was checked, measured in its own interval. Never checked ranks first. */
    private fun overdue(candidate: CheckCandidate, log: UpdateCheckLog, now: Instant): Double {
        val last = log.lastCheck(candidate.packageID) ?: return Double.POSITIVE_INFINITY
        val isRecent = Duration.between(candidate.lastActivity, now) <= recentAge
        val interval = if (isRecent) recentInterval else olderInterval
        return Duration.between(last, now).toMillis().toDouble() / interval.toMillis()
    }

    companion object {
        internal val day: Duration = Duration.ofDays(1)

        val standard = UpdateCheckPolicy()
    }
}
