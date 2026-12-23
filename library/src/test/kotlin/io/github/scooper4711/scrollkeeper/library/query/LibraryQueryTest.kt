package io.github.scooper4711.scrollkeeper.library.query

import io.github.scooper4711.scrollkeeper.library.Fixtures
import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.rules.CatalogSnapshot
import io.github.scooper4711.scrollkeeper.library.rules.EntitlementGrouper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Ported from the Swift's `LibraryQueryTests`. */
class LibraryQueryTest {
    private val titles = EntitlementGrouper.makeTitles(
        CatalogSnapshot(
            entitlements = listOf(
                Fixtures.entitlement("Pathfinder Bounty #7: Cleanup Duty", BOUNTY),
                Fixtures.entitlement("Starfinder Flip-Mat: Cantina PDF", MAP, "map.zip"),
                Fixtures.entitlement("Pathfinder Tales: Nightglass ePub", NOVEL, "n.epub")
            ),
            metadata = mapOf(BOUNTY to Fixtures.metadata(BOUNTY, summary = "For 1st- to 4th-level heroes.")),
            tags = mapOf(BOUNTY to listOf("Played"), MAP to listOf("Played", "Table 10"))
        )
    )

    private fun found(
        query: LibraryQuery,
        downloaded: Set<String> = emptySet(),
        outdated: Set<String> = emptySet()
    ): List<String> = query.filter(titles, LibraryDownloads(downloaded, outdated)).map(LibraryTitle::sku)

    @Test
    fun scopesSelectPartsOfTheLibrary() {
        assertEquals(3, found(LibraryQuery()).size)
        assertEquals(listOf(MAP), found(LibraryQuery(LibraryScope.Downloaded), downloaded = setOf(MAP)))
        assertEquals(listOf(MAP), found(LibraryQuery(LibraryScope.OfProductLine(ProductLine.Maps))))
        assertEquals(listOf(MAP), found(LibraryQuery(LibraryScope.OfGameSystem(GameSystem.starfinder1))))
        assertEquals(listOf(BOUNTY, MAP), found(LibraryQuery(LibraryScope.Tagged("Played"))))
        assertEquals(3, found(LibraryQuery(LibraryScope.FromSource(LibrarySource.Paizo))).size)
        assertTrue(found(LibraryQuery(LibraryScope.FromSource(LibrarySource.DriveThruRPG))).isEmpty())
    }

    @Test
    fun filtersCombine() {
        assertEquals(listOf(BOUNTY), found(LibraryQuery(gameSystems = setOf(GameSystem.pathfinder2))))
        assertEquals(listOf(NOVEL), found(LibraryQuery(productLines = setOf(ProductLine.Fiction))))
        assertEquals(listOf(MAP), found(LibraryQuery(formats = setOf("ZIP"))))
        assertEquals(listOf(BOUNTY), found(LibraryQuery(levels = setOf(3))))
        assertTrue(found(LibraryQuery(levels = setOf(9))).isEmpty())
        val played = LibraryQuery(LibraryScope.Tagged("Played"))
        assertEquals(listOf(BOUNTY), found(played.copy(formats = setOf("PDF"))))
        assertEquals(3, found(LibraryQuery(sources = setOf(LibrarySource.Paizo))).size)
    }

    @Test
    fun downloadStatesFilter() {
        val downloaded = LibraryQuery(downloadStates = setOf(DownloadFilter.Downloaded))
        assertEquals(listOf(NOVEL), found(downloaded, downloaded = setOf(NOVEL)))
        val missing = LibraryQuery(downloadStates = setOf(DownloadFilter.NotDownloaded))
        assertEquals(listOf(BOUNTY, MAP), found(missing, downloaded = setOf(NOVEL)))
        val updated = LibraryQuery(downloadStates = setOf(DownloadFilter.UpdateAvailable))
        assertEquals(listOf(MAP), found(updated, downloaded = setOf(NOVEL, MAP), outdated = setOf(MAP)))
        assertTrue(found(updated, downloaded = setOf(NOVEL)).isEmpty())
        // The use it is meant for: what in a category is still missing.
        assertEquals(listOf(BOUNTY), found(missing.copy(scope = LibraryScope.Tagged("Played")), setOf(MAP)))
    }

