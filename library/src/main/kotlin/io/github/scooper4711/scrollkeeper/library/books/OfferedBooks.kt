package io.github.scooper4711.scrollkeeper.library.books

import io.github.scooper4711.scrollkeeper.library.stored.DownloadRecord
import io.github.scooper4711.scrollkeeper.library.stored.FinishedFiles
import java.io.File

/** A folder or a finished file of the books folder, as another app sees it. */
data class OfferedBook(val id: String, val file: File) {
    /** The root is a folder also before the first download makes it one. */
    val isFolder: Boolean get() = id == OfferedBooks.ROOT || file.isDirectory
    val bytes: Long get() = file.length()

    /** When it was last changed, in milliseconds since 1970. */
    val changed: Long get() = file.lastModified()
}

/**
 * What another app may read once the user has chosen it in Android's file picker: the finished downloads below `root`,
 * by title. A partial download and an archive being unpacked are neither listed nor found by their ID.
 *
 * An ID is [ROOT] and the path below it. Other apps keep it, with the user's permission: its form is a contract with
 * them, and never changes. A book stays where it was first downloaded, so a title that Paizo renames keeps its IDs. An
 * ID comes from another app, so it is never trusted as a path.
 */
class OfferedBooks(private val root: File) {
    /** The folder or file of `id`, when there is one to offer. The root is always there, also before any download. */
    fun find(id: String): OfferedBook? {
        if (id == ROOT) return OfferedBook(ROOT, root)
        val path = id.removePrefix("$ROOT/")
        if (path == id || !DownloadRecord.staysInside(path) || path.split('/').any { it.startsWith(".") }) return null
        return OfferedBook(id, File(root, path)).takeIf { isBelowRoot(it.file) && isFinished(it) }
    }

    /** What is right below the folder of `id`, by name. */
    fun inside(id: String): List<OfferedBook> {
        val folder = find(id) ?: return emptyList()
        return folder.file.list().orEmpty().sorted().mapNotNull { find("$id/$it") }
    }

    /** Whether `id` is somewhere below the folder of `parent`. */
    fun isInside(parent: String, id: String): Boolean = id.startsWith("$parent/") && find(id) != null

    /** Where the file really is, whatever links lead to it. */
    private fun isBelowRoot(file: File) = file.canonicalFile.startsWith(root.canonicalFile)

    /** A folder counts when there is a finished file in it. */
    private fun isFinished(book: OfferedBook) = FinishedFiles.under(book.file).isNotEmpty()

    companion object {
        /** The books folder's own ID. It never changes: every permission a user gave names it. */
        const val ROOT = "books"
    }
}
