package io.github.scooper4711.scrollkeeper.library.query

import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.text.TextOrder

enum class SortDirection(val key: String) {
    Ascending("ascending"),
    Descending("descending")
}

/** What the library can be sorted by: the columns of the Apple app's table. `key` is how it is stored. */
enum class SortKey(val key: String, val label: String, internal val value: (LibraryTitle) -> SortValue) {
    Title("title", "Title", { SortValue(it.title) }),
    Author("author", "Author", { SortValue(it.metadata.author) }),
    Type("type", "Type", { SortValue(it.classification.productLine.label) }),
    Game("game", "Game", { SortValue(it.classification.gameSystem.label) }),
    Series("series", "Series", { SortValue(it.classification.series) }),
    Number("number", "No.", { SortValue(it.classification.number ?: Int.MAX_VALUE) }),
    Level("level", "Level", { SortValue(it.classification.levelRange?.first ?: Int.MAX_VALUE) }),
    Pages("pages", "Pages", { SortValue(it.metadata.pageCount) }),
    Formats("formats", "Formats", { SortValue(it.classification.formats.joinToString(", ")) }),
    Added("added", "Added", { SortValue(it.dateAdded.epochSecond) }),
    Tags("tags", "Tags", { SortValue(it.tags.joinToString(", ")) })
}

/** The order the library is shown in. Titles that are equal in it follow each other by title, A first either way. */
data class LibrarySort(val key: SortKey = SortKey.Title, val direction: SortDirection = SortDirection.Ascending) {
    fun sorted(titles: List<LibraryTitle>): List<LibraryTitle> =
        titles.map { Entry(it, key.value(it), SortValue(it.title)) }.sortedWith(order()).map { it.title }

    private fun order(): Comparator<Entry> {
        val chosen = compareBy<Entry> { it.value }
        return (if (direction == SortDirection.Descending) chosen.reversed() else chosen)
            .thenBy { it.titleValue }
            .thenBy { it.title.id }
    }

    /** A title with what it is sorted by, worked out once and not at each comparison. */
    private class Entry(val title: LibraryTitle, val value: SortValue, val titleValue: SortValue)
}

/** A number, or a text in the order of names; texts have no number, and numbers no text. */
internal class SortValue private constructor(private val number: Long, private val text: TextOrder.Key) :
    Comparable<SortValue> {
    constructor(number: Long) : this(number, noText)
    constructor(number: Int) : this(number.toLong(), noText)
    constructor(text: String) : this(0, TextOrder.Key(text))

    override fun compareTo(other: SortValue): Int = compareValuesBy(this, other, { it.number }, { it.text })

    private companion object {
        val noText = TextOrder.Key("")
    }
}
