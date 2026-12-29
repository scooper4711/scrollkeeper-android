package io.github.scooper4711.scrollkeeper.files

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

/**
 * Hands a downloaded book to another app, to read it or to send it on (the Swift's `OpenControls`). The app gets a
 * grant to read that one file and no other. `context` must be an activity's.
 */
class BookOpener(private val context: Context) {
    /** Opens the book in the app the user reads such files with. False when there is none, or it can't be handed on. */
    fun open(book: File): Boolean = start(book) { address, type ->
        Intent(Intent.ACTION_VIEW).setDataAndType(address, type)
    }

    /** Offers the book to the apps that take a file: to send it on, or to keep a copy elsewhere. */
    fun share(book: File): Boolean = start(book) { address, type ->
        val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, address)
        // Without it the grant wouldn't reach the app that is chosen.
        send.clipData = ClipData.newRawUri(null, address)
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        Intent.createChooser(send, null)
    }

    private fun start(book: File, intent: (Uri, String) -> Intent): Boolean = try {
        val address = FileProvider.getUriForFile(context, context.packageName + AUTHORITY, book)
        context.startActivity(intent(address, typeOf(book)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: IllegalArgumentException) {
        // The provider's refusal of a file outside the books folder.
        false
    }

    private companion object {
        const val AUTHORITY = ".books"
    }
}

/** What kind of file Android takes the book for, by its extension. */
internal fun typeOf(book: File): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(book.extension.lowercase()) ?: ANY_FILE

private const val ANY_FILE = "application/octet-stream"
