package io.github.scooper4711.scrollkeeper.files

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import io.github.scooper4711.scrollkeeper.AppFolders
import io.github.scooper4711.scrollkeeper.R
import io.github.scooper4711.scrollkeeper.library.books.OfferedBook
import io.github.scooper4711.scrollkeeper.library.books.OfferedBooks
import java.io.FileNotFoundException

/**
 * Scrollkeeper's place in Android's file picker, read only. Another app reads the downloaded books only after the user
 * has chosen a file or a folder for it there. What is offered is [OfferedBooks]' to say: always the real books, also
 * signed out, and never the demo's, also while the demo is on.
 *
 * It only looks: it writes nothing, asks nobody and doesn't load the library. Android makes it at every start of the
 * process, so making it costs nothing. **Its name, the root's ID and the form of the IDs never change:** other apps,
 * Field Guide first, keep them. `OfferedBooksTest` and `BooksPlaceTest` pin them.
 */
class BooksPlace : DocumentsProvider() {
    private val books by lazy { OfferedBooks(AppFolders(requireNotNull(context).filesDir).books) }

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<String>?): Cursor =
        MatrixCursor(projection ?: rootColumns).apply {
            newRow().add(Root.COLUMN_ROOT_ID, OfferedBooks.ROOT)
                .add(Root.COLUMN_DOCUMENT_ID, OfferedBooks.ROOT)
                .add(Root.COLUMN_TITLE, context?.getString(R.string.app_name))
                .add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
                .add(Root.COLUMN_FLAGS, Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_IS_CHILD)
        }

    override fun queryDocument(documentId: String, projection: Array<String>?): Cursor =
        listed(listOfNotNull(books.find(documentId)), projection)

    override fun queryChildDocuments(
        parentDocumentId: String, projection: Array<String>?, sortOrder: String?,
    ): Cursor = listed(books.inside(parentDocumentId), projection)

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean =
        books.isInside(parentDocumentId, documentId)

    override fun openDocument(
        documentId: String, mode: String, signal: CancellationSignal?,
    ): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("The books can only be read")
        val book = books.find(documentId)?.takeUnless { it.isFolder }
            ?: throw FileNotFoundException("No such book")
        return ParcelFileDescriptor.open(book.file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun listed(found: List<OfferedBook>, projection: Array<String>?): Cursor =
        MatrixCursor(projection ?: documentColumns).apply {
            for (book in found) {
                newRow().add(Document.COLUMN_DOCUMENT_ID, book.id)
                    .add(Document.COLUMN_DISPLAY_NAME, nameOf(book))
                    .add(Document.COLUMN_MIME_TYPE, if (book.isFolder) Document.MIME_TYPE_DIR else typeOf(book.file))
                    .add(Document.COLUMN_SIZE, book.bytes.takeUnless { book.isFolder })
                    .add(Document.COLUMN_LAST_MODIFIED, book.changed)
                    .add(Document.COLUMN_FLAGS, 0)
            }
        }

    private fun nameOf(book: OfferedBook) =
        if (book.id == OfferedBooks.ROOT) context?.getString(R.string.app_name) else book.file.name

    private companion object {
        val rootColumns = arrayOf(
            Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_ICON, Root.COLUMN_FLAGS,
        )
        val documentColumns = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )
    }
}
