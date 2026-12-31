package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.query.LibraryDownloads
import io.github.scooper4711.scrollkeeper.library.query.LibraryFacets
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.rules.SharedBeginnings
import io.github.scooper4711.scrollkeeper.library.store.BookOnDevice
import io.github.scooper4711.scrollkeeper.library.store.LibraryState

/**
 * What the list, the scopes and the filters are worked out from. Apart from the rest of `LibraryState`, so a step of a
 * download's progress doesn't sort and filter 1,500 titles again.
 */
internal data class CatalogSource(
    val titles: List<LibraryTitle>,
    val books: Map<String, BookOnDevice>,
    val covers: Set<String>,
    val sort: LibrarySort,
    val standing: Standing
) {
    /** The titles in order and counted: the costly part, which a search needn't do again. */
    fun arranged(): ArrangedTitles {
        val downloads = LibraryState(titles = titles, books = books).downloads()
        val sorted = sort.sorted(titles)
        return ArrangedTitles(sorted, downloads, LibraryFacets.of(sorted, downloads.downloaded), this)
    }

    companion object {
        fun of(library: LibraryState) =
            CatalogSource(library.titles, library.books, library.covers, library.sort, Standing.of(library))
    }
}

/** Why the library has no titles, when it has none. */
internal data class Standing(
    val isLoaded: Boolean = false,
    val hasAccount: Boolean = false,
    val isSyncing: Boolean = false,
    val failure: String = ""
) {
    companion object {
        fun of(library: LibraryState) =
            Standing(library.isLoaded, library.isSignedIn, library.sync.isRunning, library.sync.failure)
    }
}

internal class ArrangedTitles(
    val titles: List<LibraryTitle>,
    val downloads: LibraryDownloads,
    val facets: LibraryFacets,
    val source: CatalogSource
) {
    /** Of the whole library, not of what a search leaves. */
    val beginnings = SharedBeginnings(titles.map { it.title })

    companion object {
        val none = CatalogSource.of(LibraryState()).arranged()
    }
}
