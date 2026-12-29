package io.github.scooper4711.scrollkeeper

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.FileNotFoundException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The file picker's place, asked as Android asks it. */
@RunWith(AndroidJUnit4::class)
class BooksPlaceDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val authority = context.packageName + ".documents"
    private val folder = File(AppFolders(context.filesDir).books, TITLE)
    private val bookID = "books/$TITLE/Book.pdf"

    @Before
    fun putABook() {
        folder.mkdirs()
        File(folder, "Book.pdf").writeText("Twelve bytes")
        File(folder, "Other.pdf.download").writeText("Half")
    }

    @After
    fun removeTheBook() {
        folder.deleteRecursively()
    }

    private fun document(id: String): Uri = DocumentsContract.buildDocumentUri(authority, id)

    private fun rows(address: Uri, vararg columns: String): List<List<String?>> =
        checkNotNull(context.contentResolver.query(address, columns, null, null, null)).use { cursor ->
            List(cursor.count) { row ->
                cursor.moveToPosition(row)
                columns.indices.map(cursor::getString)
            }
        }

    /** An app's permission names all three, so they never change. */
    @Test
    fun thePlaceKeepsItsNames() {
        assertTrue(authority.startsWith("io.github.scooper4711.scrollkeeper"))
        val roots = rows(DocumentsContract.buildRootsUri(authority), Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID)
        assertEquals(listOf(listOf("books", "books")), roots)
    }

    @Test
    fun listsAndReadsAFinishedBook() {
        val listed = rows(
            DocumentsContract.buildChildDocumentsUri(authority, "books/$TITLE"), Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE, Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS,
        )
        assertEquals(listOf(listOf(bookID, "Book.pdf", "12", "application/pdf", "0")), listed)
        val text = context.contentResolver.openInputStream(document(bookID))?.use { it.reader().readText() }
        assertEquals("Twelve bytes", text)
    }

    @Test
    fun theDemosBooksAreNeverOffered() {
        val demo = File(AppFolders(context.filesDir).demo, "Books/$DEMO_TITLE")
        try {
            demo.mkdirs()
            File(demo, "Demo.pdf").writeText("A demo")
            val place = DocumentsContract.buildChildDocumentsUri(authority, "books")
            val titles = rows(place, Document.COLUMN_DISPLAY_NAME)
            assertTrue(listOf(TITLE) in titles)
            assertFalse(listOf(DEMO_TITLE) in titles)
        } finally {
            demo.deleteRecursively()
        }
    }

    @Test
    fun givesNothingToWriteNorAnythingUnfinished() {
        for (mode in listOf("w", "rw", "wt", "wa")) {
            assertThrows(mode, FileNotFoundException::class.java) {
                context.contentResolver.openFileDescriptor(document(bookID), mode)
            }
        }
        for (id in listOf("books/$TITLE/Other.pdf.download", "books/../Library/settings.json", "books/$TITLE")) {
            assertThrows(id, FileNotFoundException::class.java) {
                context.contentResolver.openFileDescriptor(document(id), "r")
            }
        }
        assertEquals(emptyList<Any>(), rows(document("books/$TITLE/Other.pdf.download"), Document.COLUMN_SIZE))
        assertFalse(File(folder, "Book.pdf").readText().isEmpty())
    }

    private companion object {
        const val TITLE = "Made-up title of a test"
        const val DEMO_TITLE = "Made-up demo of a test"
    }
}
