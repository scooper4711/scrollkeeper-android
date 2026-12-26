package io.github.scooper4711.scrollkeeper.library.books

import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.query.LibraryDownloads
import io.github.scooper4711.scrollkeeper.library.stored.FinishedFiles
import java.io.File
import java.io.IOException
import java.time.Instant

/**
 * Where a download goes: `path` is what the record keeps, relative to the books folder. An archive is only the means
 * of delivery, so for one `file` is the folder it is unpacked into.
 */
data class BookPlace(val path: String, val file: File, val isArchive: Boolean) {
    /** Where the download is kept until it is complete: beside where it will live. */
    val partial: File
        get() = file.resolveSibling(file.name + "." + FinishedFiles.PARTIAL_EXTENSION)
}

/** The books on this device, whatever keeps them. Every call may read the disk: not for the main thread. */
interface BookShelf {
    /** The downloaded file, or an archive's unpacked files, the book itself first. Empty when not downloaded. */
    fun files(edition: Edition): List<File>

    fun isDownloaded(edition: Edition): Boolean

    /**
     * True when Paizo has updated the file since it was downloaded. Without an update date from Paizo, which most
     * older files lack, a download is never out of date.
     */
    fun isOutdated(edition: Edition): Boolean

    /** The titles with a file downloaded, and those with one that Paizo has updated since. */
    fun downloads(titles: List<LibraryTitle>): LibraryDownloads

    /**
     * Where a download of `edition` goes. Asked for when it starts and the same from then on, so a namesake that
     * joins the library later moves nothing. An edition downloaded before goes where it was.
     */
    fun placeFor(edition: Edition, title: LibraryTitle): BookPlace

    /** Records that the whole book is at `place` now. A copy at another place, from before, is deleted. */
    @Throws(IOException::class)
    fun keep(edition: Edition, place: BookPlace, downloaded: Instant)

    /** Deletes the book's files, then its record. Nothing happens for one that isn't downloaded. */
    @Throws(IOException::class)
    fun delete(edition: Edition)

    /** Deletes the book at `path` below the books folder, whatever title it was, and the records that name it. */
    @Throws(IOException::class)
    fun delete(path: String)

    /**
     * Deletes every book there is a record of, with its record. A file the app has no record of stays. A book that
     * can't be deleted keeps its record and doesn't keep the others; then this throws, for the first of them.
     */
    @Throws(IOException::class)
    fun deleteAll()
}
