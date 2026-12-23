package io.github.scooper4711.scrollkeeper.preview

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.screens.AccountOutcome
import io.github.scooper4711.scrollkeeper.screens.AccountState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** The made-up library hangs together, and answers what the screens ask of it. */
class PreviewLibraryTest {
    private val preview = PreviewLibrary(File("/books"))
    private val library get() = preview.state.value
    private val rulebook get() = library.titles.single { it.id == SampleTitles.TAGGED }

    @Test
    fun everyBookAndDownloadIsOfATitle() {
        val editions = library.titles.flatMap { title -> title.editions.map { it.id } }
        assertEquals(10, library.titles.size)
        assertEquals(editions.distinct(), editions)
        assertTrue(editions.containsAll(library.books.keys + library.jobs.map { it.download.packageID }))
    }

    @Test
    fun aTagIsAddedOnceAndTakenAway() {
        preview.addTag(" Loan ", SampleTitles.TAGGED)
        preview.addTag("Loan", SampleTitles.TAGGED)
        preview.addTag(" ", SampleTitles.TAGGED)
        assertEquals(listOf("At the table", "Favorites", "Loan"), rulebook.tags)
        preview.removeTag("Loan", SampleTitles.TAGGED)
        assertEquals(listOf("At the table", "Favorites"), rulebook.tags)
    }

    @Test
    fun choosingTheAutomaticValueUndoesAChoice() {
        preview.chooseType(ProductLine.Setting, SampleTitles.TAGGED)
        preview.nameGame("Sample Quest", SampleTitles.TAGGED)
        assertEquals(ProductLine.Setting, rulebook.classification.productLine)
        assertEquals(GameSystem.named("Sample Quest"), rulebook.classification.gameSystem)
        preview.chooseType(rulebook.automaticClassification.productLine, SampleTitles.TAGGED)
        preview.chooseGame(rulebook.automaticClassification.gameSystem, SampleTitles.TAGGED)
        assertTrue(rulebook.choice.isEmpty)
    }

    @Test
    fun aDownloadWaitsOnceAndCanBeCanceled() {
        preview.download("tales")
        preview.download("tales")
        assertEquals(1, library.jobs.count { it.download.packageID == "tales" })
        preview.cancelAllDownloads()
        assertEquals(listOf(SampleTitles.DECK_PDF), library.jobs.map { it.download.packageID })
        preview.retryDownload(SampleTitles.DECK_PDF)
        assertTrue(library.jobs.isEmpty() && SampleTitles.DECK_PDF in library.books)
    }

    @Test
    fun signingInAndOutAndTheDemoChangeTheLibrary() = runBlocking {
        preview.signOut()
        assertEquals(AccountState.SignedOut to 0, library.account to library.titles.size)
        assertIs<AccountOutcome.Refused>(preview.signIn("player@example.com", "wrong"))
        preview.startDemo()
        assertTrue(library.isDemo && library.titles.isNotEmpty())
        preview.leaveDemo()
        preview.signIn("player@example.com", "right")
        assertEquals(AccountState.SignedIn("player@example.com"), library.account)
    }
}
