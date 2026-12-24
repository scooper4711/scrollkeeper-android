package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.downloads.JobState
import io.github.scooper4711.scrollkeeper.library.models.ClassificationChoice
import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.scrollkeeper.library.query.LibraryFacets
import io.github.scooper4711.scrollkeeper.library.store.AccountState
import io.github.scooper4711.scrollkeeper.library.store.BookOnDevice
import io.github.scooper4711.scrollkeeper.library.store.DownloadTotal
import io.github.scooper4711.scrollkeeper.library.store.FormerFiles
import io.github.scooper4711.scrollkeeper.library.store.LibraryState
import io.github.scooper4711.scrollkeeper.library.store.SyncProgress
import io.github.scooper4711.scrollkeeper.library.stored.UserDataFile
import java.io.File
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
        val waiting = library.copy(jobs = listOf(SampleLibrary.job("rules-pdf", JobState.Waiting)))
        assertEquals(EditionControls.Waiting, edition("rules-pdf", waiting).controls)
        val half = SampleLibrary.job("rules-pdf", JobState.InProgress(0.5))
        val running = library.copy(jobs = listOf(half))
        assertEquals(EditionControls.Running(0.5f), edition("rules-pdf", running).controls)
        val none = SampleLibrary.titles(entitlements = listOf(SampleLibrary.entitlement("none", "Sample", "S", "")))
        assertEquals(EditionControls.NotAvailable, edition("none", SampleLibrary.library(none)).controls)
    }

    @Test
    fun `signed out, a download needs an account, and one on the device opens but isn't fetched again`() {
        val books = mapOf("rules-pdf" to BookOnDevice(listOf(File("Rules.pdf")), isOutdated = true))
        val signedOut = SampleLibrary.library(books = books).copy(account = AccountState.SignedOut)

        assertEquals(EditionControls.NeedsAccount, edition("rules-epub", signedOut).controls)
        val downloaded = assertIs<EditionControls.Downloaded>(edition("rules-pdf", signedOut).controls)
        assertTrue(downloaded.canOpen && !downloaded.canUpdate && !downloaded.canDownloadAgain)
        assertTrue(LibraryFrame.of(signedOut).isSignedOut && !LibraryFrame.of(SampleLibrary.library()).isSignedOut)
        assertFalse(LibraryFrame.of(LibraryState(isLoaded = true)).isSignedOut, "without titles the page says it")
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
            SampleLibrary.job("rules-pdf", JobState.Interrupted),
            SampleLibrary.job("rules-epub", JobState.Failed("Paizo said no."))
        )
        val library = SampleLibrary.library().copy(jobs = jobs)
        assertEquals("The download was interrupted and will resume.", edition("rules-pdf", library).notes.single().text)
        assertEquals(EditionNote("Paizo said no.", isFailure = true), edition("rules-epub", library).notes.single())
        assertEquals(EditionControls.NotDownloaded, edition("rules-epub", library).controls)
    }

    @Test
    fun theDownloadsListSaysWhatEachOneDoes() {
        val jobs = listOf(
            SampleLibrary.job("a", JobState.InProgress(0.25)),
            SampleLibrary.job("b", JobState.Waiting),
            SampleLibrary.job("c", JobState.Interrupted),
            SampleLibrary.job("d", JobState.Failed("Paizo said no."))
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
    fun aDownloadWithoutANetworkSaysSoAndCanBeCanceled() {
        val library = SampleLibrary.library().copy(
            jobs = listOf(SampleLibrary.job("rules-pdf", JobState.WaitingForNetwork))
        )
        val list = DownloadsState.of(library)
        val row = list.rows.single()
        assertEquals("Waiting for the network", row.status)
        assertEquals("", row.retryLabel)
        assertEquals("Cancel this download", row.endLabel)
        assertTrue(list.canCancelAll)
        val edition = edition("rules-pdf", library)
        assertEquals(EditionControls.Waiting, edition.controls)
        assertEquals("The download goes on when the network is back.", edition.notes.single().text)
    }

    @Test
    fun anInterruptedDownloadIsTriedAgainOrTakenOffTheList() {
        val list = DownloadsState.of(LibraryState(jobs = listOf(SampleLibrary.job("a", JobState.Interrupted))))
        val row = list.rows.single()
        assertEquals("Interrupted. It resumes when the connection returns or you open Scrollkeeper again.", row.status)
        assertEquals("Remove from the list", row.endLabel)
        assertFalse(list.canCancelAll)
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
        val demo = AccountsState.of(SampleLibrary.library().copy(isDemo = true))
        assertTrue(demo.isDemo && !demo.isSignedIn && demo.email.isEmpty(), "the demo's account is nobody's")
        assertEquals("Never", SettingsState.of(LibraryState(), SampleLibrary.formats).lastUpdateCheck)
        val checked = LibraryState(lastUpdateCheck = Instant.parse("2026-04-05T20:00:00Z"))
        assertTrue(SettingsState.of(checked, SampleLibrary.formats).lastUpdateCheck.startsWith("Apr 5, 2026"))
    }

    @Test
    fun `what an earlier account left is counted, with its size`() {
        fun left(count: Int, bytes: Long) =
            AccountsState.of(SampleLibrary.library().copy(former = FormerFiles(count, bytes))).formerFiles

        assertEquals("", left(0, 0))
        assertEquals("1 download (1 KB)", left(1, 5))
        assertEquals("3 downloads (12.3 MB)", left(3, 12_345_678))
        assertEquals("40 downloads (19.0 GB)", left(40, 19_000_000_000))
        val listing = SampleLibrary.library().copy(sync = SyncProgress(isRunning = true))
        assertFalse(AccountsState.of(listing).canRemoveFormerFiles)
    }

    @Test
    fun `all downloads are counted, and the button that removes them says how many`() {
        fun words(count: Int, bytes: Long) =
            AccountsState.of(SampleLibrary.library().copy(downloaded = DownloadTotal(count, bytes)))
                .let { it.downloads to it.removesDownloads }

        assertEquals("" to "", words(0, 0))
        assertEquals("1 download (12.3 MB)" to "Remove Library and 1 Download", words(1, 12_345_678))
        assertEquals("214 downloads (19.0 GB)" to "Remove Library and 214 Downloads", words(214, 19_000_000_000))
    }
}
