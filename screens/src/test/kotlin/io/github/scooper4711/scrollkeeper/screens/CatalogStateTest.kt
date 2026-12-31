package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.query.DownloadFilter
import io.github.scooper4711.scrollkeeper.library.query.LibraryFacets
import io.github.scooper4711.scrollkeeper.library.query.LibraryQuery
import io.github.scooper4711.scrollkeeper.library.query.LibraryScope
import io.github.scooper4711.scrollkeeper.library.query.LibrarySort
import io.github.scooper4711.scrollkeeper.library.query.SortDirection
import io.github.scooper4711.scrollkeeper.library.query.SortKey
import io.github.scooper4711.scrollkeeper.library.rules.TitleParts
import io.github.scooper4711.scrollkeeper.library.store.LibraryState
import io.github.scooper4711.scrollkeeper.library.store.SyncProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CatalogStateTest {
    private val titles = SampleLibrary.titles(tags = mapOf(SampleLibrary.MAP to listOf("Played", "Table 10")))
    private val books = mapOf(
        "rules-pdf" to SampleLibrary.book("rules.pdf", isOutdated = true), "map" to SampleLibrary.book("map.zip")
    )

    private fun arranged(library: LibraryState) = CatalogSource.of(library).arranged()

    private fun shown(library: LibraryState, query: LibraryQuery = LibraryQuery()) =
        CatalogState.of(arranged(library), query)

    private fun notice(library: LibraryState, query: LibraryQuery = LibraryQuery()) =
        assertIs<CatalogState.Empty>(shown(library, query)).notice

    @Test
    fun aCellSaysTypeSeriesGameAndLevel() {
        val library = SampleLibrary.library(titles, books).copy(covers = setOf(SampleLibrary.MAP))
        val cells = assertIs<CatalogState.Titles>(shown(library)).cells.associateBy { it.id }
        val bounty = cells.getValue(SampleLibrary.ADVENTURE)
        assertEquals("Bounties", bounty.subtitle)
        assertEquals("Pathfinder 2E \u00B7 Bounties \u00B7 Level 1", bounty.details)
        assertEquals("ZIP", bounty.formats)
        assertEquals(DownloadBadge.None, bounty.badge)
        assertFalse(bounty.cover.isOnDevice)
        val map = cells.getValue(SampleLibrary.MAP)
        assertEquals("Played, Table 10", map.tags)
        assertEquals("Downloaded", map.badge.description)
        assertTrue(map.cover.isOnDevice)
        val rulebook = cells.getValue(SampleLibrary.RULEBOOK)
        assertEquals("Downloaded; Paizo has a newer version", rulebook.badge.description)
        assertEquals("EPUB, PDF", rulebook.formats)
    }

    @Test
    fun theTitlesFollowTheSortAndTheSearch() {
        val byTitle = LibrarySort(SortKey.Title, SortDirection.Descending)
        val library = SampleLibrary.library(titles).copy(sort = byTitle)
        val all = assertIs<CatalogState.Titles>(shown(library))
        val backwards = listOf(SampleLibrary.MAP, SampleLibrary.RULEBOOK, SampleLibrary.ADVENTURE)
        assertEquals(backwards, all.cells.map { it.id })
        val query = LibraryQuery(searchText = "errand")
        val found = assertIs<CatalogState.Titles>(shown(library, query))
        assertEquals(listOf(SampleLibrary.ADVENTURE), found.cells.map { it.id })
        assertEquals(Arrangement(query, byTitle), found.arrangement)
    }

    @Test
    fun aTitleLooksTheSameDuringASearch() {
        val maps = listOf("Cellar", "Harbor", "Mill", "Tower", "Bridge").map {
            SampleLibrary.entitlement("map-$it", "Atlas Flip-Mat: $it", "MADEUP-$it")
        }
        val library = SampleLibrary.library(SampleLibrary.titles(entitlements = SampleLibrary.entitlements + maps))
        val all = assertIs<CatalogState.Titles>(shown(library)).cells.associate { it.title to it.parts }
        assertEquals(TitleParts("Atlas Flip-Mat", "Mill"), all["Atlas Flip-Mat: Mill"])
        assertEquals(1, all.values.count { it.rest == "Pathfinder Bounty #7: Sample Errand" })
        val found = assertIs<CatalogState.Titles>(shown(library, LibraryQuery(searchText = "mill"))).cells.single()
        assertEquals("Atlas Flip-Mat: Mill", found.title)
        assertEquals(TitleParts("Atlas Flip-Mat", "Mill"), found.parts)
    }

    @Test
    fun aLibraryThatIsntReadYetIsStarting() = assertEquals(CatalogState.Starting, shown(LibraryState()))

    @Test
    fun withoutAnAccountItOffersSigningInAndTheDemo() {
        val notice = notice(LibraryState(isLoaded = true))
        assertEquals("No Account", notice.title)
        assertEquals(listOf(EmptyAction.OpenAccounts, EmptyAction.TryDemo), notice.actions)
    }

    @Test
    fun anEmptyLibrarySaysWhetherItIsLoadingOrWhyItFailed() {
        val empty = SampleLibrary.library(emptyList())
        assertEquals("Loading Your Library", notice(empty.copy(sync = SyncProgress(isRunning = true))).title)
        assertEquals("Your library is empty.", notice(empty).text)
        assertEquals("No connection.", notice(empty.copy(sync = SyncProgress(failure = "No connection."))).text)
        assertEquals(listOf(EmptyAction.LoadLibrary), notice(empty).actions)
    }

    @Test
    fun withoutResultsItOffersToClearTheFiltersOnlyWhenThereAreAny() {
        val library = SampleLibrary.library(titles)
        val search = notice(library, LibraryQuery(searchText = " nothing "))
        assertEquals("No Results for \u201Cnothing\u201D", search.title)
        assertTrue(search.actions.isEmpty())
        assertEquals("No Results", notice(library, LibraryQuery(LibraryScope.Tagged("Gone"))).title)
        val filtered = LibraryQuery(levels = setOf(20))
        assertEquals("No titles match the current filters.", notice(library, filtered).text)
        assertEquals(listOf(EmptyAction.ClearFilters), notice(library, filtered).actions)
        assertEquals(
            "Check the spelling or try a new search, or clear the current filters.",
            notice(library, filtered.copy(searchText = "errand")).text
        )
    }

    @Test
    fun theScopesCountTheirTitlesAndLeaveOutEmptyOnes() {
        val facets = arranged(SampleLibrary.library(titles, books)).facets
        val scopes = ScopesState.of(facets, LibraryScope.Tagged("Played"))
        assertEquals("Played", scopes.title)
        assertEquals(listOf("Library", "Type", "Game", "Tags"), scopes.sections.map { it.title })
        val library = scopes.sections.first().rows
        assertEquals(listOf("All Titles, 3 titles", "Downloaded, 2 titles"), library.map { it.spoken })
        assertEquals(listOf("Bounties", "Rulebooks", "Maps"), scopes.sections[1].rows.map { it.label })
        assertEquals(listOf("Played, 1 title", "Table 10, 1 title"), scopes.sections[3].rows.map { it.spoken })
        assertEquals(listOf("Played"), scopes.sections.flatMap { it.rows }.filter { it.isSelected }.map { it.label })
    }

    @Test
    fun everyScopeHasAName() {
        assertEquals("Maps", ScopesState.label(LibraryScope.OfProductLine(ProductLine.Maps)))
        assertEquals("Starfinder 2E", ScopesState.label(LibraryScope.OfGameSystem(GameSystem.starfinder2)))
        assertEquals("From Paizo", ScopesState.label(LibraryScope.FromSource(LibrarySource.Paizo)))
        val facets = LibraryFacets.of(emptyList(), emptySet())
        assertEquals(listOf("Library"), ScopesState.of(facets, LibraryScope.All).sections.map { it.title })
    }

    @Test
    fun aFilterRowSaysWhatIsChosen() {
        val facets = arranged(SampleLibrary.library(titles)).facets
        val none = FiltersState.of(facets, LibraryQuery())
        assertEquals(FilterKind.entries, none.rows.map { it.kind })
        assertTrue(none.rows.all { it.chosen == "Any" && !it.isOn })
        assertFalse(none.isOn)
        assertEquals("Filter", none.buttonName)
        val query = LibraryQuery(productLines = setOf(ProductLine.Maps, ProductLine.Bounty), levels = setOf(2))
        val some = FiltersState.of(facets, query)
        assertEquals("2 Chosen", some.rows[FilterKind.Type.ordinal].chosen)
        assertEquals("Level 2", some.rows[FilterKind.Level.ordinal].chosen)
        assertEquals("Bounties, Maps \u00B7 Level 2", some.active)
        assertEquals("Filter, 2 on", some.buttonName)
        assertTrue(some.isOn && some.rows[FilterKind.Level.ordinal].isOn)
        assertEquals(20, some.rows[FilterKind.Level.ordinal].values.size)
        assertEquals(listOf("EPUB", "PDF", "ZIP"), some.rows[FilterKind.Format.ordinal].values.map { it.label })
    }

    @Test
    fun everyChoiceCanBeMadeAndUndoneAndClearedByItsFilter() {
        val choices = mapOf(
            FilterKind.Game to FilterChoice.OfGame(GameSystem.pathfinder2),
            FilterKind.Type to FilterChoice.OfType(ProductLine.Maps),
            FilterKind.Format to FilterChoice.OfFormat("PDF"),
            FilterKind.Level to FilterChoice.OfLevel(3),
            FilterKind.Downloads to FilterChoice.OfDownloads(DownloadFilter.NotDownloaded)
        )
        for ((kind, choice) in choices) {
            val chosen = LibraryQuery().toggling(choice)
            assertTrue(chosen.has(choice) && chosen.hasFilters)
            assertEquals(LibraryQuery(), chosen.toggling(choice))
            assertEquals(LibraryQuery(), chosen.clearing(kind))
        }
    }
}
