package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo.Companion.answer
import io.github.scooper4711.tabletopkit.accounts.Credentials
import io.github.scooper4711.tabletopkit.accounts.InMemoryCredentialStore
import io.github.scooper4711.tabletopkit.accounts.InMemoryRefusalMark
import io.github.scooper4711.tabletopkit.accounts.KeptPassword
import io.github.scooper4711.tabletopkit.http.HttpStatusError
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogSynchronizerTest {
    private val paizo = FakePaizo().apply { installSignedInStore() }
    private val credentials = InMemoryCredentialStore(FakePaizo.ACCOUNT)
    private val pages = mutableListOf<SyncPage>()
    private val secondPage = "customer-library?token=${FakePaizo.TOKEN}&page=2"

    private val identifiers: Set<String>
        get() = pages.flatMap { it.entitlements }.map { it.packageID }.toSet()

    private val pageRequests: Int
        get() = paizo.count("customer-library")

    private fun TestScope.makeProvider(recordCount: Int): PaizoProvider {
        paizo.installLibrary((1..recordCount).map { PaizoPages.record("p$it", "Book $it") })
        return PaizoProvider(paizo, KeptPassword(credentials, InMemoryRefusalMark()), virtualTiming())
    }

    private suspend fun PaizoProvider.fetchAll() = fetchAll(CatalogSynchronizer.CONCURRENT_PAGES) { pages += it }

    @Test
    fun `a full sync walks every page and reports running totals`() = runTest {
        makeProvider(17).fetchAll()
        assertEquals(17, identifiers.size)
        assertEquals(9, pages.size)
        assertEquals(listOf("p1", "p2"), pages.first().entitlements.map { it.packageID })
        assertEquals(17, pages.last().fetchedCount)
        assertTrue(pages.all { it.totalCount == 17 && it.pageNumber == 0 })
        assertEquals(9, pageRequests)
    }

    @Test
    fun `a full sync asks for at most six pages at once`() = runTest {
        val provider = makeProvider(40)
        var running = 0
        var most = 0
        paizo.on("GET https://app.paizo.com/customer-library") { request ->
            running += 1
            most = maxOf(most, running)
            delay(15.seconds)
            running -= 1
            val number = FakePaizo.queryValue("page", request)
            answer(request, PaizoPages.libraryPageHTML(List(2) { PaizoPages.record("$number-$it", "Book") }, 40))
        }
        provider.fetchAll()
        assertEquals(6, most)
        assertEquals(40, identifiers.size)
        // The first page, then nineteen in four rounds.
        assertEquals(75_000, currentTime)
    }

    @Test
    fun `a full sync stops after one page when that is everything, or nothing`() = runTest {
        makeProvider(2).fetchAll()
        assertEquals(1, pageRequests)
        pages.clear()
        makeProvider(0).fetchAll()
        assertEquals(listOf(SyncPage(emptyList(), fetchedCount = 0, totalCount = 0)), pages)
    }

    @Test
    fun `a failed page is asked for once more`() = runTest {
        val provider = makeProvider(4)
        var attempts = 0
        paizo.on(secondPage) {
            attempts += 1
            if (attempts == 1) answer(it, "", 503)
            else answer(it, PaizoPages.libraryPageHTML(listOf(PaizoPages.record("late", "Late")), 4))
        }
        provider.fetchAll()
        assertTrue("late" in identifiers)
        assertEquals(2, attempts)
    }

    @Test
    fun `a page that keeps failing stops the sync but keeps the earlier pages`() = runTest {
        val provider = makeProvider(4)
        paizo.on(secondPage, "", status = 500)
        val error = assertThrows<HttpStatusError> { provider.fetchAll() }
        assertEquals(HttpStatusError("Loading library page 2", 500), error)
        assertEquals(setOf("p1", "p2"), identifiers)
        assertEquals(2, paizo.count(secondPage))
    }

    @Test
    fun `an unreadable page is asked for once more too`() = runTest {
        val provider = makeProvider(2)
        paizo.on("GET https://app.paizo.com/customer-library", "<html>redesigned</html>")
        assertThrows<PayloadError> { provider.fetchAll() }
        assertEquals(2, pageRequests)
    }

    @Test
    fun `a refused password is sent once in a whole sync`() = runTest {
        credentials.save(Credentials(FakePaizo.EMAIL, "changed"))
        val provider = makeProvider(4)
        paizo.on("GET https://store.paizo.com/customer/current.jwt", "", status = 404)
        assertThrows<PaizoError.KeptPasswordRefused> { provider.fetchAll() }
        assertThrows<PaizoError.KeptPasswordRefused> { provider.fetchNew(emptySet()) { pages += it } }
        assertEquals(1, paizo.count("action=check_login"))
        assertEquals(0, pageRequests)
        credentials.delete()
        assertThrows<PaizoError.CredentialsMissing> { provider.fetchAll() }
    }

    @Test
    fun `a check for new titles stops at the first page with nothing unknown`() = runTest {
        makeProvider(6).fetchNew(setOf("p2", "p3", "p4", "p5", "p6")) { pages += it }
        assertEquals(listOf(listOf("p1"), emptyList()), pages.map { page -> page.entitlements.map { it.packageID } })
        assertEquals(listOf(1, 2), pages.map { it.pageNumber })
        assertEquals(6, pages.last().fetchedCount)
        assertEquals(2, pageRequests)
    }

    @Test
    fun `a check reads to the last page when everything is new`() = runTest {
        makeProvider(5).fetchNew(emptySet()) { pages += it }
        assertEquals(5, identifiers.size)
        assertEquals(3, pageRequests)
    }

    @Test
    fun `a canceled sync asks for nothing more`() = runTest {
        val provider = makeProvider(40)
        paizo.on("GET https://app.paizo.com/customer-library") { request ->
            delay(15.seconds)
            answer(request, PaizoPages.libraryPageHTML(List(2) { PaizoPages.record("$it", "Book") }, 40))
        }
        val sync = async { provider.fetchAll() }
        delay(20.seconds)
        sync.cancelAndJoin()
        delay(100.seconds)
        assertEquals(1 + 6, pageRequests)
        assertEquals(1, pages.size)
    }

    @Test
    fun `the page count rounds up`() {
        val cases = listOf(
            Triple(3032, 50, 61), Triple(50, 50, 1), Triple(51, 50, 2), Triple(0, 0, 1), Triple(10, 0, 1)
        )
        cases.forEach { (total, size, expected) -> assertEquals(expected, CatalogSynchronizer.pageCount(total, size)) }
    }
}
