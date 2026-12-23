package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.models.ClassificationChoice
import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.scrollkeeper.library.query.LibraryFacets
import io.github.scooper4711.scrollkeeper.library.stored.DownloadState
import io.github.scooper4711.scrollkeeper.library.stored.UserDataFile
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DetailsStateTest {
    private val metadata = ProductMetadata(
        sku = SampleLibrary.RULEBOOK, storePath = "/made-up/", summary = "Rules.", pageCount = 320,
        author = "A. Player",
        categoryPath = listOf("Sample", "Rulebooks"), releaseDate = Instant.parse("2026-02-03T12:00:00Z")
    )

    private fun details(id: String, library: LibraryState): DetailsState =
        DetailsState.of(id, library, LibraryFacets.of(library.titles, emptySet()), SampleLibrary.formats)

    private fun shown(id: String, library: LibraryState) = assertIs<DetailsState.Shown>(details(id, library))

    private fun edition(id: String, library: LibraryState): EditionState =
        library.titles.flatMap { it.editions }.first { it.id == id }
            .let { EditionState.of(it, library, SampleLibrary.formats) }

    @Test
    fun theFactsAreThoseThatAreKnown() {
        val titles = SampleLibrary.titles(metadata = mapOf(SampleLibrary.RULEBOOK to metadata))
        val rulebook = shown(SampleLibrary.RULEBOOK, SampleLibrary.library(titles))
        val facts = listOf(
            Fact("Author", "A. Player"), Fact("Pages", "320"), Fact("Category", "Sample \u203A Rulebooks"),
            Fact("Formats", "EPUB, PDF"), Fact("Released", "Feb 3, 2026"), Fact("Added", "Mar 2, 2026"),
            Fact("SKU", SampleLibrary.RULEBOOK)
        )
        assertEquals(facts, rulebook.facts)
        assertEquals("https://store.paizo.com/made-up/", rulebook.storeURL)
        assertEquals("Rules.", rulebook.summary)
        val bounty = shown(SampleLibrary.ADVENTURE, SampleLibrary.library())
        assertEquals(listOf("Number", "Level", "Formats", "SKU"), bounty.facts.map { it.label })
        assertEquals("", bounty.storeURL)
    }

    @Test
    fun aTitleThatIsntThereShowsNothing() {
        assertEquals(DetailsState.NoTitle, details("gone", SampleLibrary.library()))
    }

    @Test
    fun theMenusMarkTheAutomaticValue() {
        val choice = ClassificationChoice(gameSystem = null, productLine = ProductLine.Quest)
        val titles = SampleLibrary.titles(choices = mapOf(SampleLibrary.ADVENTURE to choice))
        val details = shown(SampleLibrary.ADVENTURE, SampleLibrary.library(titles))
        assertEquals("Quests", details.type.chosen)
        assertEquals(listOf("Bounties (automatic)"), details.type.options.map { it.label }.filter { "(" in it })
        assertEquals("Pathfinder 2E (automatic)", details.game.chosen)
        assertEquals(GameSystem.known, details.game.options.map { it.value })
        assertEquals(1, details.type.options.count { it.isChosen })
    }

    @Test
    fun suggestedTagsAreThoseOfOtherTitles() {
        val tags = mapOf(SampleLibrary.ADVENTURE to listOf("Played"), SampleLibrary.MAP to listOf("Played", "Lent"))
        val details = shown(SampleLibrary.ADVENTURE, SampleLibrary.library(SampleLibrary.titles(tags)))
        assertEquals(listOf("Played"), details.tags)
        assertEquals(listOf("Lent"), details.suggestedTags)
    }

    @Test
    fun anEditionOffersWhatItsDownloadAllows() {
        val library = SampleLibrary.library()
        assertEquals(EditionControls.NotDownloaded, edition("rules-pdf", library).controls)
        val waiting = library.copy(jobs = listOf(SampleLibrary.job("rules-pdf", DownloadState.Waiting)))
        assertEquals(EditionControls.Waiting, edition("rules-pdf", waiting).controls)
        val half = SampleLibrary.job("rules-pdf", DownloadState.Running, fraction = 0.5f)
        val running = library.copy(jobs = listOf(half))
        assertEquals(EditionControls.Running(0.5f), edition("rules-pdf", running).controls)
        val none = SampleLibrary.titles(entitlements = listOf(SampleLibrary.entitlement("none", "Sample", "S", "")))
        assertEquals(EditionControls.NotAvailable, edition("none", SampleLibrary.library(none)).controls)
    }

    @Test
    fun aDownloadedBookOpensAnArchiveListsItsFilesAndAnAssetPackIsShared() {
        val books = mapOf(
            "rules-pdf" to SampleLibrary.book("rules.pdf", isOutdated = true),
            "adventure" to SampleLibrary.book("errand/Errand.pdf", "errand/Maps.pdf"),
            "map" to SampleLibrary.book("map.zip")
        )
        val library = SampleLibrary.library(books = books)
        val book = edition("rules-pdf", library)
        val controls = assertIs<EditionControls.Downloaded>(book.controls)
        assertTrue(controls.canUpdate && controls.canOpen)
        assertEquals("rules.pdf", controls.file?.fileName)
        assertEquals(listOf(EditionNote("Paizo updated this file after you downloaded it.")), book.notes)
        assertTrue(book.files.isEmpty())
        val archive = edition("adventure", library)
        assertEquals(EditionControls.Downloaded(canUpdate = false, file = null, canOpen = false), archive.controls)
        assertEquals(listOf("Errand", "Maps"), archive.files.map { it.name })
        assertEquals("2 files", archive.filesLabel)
        assertEquals("1 file", archive.copy(files = archive.files.take(1)).filesLabel)
        assertFalse(assertIs<EditionControls.Downloaded>(edition("map", library).controls).canOpen)
    }

    @Test
    fun anEditionSaysHowItIsDeliveredAndWhenItChanged() {
        val library = SampleLibrary.library()
        assertEquals("PDF", edition("rules-pdf", library).caption)
        assertEquals("3 files, delivered as a ZIP and unpacked", edition("adventure", library).caption)
        assertEquals("ZIP, passed on with the share sheet", edition("map", library).caption)
        val updated = SampleLibrary.entitlement("one", "Sample Errand", "S", "one.zip")
            .copy(dateUpdated = Instant.parse("2026-04-05T20:00:00Z"))
        val titles = SampleLibrary.titles(entitlements = listOf(updated))
        assertEquals(
            "Delivered as a ZIP and unpacked \u00B7 Updated Apr 5, 2026",
            edition("one", SampleLibrary.library(titles)).caption
        )
    }

    @Test
    fun aDownloadThatStoppedSaysWhy() {
        val jobs = listOf(
            SampleLibrary.job("rules-pdf", DownloadState.Interrupted),
            SampleLibrary.job("rules-epub", DownloadState.Failed, "Paizo said no.")
        )
        val library = SampleLibrary.library().copy(jobs = jobs)
        assertEquals("The download was interrupted and will resume.", edition("rules-pdf", library).notes.single().text)
        assertEquals(EditionNote("Paizo said no.", isFailure = true), edition("rules-epub", library).notes.single())
        assertEquals(EditionControls.NotDownloaded, edition("rules-epub", library).controls)
    }

    @Test
    fun theDownloadsListSaysWhatEachOneDoes() {
        val jobs = listOf(
            SampleLibrary.job("a", DownloadState.Running, fraction = 0.25f),
            SampleLibrary.job("b", DownloadState.Waiting),
            SampleLibrary.job("c", DownloadState.Interrupted),
            SampleLibrary.job("d", DownloadState.Failed, "Paizo said no.")
        )
        val list = DownloadsState.of(LibraryState(jobs = jobs))
        assertEquals("Downloads, 2 in progress", list.buttonName)
        assertTrue(list.canCancelAll)
        assertEquals(listOf("", "", "Resume", "Retry"), list.rows.map { it.retryLabel })
        assertEquals(Progress.Known(0.25f), list.rows.first().progress)
        assertEquals(listOf("", "Waiting"), list.rows.take(2).map { it.status })
        assertEquals("Paizo said no.", list.rows.last().status)
        assertTrue(list.rows.last().isFailure)
        assertEquals("Cancel this download", list.rows.first().endLabel)
        assertEquals("Remove from the list", list.rows.last().endLabel)
        assertEquals("Up to 5 files download at a time; the rest wait.", list.note)
        assertEquals("Downloads", DownloadsState().buttonName)
        assertFalse(DownloadsState().canCancelAll)
    }

    @Test
    fun theUnreadableNoticeNamesTheFiles() {
        val both = LibraryState(unreadableFiles = UserDataFile.entries.toSet(), showsUnreadableNotice = true)
        val notice = UnreadableNotice.of(both)
        assertTrue(notice.isShown)
        assertTrue("your saved tags and your saved types and games." in notice.text)
        assertFalse(UnreadableNotice.of(both.copy(showsUnreadableNotice = false)).isShown)
        assertFalse(UnreadableNotice.of(both.copy(unreadableFiles = emptySet())).isShown)
    }

    @Test
    fun theAccountAndTheLastCheckAreTold() {
        assertEquals(AccountsState(), AccountsState.of(LibraryState()))
        val signedIn = AccountsState("Signed in as", "player@example.com", isSignedIn = true)
        assertEquals(signedIn, AccountsState.of(SampleLibrary.library()))
        assertEquals("Never", SettingsState.of(LibraryState(), SampleLibrary.formats).lastUpdateCheck)
        val checked = LibraryState(lastUpdateCheck = Instant.parse("2026-04-05T20:00:00Z"))
        assertTrue(SettingsState.of(checked, SampleLibrary.formats).lastUpdateCheck.startsWith("Apr 5, 2026"))
    }
}
