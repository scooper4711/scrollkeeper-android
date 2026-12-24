package io.github.scooper4711.scrollkeeper.library.stored

import java.io.File

/** The books on disk, without hidden files, such as an archive being unpacked, and partial downloads. */
internal object FinishedFiles {
    /** Appended to a file's name while it is being downloaded. */
    const val PARTIAL_EXTENSION = "download"

    /** The bytes of a book: of its file, or of all files of an unpacked archive. 0 when it isn't there. */
    fun sizeOf(book: File): Long = under(book).sumOf { it.length() }

    /** Every finished file below `folder`, in no particular order. */
    fun under(folder: File): List<File> = folder.walkTopDown()
        .onEnter { it == folder || !it.name.startsWith(".") }
        .filter { it.isFile && !it.name.startsWith(".") && it.extension != PARTIAL_EXTENSION }
        .toList()
}