    /** scrollkeeper#163: any of the values within one filter, and every filter at once. */
    @Test
    fun valuesOfOneFilterWidenItAndOtherFiltersNarrowIt() {
        val bountiesAndMaps = LibraryQuery(productLines = setOf(ProductLine.Bounty, ProductLine.Maps))
        assertEquals(listOf(BOUNTY, MAP), found(bountiesAndMaps))
        val games = setOf(GameSystem.pathfinder2, GameSystem.starfinder1)
        assertEquals(listOf(BOUNTY, MAP), found(LibraryQuery(gameSystems = games)))
        assertEquals(listOf(MAP, NOVEL), found(LibraryQuery(formats = setOf("ZIP", "EPUB"))))
        assertEquals(listOf(BOUNTY), found(LibraryQuery(levels = setOf(4, 9))))
        assertEquals(listOf(BOUNTY), found(bountiesAndMaps.copy(levels = setOf(1, 2, 3))))
        val noneInPDF = LibraryQuery(
            productLines = setOf(ProductLine.Maps, ProductLine.Fiction), formats = setOf("PDF")
        )
        assertTrue(found(noneInPDF).isEmpty())
        val states = LibraryQuery(downloadStates = setOf(DownloadFilter.NotDownloaded, DownloadFilter.UpdateAvailable))
        assertEquals(listOf(BOUNTY, MAP), found(states, downloaded = setOf(MAP, NOVEL), outdated = setOf(MAP)))
    }

    /** The same three forms as Field Guide's filters. */
    @Test
    fun aFiltersRowSaysWhatIsChosen() {
        assertEquals("Any", LibraryQuery.choiceLabel(emptyList()))
        assertEquals("Maps", LibraryQuery.choiceLabel(listOf("Maps")))
        assertEquals("3 Chosen", LibraryQuery.choiceLabel(listOf("Level 1", "Level 2", "Level 3")))
    }

    @Test
    fun activeFiltersNameEveryChoiceInTheOrderOfThePanel() {
        assertTrue(LibraryQuery().activeFilters.isEmpty())
        val query = LibraryQuery(
            downloadStates = setOf(DownloadFilter.UpdateAvailable, DownloadFilter.NotDownloaded),
            levels = setOf(10, 2, 1),
            formats = setOf("PDF", "EPUB"),
            productLines = setOf(ProductLine.Maps, ProductLine.Bounty),
            gameSystems = setOf(GameSystem.starfinder1, GameSystem.pathfinder2),
            sources = setOf(LibrarySource.DriveThruRPG, LibrarySource.Paizo)
        )
        val expected = listOf(
            "Paizo, DriveThruRPG", "Pathfinder 2E, Starfinder 1E", "Bounties, Maps", "EPUB, PDF", "Level 1, 2, 10",
            "Not Downloaded, Update Available"
        )
        assertEquals(expected, query.activeFilters)
    }

    @Test
    fun searchNeedsEveryWordAndIgnoresCase() {
        assertEquals(listOf(BOUNTY), found(LibraryQuery(searchText = "CLEANUP bounty")))
        assertEquals(listOf(MAP), found(LibraryQuery(searchText = "table 10")))
        assertEquals(listOf(NOVEL), found(LibraryQuery(searchText = "pzo8500e")))
        assertTrue(found(LibraryQuery(searchText = "cleanup cantina")).isEmpty())
        assertEquals(3, found(LibraryQuery(searchText = "   ")).size)
    }

