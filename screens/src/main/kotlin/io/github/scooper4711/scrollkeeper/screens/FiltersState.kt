package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.query.DownloadFilter
import io.github.scooper4711.scrollkeeper.library.query.LibraryFacets
import io.github.scooper4711.scrollkeeper.library.query.LibraryQuery

/** The filters, in the panel's order. The store filter comes with a second store. */
enum class FilterKind(val label: String) {
    Game("Game"),
    Type("Type"),
    Format("Format"),
    Level("Level"),
    Downloads("Downloads")
}

/** One value a filter can have. */
sealed interface FilterChoice {
    data class OfGame(val game: GameSystem) : FilterChoice

    data class OfType(val type: ProductLine) : FilterChoice

    data class OfFormat(val format: String) : FilterChoice

    data class OfLevel(val level: Int) : FilterChoice

    data class OfDownloads(val state: DownloadFilter) : FilterChoice
}

data class FilterValue(val choice: FilterChoice, val label: String, val isChosen: Boolean)

/** One filter: `chosen` is what its row says is chosen, such as "Any", "Maps" or "3 Chosen". */
data class FilterRow(val kind: FilterKind, val chosen: String, val values: List<FilterValue>) {
    val isOn: Boolean
        get() = values.any { it.isChosen }
}

/** The filter panel, its button and the bar that says which filters are on (`FilterPanel`, `ActiveFiltersBar`). */
data class FiltersState(
    val rows: List<FilterRow> = emptyList(),
    /** What each filter in use asks for, in one line; empty while none is. */
    val active: String = "",
    /** The button's spoken name, with how many filters are on. */
    val buttonName: String = "Filter"
) {
    val isOn: Boolean
        get() = active.isNotEmpty()

    companion object {
        private val levels = 1..20

        internal fun of(facets: LibraryFacets, query: LibraryQuery): FiltersState {
            val on = query.activeFilters
            return FiltersState(
                rows = FilterKind.entries.map { row(it, facets, query) },
                active = on.joinToString(" \u00B7 "),
                buttonName = if (on.isEmpty()) "Filter" else "Filter, ${on.size} on"
            )
        }

        private fun row(kind: FilterKind, facets: LibraryFacets, query: LibraryQuery): FilterRow {
            val values = choices(kind, facets).map { FilterValue(it, label(it), query.has(it)) }
            return FilterRow(kind, LibraryQuery.choiceLabel(values.filter { it.isChosen }.map { it.label }), values)
        }

        private fun choices(kind: FilterKind, facets: LibraryFacets): List<FilterChoice> = when (kind) {
            FilterKind.Game -> GameChoices.of(facets).map(FilterChoice::OfGame)
            FilterKind.Type -> ProductLine.entries.map(FilterChoice::OfType)
            FilterKind.Format -> facets.formats.map(FilterChoice::OfFormat)
            FilterKind.Level -> levels.map(FilterChoice::OfLevel)
            FilterKind.Downloads -> DownloadFilter.entries.map(FilterChoice::OfDownloads)
        }

        private fun label(choice: FilterChoice): String = when (choice) {
            is FilterChoice.OfGame -> choice.game.label
            is FilterChoice.OfType -> choice.type.label
            is FilterChoice.OfFormat -> choice.format
            is FilterChoice.OfLevel -> "Level ${choice.level}"
            is FilterChoice.OfDownloads -> choice.state.label
        }
    }
}

/** The games to choose from: the known ones and every other game in the library. */
internal object GameChoices {
    fun of(facets: LibraryFacets): List<GameSystem> = GameSystem.sorted(GameSystem.known + facets.gameSystems.keys)
}

internal fun LibraryQuery.has(choice: FilterChoice): Boolean = when (choice) {
    is FilterChoice.OfGame -> choice.game in gameSystems
    is FilterChoice.OfType -> choice.type in productLines
    is FilterChoice.OfFormat -> choice.format in formats
    is FilterChoice.OfLevel -> choice.level in levels
    is FilterChoice.OfDownloads -> choice.state in downloadStates
}

/** This query with the value chosen, or not chosen anymore when it was. */
internal fun LibraryQuery.toggling(choice: FilterChoice): LibraryQuery = when (choice) {
    is FilterChoice.OfGame -> copy(gameSystems = gameSystems.toggling(choice.game))
    is FilterChoice.OfType -> copy(productLines = productLines.toggling(choice.type))
    is FilterChoice.OfFormat -> copy(formats = formats.toggling(choice.format))
    is FilterChoice.OfLevel -> copy(levels = levels.toggling(choice.level))
    is FilterChoice.OfDownloads -> copy(downloadStates = downloadStates.toggling(choice.state))
}

/** This query with any value for one filter. */
internal fun LibraryQuery.clearing(kind: FilterKind): LibraryQuery = when (kind) {
    FilterKind.Game -> copy(gameSystems = emptySet())
    FilterKind.Type -> copy(productLines = emptySet())
    FilterKind.Format -> copy(formats = emptySet())
    FilterKind.Level -> copy(levels = emptySet())
    FilterKind.Downloads -> copy(downloadStates = emptySet())
}

private fun <T> Set<T>.toggling(value: T): Set<T> = if (value in this) this - value else this + value
