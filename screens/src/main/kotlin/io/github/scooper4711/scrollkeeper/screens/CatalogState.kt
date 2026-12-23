package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.query.LibraryQuery
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort

/** What the library's page shows: the titles, or why there are none (`LibraryPlaceholders`). */
sealed interface CatalogState {
    /** The stored library is being read. */
    data object Starting : CatalogState

    /**
     * The titles the search, the filters and the scope leave, in order. `arrangement` is what they were chosen and
     * ordered by: when it changes the list starts at its top again, and when only titles come or go it stays.
     */
    data class Titles(val cells: List<TitleCell>, val arrangement: Arrangement) : CatalogState

    data class Empty(val notice: EmptyNotice) : CatalogState

    companion object {
        internal fun of(library: ArrangedTitles, query: LibraryQuery): CatalogState {
            val standing = library.source.standing
            if (!standing.isLoaded) return Starting
            if (library.titles.isEmpty()) return Empty(EmptyNotice.withoutTitles(standing))
            val found = query.filter(library.titles, library.downloads)
            if (found.isEmpty()) return Empty(EmptyNotice.withoutResults(query))
            val cells = found.map { TitleCell.of(it, library.downloads, library.source.covers) }
            return Titles(cells, Arrangement(query, library.source.sort))
        }
    }
}

data class Arrangement(val query: LibraryQuery, val sort: LibrarySort)

/** What a button on an empty page does. */
enum class EmptyAction(val label: String) {
    OpenAccounts("Accounts\u2026"),
    TryDemo("Try the Demo Library"),
    LoadLibrary("Load Library"),
    ClearFilters("Clear the Current Filters")
}

/** An empty page: its heading, what it says and what can be done about it. */
data class EmptyNotice(val title: String, val text: String, val actions: List<EmptyAction> = emptyList()) {
    companion object {
        private const val NO_ACCOUNT = "Sign in to your Paizo Library account to load your library, or try " +
            "Scrollkeeper with a demo library of sample titles and files."
        private const val LOADING =
            "Listing everything you own takes a few minutes. Titles appear here as they arrive."

        internal fun withoutTitles(standing: Standing): EmptyNotice = when {
            !standing.hasAccount ->
                EmptyNotice("No Account", NO_ACCOUNT, listOf(EmptyAction.OpenAccounts, EmptyAction.TryDemo))
            standing.isSyncing -> EmptyNotice("Loading Your Library", LOADING)
            else -> EmptyNotice(
                "No Titles", standing.failure.ifEmpty { "Your library is empty." }, listOf(EmptyAction.LoadLibrary)
            )
        }

        internal fun withoutResults(query: LibraryQuery): EmptyNotice {
            val search = query.searchText.trim()
            return when {
                !query.hasFilters -> EmptyNotice(titleFor(search), "Check the spelling or try a new search.")
                search.isEmpty() -> filtered("No titles match the current filters.")
                else -> filtered("Check the spelling or try a new search, or clear the current filters.")
            }
        }

        private fun filtered(text: String) = EmptyNotice("No Results", text, listOf(EmptyAction.ClearFilters))

        /** The system's own words on the Apple devices. */
        private fun titleFor(search: String): String =
            if (search.isEmpty()) "No Results" else "No Results for \u201C$search\u201D"
    }
}
