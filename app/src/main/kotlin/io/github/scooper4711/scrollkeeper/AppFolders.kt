package io.github.scooper4711.scrollkeeper

import java.io.File

/**
 * Where the app keeps what it keeps, below its private files folder. The backup rules and the provider name these
 * folders too, in XML, and `AppFoldersTest` holds the two against each other.
 */
class AppFolders(files: File) {
    /** The library's JSON files: `LibraryRepository`'s folder. */
    val library = File(files, LIBRARY)

    /** The downloaded books: `FileBookShelf`'s folder, and the only one another app is handed a file from. */
    val books = File(files, BOOKS)

    companion object {
        const val LIBRARY = "Library"
        const val BOOKS = "Books"
    }
}
