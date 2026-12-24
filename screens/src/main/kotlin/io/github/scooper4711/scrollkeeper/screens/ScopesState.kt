package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.query.LibraryFacets
import io.github.scooper4711.scrollkeeper.library.query.LibraryScope

/** A part of the library with its number of titles, as a row of the sidebar. */
data class ScopeRow(val scope: LibraryScope, val label: String, val count: Int, val isSelected: Boolean) {
    /** The row as it is spoken: a bare number beside a name says little. */
    val spoken: String
        get() = if (count == 1) "$label, 1 title" else "$label, $count titles"
}

data class ScopeSection(val title: String, val rows: List<ScopeRow>)

/** The scopes of the library, in their sections (`SidebarView`), and the one that is selected. */
data class ScopesState(val title: String, val sections: List<ScopeSection>) {
    companion object {
        internal fun of(facets: LibraryFacets, selected: LibraryScope): ScopesState {
            fun rows(scopes: List<LibraryScope>) =
                scopes.map { ScopeRow(it, label(it), facets.count(it), it == selected) }
            val types = ProductLine.entries.map(LibraryScope::OfProductLine).filter { facets.count(it) > 0 }
            val sections = listOf(
                ScopeSection("Library", rows(listOf(LibraryScope.All, LibraryScope.Downloaded))),
                ScopeSection("Type", rows(types)),
                ScopeSection("Game", rows(facets.sortedGameSystems.map(LibraryScope::OfGameSystem))),
                ScopeSection("Tags", rows(facets.sortedTags.map(LibraryScope::Tagged)))
            )
            return ScopesState(label(selected), sections.filter { it.rows.isNotEmpty() })
        }

        /** The scope's name, which is also the library's title while it is selected. */
        fun label(scope: LibraryScope): String = when (scope) {
            LibraryScope.All -> "All Titles"
            LibraryScope.Downloaded -> "Downloaded"
            is LibraryScope.OfProductLine -> scope.productLine.label
            is LibraryScope.OfGameSystem -> scope.gameSystem.label
            is LibraryScope.Tagged -> scope.tag
            is LibraryScope.FromSource -> "From ${scope.source.label}"
        }
    }
}
