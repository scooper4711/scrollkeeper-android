package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.EditionKind
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoPages
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** What a title offers at a glance. Ported from the Swift's `QuickActionTests`. */
@OptIn(ExperimentalCoroutinesApi::class)
class QuickActionsTest {
    @TempDir
    lateinit var temporary: File

    private val records = listOf(
        PaizoPages.record("core-chapters", "Core Rules PDF - File per Chapter", "CORE", "c.zip"),
        PaizoPages.record("core-single", "Core Rules PDF - Single File", "CORE", "core.pdf"),
        PaizoPages.record("novel-epub", "Nightglass ePub", "NOVEL", "n.epub"),
        PaizoPages.record("novel-pdf", "Nightglass PDF", "NOVEL", "n.pdf"),
        PaizoPages.record("runes", "Community Use Package: Runes", "RUNES", "runes.zip"),
        PaizoPages.record("ghost", "Unreleased Scenario", "GHOST", "")
    )

    private suspend fun TestScope.store(): LibraryStore =
        StoreHarness(this, temporary, records = records).makeSyncedStore()

    private fun LibraryStore.title(id: String): LibraryTitle = checkNotNull(state.value.title(id))

    private fun LibraryStore.actions(id: String) = QuickActions.of(title(id), state.value.books)

    @Test
    fun `offers the single file before the chapters`() = runTest {
        val actions = store().actions("CORE")

        assertNull(actions.open)
        assertEquals("Core Rules PDF - Single File", actions.download?.entitlement?.displayName)
        assertEquals(false, actions.isUpdate)
    }

    @Test
    fun `offers the PDF before the ePub`() = runTest {
        assertEquals("Nightglass PDF", store().actions("NOVEL").download?.entitlement?.displayName)
    }

    @Test
    fun `offers nothing for asset packs and files Paizo hasn't attached`() = runTest {
        val store = store()

        assertEquals(QuickActions(), store.actions("RUNES"))
        assertEquals(QuickActions(), store.actions("GHOST"))
    }

    @Test
    fun `a downloaded title offers open and no download`() = runTest {
        val store = store()
        val edition = checkNotNull(store.actions("CORE").download)

        store.download(edition.id)
        advanceUntilIdle()

        assertEquals(QuickActions(open = edition), store.actions("CORE"))
        val book = store.state.value.books.getValue(edition.id)
        assertEquals(book.files.single(), QuickActions.fileToOpen(book))
    }

    @Test
    fun `an outdated copy offers both open and update`() = runTest {
        val store = store()
        val title = store.title("CORE")
        val single = title.editions.first { it.kind == EditionKind.SingleFile }
        val chapters = title.editions.first { it.kind == EditionKind.FilePerChapter }
        val file = File(temporary, "core.pdf")

        val outdated = mapOf(single.id to BookOnDevice(listOf(file), isOutdated = true))
        assertEquals(QuickActions(single, single, isUpdate = true), QuickActions.of(title, outdated))

        val both = outdated + (chapters.id to BookOnDevice(listOf(file)))
        assertEquals(QuickActions(single, single, isUpdate = true), QuickActions.of(title, both))
        val older = mapOf(single.id to BookOnDevice(listOf(file)), chapters.id to BookOnDevice(listOf(file), true))
        assertEquals(QuickActions(single, chapters, isUpdate = true), QuickActions.of(title, older))
    }

    @Test
    fun `a less common edition on the device is the one to open`() = runTest {
        val store = store()
        val epub = store.title("NOVEL").editions.first { it.kind == EditionKind.Epub }

        store.download(epub.id)
        advanceUntilIdle()

        assertEquals(QuickActions(open = epub), store.actions("NOVEL"))
    }

    @Test
    fun `an unpacked archive opens its book, or else leaves the choice`() {
        fun book(vararg names: String) = BookOnDevice(names.map { File(temporary, it) })

        assertEquals("only.pdf", QuickActions.fileToOpen(book("only.pdf"))?.name)
        assertNull(QuickActions.fileToOpen(book("01.pdf", "02.pdf")))
        val bookAndMaps = book(
            "PZO90200 Seven Dooms for Sandpoint Interactive Maps.pdf", "PZO90200E.pdf", "4-Panel Poster.pdf"
        )
        assertEquals("PZO90200E.pdf", QuickActions.fileToOpen(bookAndMaps)?.name)
        assertNull(QuickActions.fileToOpen(BookOnDevice(emptyList())))
        assertTrue(QuickActions().download == null)
    }
}
