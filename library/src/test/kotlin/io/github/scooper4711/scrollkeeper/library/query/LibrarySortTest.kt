package io.github.scooper4711.scrollkeeper.library.query

import io.github.scooper4711.scrollkeeper.library.Fixtures
import io.github.scooper4711.scrollkeeper.library.models.Classification
import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.models.Samples
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class LibrarySortTest {
    private fun title(
        name: String,
        classification: Classification = Classification(),
        author: String = "",
        added: Long? = null
    ): LibraryTitle {
        val entitlement = Fixtures.entitlement(name, sku = name)
            .copy(dateGranted = added?.let(Instant::ofEpochSecond))
        return Samples.title(name, entitlement).copy(
            automaticClassification = classification,
            metadata = Fixtures.metadata(name).copy(author = author, pageCount = name.length),
            tags = listOf("Tag $name")
        )
    }

    private fun order(key: SortKey, vararg titles: LibraryTitle, down: Boolean = false): List<String> =
        LibrarySort(key, if (down) SortDirection.Descending else SortDirection.Ascending)
            .sorted(titles.toList()).map { it.title }

    @Test
    fun `titles sort by number, and accents and case don't count`() {
        val titles = arrayOf(title("Zoo"), title("Bounty #10"), title("\u00C9poque"), title("bounty #2"))
        val expected = listOf("bounty #2", "Bounty #10", "\u00C9poque", "Zoo")
        assertEquals(expected, order(SortKey.Title, *titles))
        assertEquals(expected.reversed(), order(SortKey.Title, *titles, down = true))
    }

    @Test
    fun `signs come before digits and letters, as in the Finder`() {
        val titles = arrayOf(title("Core Rules"), title("Core: Rules"), title("Core 2"), title("Core"))
        assertEquals(listOf("Core", "Core 2", "Core Rules", "Core: Rules"), order(SortKey.Title, *titles))
    }

    @Test
    fun `the title breaks a tie, in the same direction either way`() {
        val titles = arrayOf(
            title("C", author = "Zed"), title("B", author = "Ann"), title("A", author = "Ann")
        )
        assertEquals(listOf("A", "B", "C"), order(SortKey.Author, *titles))
        assertEquals(listOf("C", "A", "B"), order(SortKey.Author, *titles, down = true))
    }

    @Test
    fun `a title without a number or level comes after those with one`() {
        val none = title("A")
        val high = title("B", Classification(number = 12, levelRange = 5..8))
        val low = title("C", Classification(number = 3, levelRange = 1..4))
        for (key in listOf(SortKey.Number, SortKey.Level)) {
            assertEquals(listOf("C", "B", "A"), order(key, none, high, low))
            assertEquals(listOf("A", "B", "C"), order(key, none, high, low, down = true))
        }
    }

    @Test
    fun `a title without a date is the oldest`() {
        val titles = arrayOf(title("New", added = 200), title("Old", added = 100), title("Unknown"))
        assertEquals(listOf("Unknown", "Old", "New"), order(SortKey.Added, *titles))
    }

    @Test
    fun `types and games sort by their labels, the rest by what is shown`() {
        val adventure = Classification(GameSystem.starfinder1, ProductLine.Adventure, "Two", formats = listOf("ZIP"))
        val oneShot = Classification(GameSystem.cardGame, ProductLine.OneShot, "One", formats = listOf("PDF"))
        val titles = arrayOf(title("AA", adventure), title("B", oneShot))
        assertEquals(listOf("AA", "B"), order(SortKey.Type, *titles))
        for (key in listOf(SortKey.Game, SortKey.Series, SortKey.Formats, SortKey.Pages)) {
            assertEquals(listOf("B", "AA"), order(key, *titles), key.label)
        }
        assertEquals(listOf("AA", "B"), order(SortKey.Tags, *titles))
    }

    @Test
    fun `the keys and labels are those of the Apple app's columns`() {
        val labels = "Title, Author, Type, Game, Series, No., Level, Pages, Formats, Added, Tags"
        assertEquals(labels, SortKey.entries.joinToString(", ") { it.label })
        assertEquals(SortKey.entries.size, SortKey.entries.map { it.key }.toSet().size)
    }
}
