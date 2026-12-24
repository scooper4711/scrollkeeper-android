package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.models.LibraryPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One fetched page, with running totals for the progress bar. */
data class SyncPage(
    val entitlements: List<Entitlement>,
    val fetchedCount: Int,
    val totalCount: Int,
    /** The page's number in the listing; 0 when pages arrive out of order, as in a full sync. */
    val pageNumber: Int = 0
) {
    /** Counts only: an entitlement names the customer. */
    override fun toString(): String =
        "SyncPage(${entitlements.size} entitlements, $fetchedCount of $totalCount, page $pageNumber)"
}

typealias SyncPageHandler = suspend (SyncPage) -> Unit

/** Walks the pages of the library listing. */
class CatalogSynchronizer(
    private val client: LibraryCatalogClient,
    private val pagesAtOnce: Int = CONCURRENT_PAGES
) {
    /** Fetches every page: the first to learn the total, then the rest several at a time. */
    suspend fun fetchAll(onPage: SyncPageHandler) {
        val first = fetchWithRetry(1)
        var fetched = first.entitlements.size
        onPage(SyncPage(first.entitlements, fetched, first.totalCount))
        val lastPage = pageCount(first.totalCount, first.entitlements.size)
        AtOnce(pagesAtOnce).forEach((2..lastPage).toList(), work = { fetchWithRetry(it) }) { page ->
            fetched += page.entitlements.size
            onPage(SyncPage(page.entitlements, fetched, first.totalCount))
        }
    }

    /** Fetches pages newest first and stops at the first page that holds nothing unknown. */
    suspend fun fetchNew(knownIDs: Set<String>, onPage: SyncPageHandler) {
        val known = knownIDs.toMutableSet()
        var number = 1
        var lastPage = 1
        do {
            val page = fetchWithRetry(number)
            // Only the first page is sure to be full, so it tells the page size.
            if (number == 1) lastPage = pageCount(page.totalCount, page.entitlements.size)
            val fresh = page.entitlements.filter { it.packageID !in known }
            known += fresh.map { it.packageID }
            onPage(SyncPage(fresh, known.size, page.totalCount, number))
            number += 1
        } while (fresh.isNotEmpty() && number <= lastPage)
    }

    private suspend fun fetchWithRetry(number: Int): LibraryPage {
        repeat(ATTEMPTS_PER_PAGE - 1) {
            try {
                return fetch(number)
            } catch (failure: Exception) {
                if (isFinal(failure)) throw failure
            }
        }
        return fetch(number)
    }

    private suspend fun fetch(number: Int): LibraryPage {
        currentCoroutineContext().ensureActive()
        return client.fetchPage(number)
    }

    /** An account that Paizo refuses, or doesn't answer, or none at all, is no hiccup of the page. */
    private fun isFinal(failure: Exception): Boolean =
        failure is CancellationException || failure is PaizoError.KeptPasswordRefused ||
            failure is PaizoError.SignInUnanswered || failure is PaizoError.CredentialsMissing

    companion object {
        /** Paizo renders a page in about fifteen seconds however many are requested at once. */
        const val CONCURRENT_PAGES = 6
        private const val ATTEMPTS_PER_PAGE = 2

        internal fun pageCount(total: Int, pageSize: Int): Int =
            if (pageSize > 0) (total + pageSize - 1) / pageSize else 1
    }
}
