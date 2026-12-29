package io.github.scooper4711.scrollkeeper.library.books

import io.github.scooper4711.scrollkeeper.library.stored.FinishedFiles
import java.io.File
import java.nio.file.Files
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class OfferedBooksTest {
    @TempDir
    lateinit var temporary: File

    private val root by lazy { File(temporary, "Books") }
    private val books by lazy { OfferedBooks(root) }

    private fun put(path: String, text: String = "A book") =
        File(root, path).apply { parentFile.mkdirs() }.writeText(text)

    private fun ids(id: String) = books.inside(id).map { it.id }

    @BeforeTest
    fun fillTheShelf() {
        put("Lantern Keep/Lantern Keep.pdf", "Twelve bytes")
        put("Lantern Keep/Chapters/One.pdf")
        put("Bell Tower/Bell Tower.pdf.${FinishedFiles.PARTIAL_EXTENSION}")
        put("Lantern Keep/.Maps.unpacking/One.pdf")
        put("secret.txt.${FinishedFiles.PARTIAL_EXTENSION}")
        File(temporary, "Library").mkdirs()
        File(temporary, "Library/downloads.json").writeText("{}")
    }

    /** Every permission a user gave another app holds these IDs: another form would end them all. */
    @Test
    fun theIDsNeverChange() {
        assertEquals("books", OfferedBooks.ROOT)
        assertEquals(listOf("books/Lantern Keep"), ids("books"))
        assertEquals(
            listOf("books/Lantern Keep/Chapters", "books/Lantern Keep/Lantern Keep.pdf"), ids("books/Lantern Keep")
        )
    }

    @Test
    fun aBookHasItsRealNameSizeAndDate() {
        val file = File(root, "Lantern Keep/Lantern Keep.pdf")
        assertTrue(file.setLastModified(1_700_000_000_000))
        val book = books.inside("books/Lantern Keep").last()
        assertFalse(book.isFolder)
        assertEquals(file, book.file)
        assertEquals(12, book.bytes)
        assertEquals(1_700_000_000_000, book.changed)
        assertTrue(books.inside("books").single().isFolder)
    }

    @Test
    fun anUnfinishedDownloadIsNotFoundByItsIDEither() {
        val unfinished = listOf(
            "books/Bell Tower", "books/Bell Tower/Bell Tower.pdf.download", "books/secret.txt.download",
            "books/Lantern Keep/.Maps.unpacking", "books/Lantern Keep/.Maps.unpacking/One.pdf",
        )
        for (id in unfinished) {
            assertNull(books.find(id), id)
            assertEquals(emptyList(), books.inside(id), id)
            assertFalse(books.isInside("books", id), id)
        }
    }

    @Test
    fun nothingOutsideTheBooksIsFound() {
        val outside = listOf(
            "", "/", "books/", "books/../Library/downloads.json", "books/Lantern Keep/../../Library", "Library",
            "books//Lantern Keep", "books/./Lantern Keep", "booksLantern Keep", "books/Not there",
            File(root, "Lantern Keep").path,
        )
        for (id in outside) assertNull(books.find(id), id)
    }

    @Test
    fun aLinkThatLeadsOutIsNotFollowed() {
        Files.createSymbolicLink(File(root, "Way out").toPath(), File(temporary, "Library").toPath())
        assertNull(books.find("books/Way out"))
        assertNull(books.find("books/Way out/downloads.json"))
        assertEquals(listOf("books/Lantern Keep"), ids("books"))
    }

    @Test
    fun knowsWhatIsBelowAFolder() {
        val book = "books/Lantern Keep/Chapters/One.pdf"
        for (parent in listOf("books", "books/Lantern Keep", "books/Lantern Keep/Chapters")) {
            assertTrue(books.isInside(parent, book), parent)
        }
        for (parent in listOf(book, "books/Lantern", "books/Bell Tower", "")) {
            assertFalse(books.isInside(parent, book), parent)
        }
    }

    @Test
    fun theRootIsThereBeforeAnyDownload() {
        val empty = OfferedBooks(File(temporary, "Nothing yet"))
        val place = assertNotNull(empty.find("books"))
        assertEquals("books", place.id)
        assertTrue(place.isFolder, "a user may choose the folder first and download later")
        assertEquals(emptyList(), empty.inside("books"))
    }
}
