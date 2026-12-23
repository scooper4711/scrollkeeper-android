package io.github.scooper4711.scrollkeeper.library.query

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.text.composed
import io.github.scooper4711.scrollkeeper.library.text.lowercased

/**
 * What the user is looking for: a sidebar scope, filters and search words. A title passes a filter when it has any of
 * the filter's values, or when the filter has none, and it must pass every filter.
 */
data class LibraryQuery(
    val scope: LibraryScope = LibraryScope.All,
    val searchText: String = "",
    val gameSystems: Set<GameSystem> = emptySet(),
    val productLines: Set<ProductLine> = emptySet(),
    /** Uppercased file formats such as `PDF`. */
    val formats: Set<String> = emptySet(),
    /** Titles for any of these character levels. A title without a level passes only when this is empty. */
    val levels: Set<Int> = emptySet(),
    val downloadStates: Set<DownloadFilter> = emptySet(),
    /** Keep titles with an edition from any of these stores; a title bought from two stores matches both. */
    val sources: Set<LibrarySource> = emptySet()
) {
    /** True when a filter besides the sidebar scope and search text is set. */
    val hasFilters: Boolean
        get() = activeFilters.isNotEmpty()

    /** What each filter in use asks for, such as "Bounties, Maps" and "Level 1, 2, 3", in the panel's order. */
    val activeFilters: List<String>
        get() = listOf(
            LibrarySource.entries.filter(sources::contains).map { it.label },
            GameSystem.sorted(gameSystems).map { it.label },
            ProductLine.entries.filter(productLines::contains).map { it.label },
            formats.sorted(),
            if (levels.isEmpty()) emptyList() else listOf("Level " + levels.sorted().joinToString(", ")),
            DownloadFilter.entries.filter(downloadStates::contains).map { it.label }
        ).filter { it.isNotEmpty() }.map { it.joinToString(", ") }

    /** This query without its filters; the scope and the search words stay. */
    fun withoutFilters(): LibraryQuery = LibraryQuery(scope = scope, searchText = searchText)

    /** This query without the store filter and a store scope, as when only one store is left. */
    fun withoutSource(): LibraryQuery = copy(
        sources = emptySet(),
        scope = if (scope is LibraryScope.FromSource) LibraryScope.All else scope
    )

    fun filter(titles: List<LibraryTitle>, downloads: LibraryDownloads): List<LibraryTitle> {
        val words = searchText.lowercased().composed().split(' ').filter { it.isNotEmpty() }
        return titles.filter { title ->
            scope.matches(title, downloads) &&
                matchesFilters(title, downloads) &&
                words.all { it in title.searchText }
        }
    }

    private fun matchesFilters(title: LibraryTitle, downloads: LibraryDownloads): Boolean {
        val classification = title.classification
        return gameSystems.allows(listOf(classification.gameSystem)) &&
            productLines.allows(listOf(classification.productLine)) &&
            formats.allows(classification.formats) &&
            levels.allows(classification.levelRange ?: IntRange.EMPTY) &&
            (downloadStates.isEmpty() || downloadStates.any { it.matches(title, downloads) }) &&
            sources.allows(title.sources)
    }

    /** Whether a title with these values passes the filter: it has a chosen one, or nothing is chosen. */
    private fun <T> Set<T>.allows(values: Iterable<T>): Boolean = isEmpty() || values.any(::contains)

    companion object {
        /** What a filter's row says is chosen, in the words of Field Guide's filters: "Any", "Maps" or "3 Chosen". */
        fun choiceLabel(chosen: List<String>): String =
            if (chosen.size > 1) "${chosen.size} Chosen" else chosen.firstOrNull() ?: "Any"
    }
}