    @Test
    fun anAccentIsFoundHoweverItIsTyped() {
        val oneCharacter = "caf\u00E9"
        val letterAndMark = "cafe\u0301"
        for (stored in listOf(oneCharacter, letterAndMark)) {
            val titles = EntitlementGrouper.makeTitles(
                CatalogSnapshot(listOf(Fixtures.entitlement("The $stored", NOVEL)))
            )
            fun count(words: String) = LibraryQuery(searchText = words).filter(titles, LibraryDownloads()).size
            assertEquals(1, count(oneCharacter))
            assertEquals(1, count(letterAndMark))
            assertEquals(0, count("cafe"))
        }
    }

    @Test
    fun knowsWhetherFiltersAreSetAndClearsThem() {
        val unfiltered = LibraryQuery(LibraryScope.Downloaded, "bounty")
        assertFalse(LibraryQuery().hasFilters)
        assertFalse(unfiltered.hasFilters)
        val filtered = unfiltered.copy(
            levels = setOf(2),
            formats = setOf("PDF"),
            downloadStates = setOf(DownloadFilter.NotDownloaded),
            gameSystems = setOf(GameSystem.other),
            productLines = setOf(ProductLine.Maps)
        )
        assertTrue(filtered.hasFilters)
        assertEquals(unfiltered, filtered.withoutFilters())
    }

    @Test
    fun forgettingTheStoreKeepsAnyOtherScope() {
        val paizo = LibrarySource.Paizo
        val scoped = LibraryQuery(LibraryScope.FromSource(paizo), sources = setOf(paizo))
        assertEquals(LibraryQuery(), scoped.withoutSource())
        val tagged = LibraryQuery(LibraryScope.Tagged("Played"), sources = setOf(paizo))
        assertEquals(LibraryQuery(LibraryScope.Tagged("Played")), tagged.withoutSource())
    }

    @Test
    fun downloadFilterLabelsAreDistinct() {
        assertEquals(3, DownloadFilter.entries.map { it.label }.toSet().size)
    }

    @Test
    fun facetsCountEveryScope() {
        val facets = LibraryFacets.of(titles, downloadedIDs = setOf(NOVEL))
        assertEquals(3, facets.count(LibraryScope.All))
        assertEquals(1, facets.count(LibraryScope.Downloaded))
        assertEquals(1, facets.count(LibraryScope.OfProductLine(ProductLine.Bounty)))
        assertEquals(0, facets.count(LibraryScope.OfProductLine(ProductLine.Rulebook)))
        assertEquals(1, facets.count(LibraryScope.OfGameSystem(GameSystem.pathfinder2)))
        assertEquals(0, facets.count(LibraryScope.OfGameSystem(GameSystem.cardGame)))
        assertEquals(2, facets.count(LibraryScope.Tagged("Played")))
        assertEquals(0, facets.count(LibraryScope.Tagged("Unused")))
        assertEquals(3, facets.count(LibraryScope.FromSource(LibrarySource.Paizo)))
        assertEquals(0, facets.count(LibraryScope.FromSource(LibrarySource.DriveThruRPG)))
        assertEquals(listOf("Played", "Table 10"), facets.sortedTags)
        assertEquals(listOf("EPUB", "PDF", "ZIP"), facets.formats)
        val games = listOf(GameSystem.pathfinder1, GameSystem.pathfinder2, GameSystem.starfinder1)
        assertEquals(games, facets.sortedGameSystems)
    }

    @Test
    fun titlesSortNaturally() {
        val keys = listOf("Bounty #10", "Bounty #2", "bounty #1").map(LibraryTitle::naturalSortKey).sorted()
        assertEquals(listOf("bounty #000001", "bounty #000002", "bounty #000010"), keys)
        assertEquals("year 1234567", LibraryTitle.naturalSortKey("Year 1234567"))
    }

    private companion object {
        const val BOUNTY = "PZOPFB0007E"
        const val MAP = "PZO7300E"
        const val NOVEL = "PZO8500E"
    }
}
