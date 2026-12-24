package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.query.LibraryFacets
import io.github.scooper4711.scrollkeeper.library.store.LibraryState
import java.time.Instant

/** One fact about a title, such as "Author" and the name. */
data class Fact(val label: String, val value: String)

/** One value of the Type or the Game menu. The automatic one says so, so choosing it again undoes a choice. */
data class ChoiceOption<T>(val value: T, val label: String, val isChosen: Boolean)

/** The Type or the Game menu (`ChoiceRow`): what is chosen, and everything there is to choose. */
data class ChoiceMenu<T>(val chosen: String, val options: List<ChoiceOption<T>>) {
    companion object {
        internal fun <T> of(values: List<T>, chosen: T, automatic: T, label: (T) -> String): ChoiceMenu<T> {
            fun name(value: T) = if (value == automatic) "${label(value)} (automatic)" else label(value)
            return ChoiceMenu(name(chosen), values.map { ChoiceOption(it, name(it), it == chosen) })
        }
    }
}

/** The details beside or over the library. */
sealed interface DetailsState {
    data object NoTitle : DetailsState

    /** Everything about one title (`TitleDetailView`). */
    data class Shown(
        val id: String,
        val title: String,
        val cover: CoverState,
        /** The title's page on paizo.com; empty when it has none. */
        val storeURL: String,
        val type: ChoiceMenu<ProductLine>,
        val game: ChoiceMenu<GameSystem>,
        val facts: List<Fact>,
        val editions: List<EditionState>,
        val tags: List<String>,
        /** Tags used on other titles, to pick from. */
        val suggestedTags: List<String>,
        val summary: String
    ) : DetailsState

    companion object {
        internal fun of(titleID: String, library: LibraryState, facets: LibraryFacets, formats: DayFormats):
            DetailsState {
            val title = library.titles.firstOrNull { it.id == titleID } ?: return NoTitle
            val automatic = title.automaticClassification
            return Shown(
                id = title.id,
                title = title.title,
                cover = TitleCell.coverOf(title, library.covers),
                storeURL = title.metadata.storeURL,
                type = ChoiceMenu.of(
                    ProductLine.entries, title.classification.productLine, automatic.productLine, ProductLine::label
                ),
                game = ChoiceMenu.of(
                    GameChoices.of(facets), title.classification.gameSystem, automatic.gameSystem, GameSystem::label
                ),
                facts = TitleFacts.of(title, formats),
                editions = title.editions.map { EditionState.of(it, library, formats) },
                tags = title.tags,
                suggestedTags = facets.sortedTags - title.tags.toSet(),
                summary = title.metadata.summary
            )
        }
    }
}

/** The facts of a title that are known, in the order of the Apple app's grid (`FactsGrid`). */
internal object TitleFacts {
    fun of(title: LibraryTitle, formats: DayFormats): List<Fact> {
        val classification = title.classification
        return listOf(
            Fact("Author", title.metadata.author),
            Fact("Series", listed(listOf(classification.series, classification.part))),
            Fact("Number", classification.number?.toString().orEmpty()),
            Fact("Level", classification.levelLabel),
            Fact("Pages", if (title.metadata.pageCount > 0) "${title.metadata.pageCount}" else ""),
            Fact("Category", title.metadata.categoryPath.joinToString(" \u203A ")),
            Fact("Formats", listed(classification.formats)),
            Fact("Released", title.metadata.releaseDate?.let(formats::releaseDay).orEmpty()),
            Fact("Added", if (title.dateAdded == Instant.MIN) "" else formats.day(title.dateAdded)),
            Fact("SKU", title.sku)
        ).filter { it.value.isNotEmpty() }
    }

    private fun listed(parts: List<String>): String = parts.filter(String::isNotEmpty).joinToString(", ")
}
