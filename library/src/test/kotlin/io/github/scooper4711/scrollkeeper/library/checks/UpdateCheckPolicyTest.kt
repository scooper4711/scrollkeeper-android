package io.github.scooper4711.scrollkeeper.library.checks

import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Ported from the Swift's `UpdateCheckPolicyTests`. */
class UpdateCheckPolicyTest {
    private val policy = UpdateCheckPolicy.standard
    private val now: Instant = Instant.ofEpochSecond(1_800_000_000)

    private fun daysAgo(days: Double): Instant = now - Duration.ofSeconds((days * 24 * 60 * 60).toLong())

    private fun old(packageID: String) = CheckCandidate(packageID, daysAgo(3 * 365.0))

    private fun recent(packageID: String) = CheckCandidate(packageID, daysAgo(30.0))

    private fun candidates(count: Int): List<CheckCandidate> =
        (0 until count).map { old("pkg-" + it.toString().padStart(4, '0')) }

    private fun log(vararg checked: Pair<String, Double>, listedDaysAgo: Double? = null) =
        UpdateCheckLog(checked.toMap().mapValues { daysAgo(it.value) }, listedDaysAgo?.let(::daysAgo))

    private fun lookups(
        candidates: List<CheckCandidate>, log: UpdateCheckLog, now: Instant = this.now,
        policy: UpdateCheckPolicy = this.policy
    ): List<String> = assertIs<UpdateCheckPlan.Lookups>(policy.backgroundPlan(candidates, log, now)).packageIDs

    @Test
    fun aSmallLibraryIsCheckedInFull() {
        assertEquals(listOf("pkg-0000", "pkg-0001", "pkg-0002"), lookups(candidates(3), UpdateCheckLog()))
    }

    @Test
    fun anEditionCheckedWithinTheLastDayIsLeftAlone() {
        val checked = log("pkg-0000" to 0.5, "pkg-0001" to 1.5)
        assertEquals(listOf("pkg-0001"), lookups(candidates(2), checked))
        assertEquals(listOf("pkg-0001", "new"), policy.checkable(listOf("pkg-0000", "pkg-0001", "new"), checked, now))
    }

    @Test
    fun aListingCountsAsACheckOfEveryEdition() {
        val listedToday = log(listedDaysAgo = 0.2)
        assertEquals(emptyList(), lookups(candidates(5), listedToday))
        assertEquals(daysAgo(0.2), listedToday.latest)
        assertEquals(listOf("pkg-0000", "pkg-0001"), lookups(candidates(2), log(listedDaysAgo = 7.0)))
    }

    @Test
    fun theDailyAllowanceCapsALargerLibrary() {
        val many = candidates(60)
        val first = lookups(many, UpdateCheckLog())
        assertEquals(policy.dailyLookups, first.size)

        // Once those are logged, the allowance is spent until a day has passed.
        val spent = UpdateCheckLog(first.associateWith { now })
        assertEquals(emptyList(), lookups(many, spent, now + Duration.ofHours(12)))

        // The next day the editions never checked go first.
        val second = lookups(many, spent, now + Duration.ofDays(1) + Duration.ofSeconds(60))
        assertEquals(policy.dailyLookups, second.size)
        assertEquals(many.map { it.packageID }.toSet() - first.toSet(), second.take(10).toSet())
    }

    @Test
    fun lookupsOnViewCountTowardTheAllowance() {
        val used = UpdateCheckLog((0 until 48).associate { "viewed-$it" to now })
        assertEquals(2, lookups(candidates(10), used).size)
        val overspent = UpdateCheckLog((0 until 60).associate { "viewed-$it" to now })
        assertEquals(emptyList(), lookups(candidates(10), overspent))
    }

    @Test
    fun recentEditionsAreDueMoreOftenThanOlderOnes() {
        val tight = policy.copy(dailyLookups = 1)
        val both = listOf(old("old-book"), recent("new-book"))
        // Eight days is more than one interval for a recent edition; twenty is less than one for an old one.
        assertEquals(listOf("new-book"), lookups(both, log("new-book" to 8.0, "old-book" to 20.0), policy = tight))
        assertEquals(listOf("old-book"), lookups(both, log("new-book" to 8.0, "old-book" to 45.0), policy = tight))
    }

    @Test
    fun aFullyDownloadedLibraryIsListedOnceAMonthInstead() {
        val everything = candidates(policy.listingThreshold + 1)
        assertEquals(UpdateCheckPlan.Listing, policy.backgroundPlan(everything, UpdateCheckLog(), now))
        assertEquals(emptyList(), lookups(everything, log(listedDaysAgo = 10.0)))
        assertEquals(UpdateCheckPlan.Listing, policy.backgroundPlan(everything, log(listedDaysAgo = 31.0), now))
        assertEquals(policy.dailyLookups, lookups(candidates(policy.listingThreshold), UpdateCheckLog()).size)
    }

    @Test
    fun theLogKnowsItsLatestCheck() {
        assertNull(UpdateCheckLog().latest)
        assertEquals(daysAgo(1.0), log("a" to 3.0, "b" to 1.0, listedDaysAgo = 9.0).latest)
    }
}
