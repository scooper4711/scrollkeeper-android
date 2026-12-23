package io.github.scooper4711.scrollkeeper.library.query

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.text.TextOrder

/** Counts shown beside the sidebar entries, and the values the filters offer. */
data class LibraryFacets(
    val total: Int = 0,
    val downloaded: Int = 0,
    val productLines: Map<ProductLine, Int> = emptyMap(),
    val gameSystems: Map<GameSystem, Int> = emptyMap(),
    val tags: Map<String, Int> = emptyMap(),
    val formats: List<String> = emptyList(),
    /** Titles with an edition from each store. */
    val sources: Map<LibrarySource, Int> = emptyMap()
) {
    /** The games of the library's titles, in the order they are listed. */
    val sortedGameSystems: List<GameSystem>
        get() = GameSystem.sorted(gameSystems.keys)

    val sortedTags: List<String>
        get() = tags.keys.sortedWith(TextOrder)

    fun count(scope: LibraryScope): Int = when (scope) {
        LibraryScope.All -> total
        LibraryScope.Downloaded -> downloaded
        is LibraryScope.OfProductLine -> productLines[scope.productLine] ?: 0
        is LibraryScope.OfGameSystem -> gameSystems[scope.gameSystem] ?: 0
        is LibraryScope.Tagged -> tags[scope.tag] ?: 0
        is LibraryScope.FromSource -> sources[scope.source] ?: 0
    }

    companion object {
        fun of(titles: List<LibraryTitle>, downloadedIDs: Set<String>): LibraryFacets = LibraryFacets(
            total = titles.size,
            downloaded = titles.count { it.id in downloadedIDs },
            productLines = titles.map { it.classification.productLine }.counted(),
            gameSystems = titles.map { it.classification.gameSystem }.counted(),
            tags = titles.flatMap { it.tags }.counted(),
            formats = titles.flatMap { it.classification.formats }.distinct().sorted(),
            sources = titles.flatMap { it.sources }.counted()
        )

        private fun <T> List<T>.counted(): Map<T, Int> = groupingBy { it }.eachCount()
    }
}
