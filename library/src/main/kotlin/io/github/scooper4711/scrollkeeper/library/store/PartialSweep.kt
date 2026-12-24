package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.books.ArchiveExtractor
import io.github.scooper4711.scrollkeeper.library.books.deleteTree
import io.github.scooper4711.scrollkeeper.library.downloads.FileFetcher
import io.github.scooper4711.scrollkeeper.library.downloads.OwnedEdition
import io.github.scooper4711.scrollkeeper.library.stored.FinishedFiles
import java.io.File
import java.io.IOException

/**
 * Deletes the partial downloads that no download owns any more: of one that was taken off the list while its title
 * was away, or by a version that named them otherwise. Nothing else removes those, and they can be large.
 *
 * Only below the books' folder, only files with the ending the shelf gives a partial download, never inside an
 * unpacked archive, whose files are the publisher's, and never one that a download in the queue goes on with.
 */
internal class PartialSweep(private val environment: LibraryEnvironment, private val fetcher: FileFetcher) {
    /**
     * `find` answers for the queue's downloads. When it doesn't know one of them, nothing is swept: that one's
     * partial file can't be told from the others.
     */
    fun sweep(find: (packageID: String) -> OwnedEdition?) {
        val queued = environment.repository.loadQueue().items.map { find(it.packageID) }
        if (queued.any { it == null }) return
        val kept = queued.filterNotNull()
            .map { environment.shelf.placeFor(it.edition, it.title).partial.absoluteFile }.toSet()
        partials().filter { it.absoluteFile !in kept }.forEach(fetcher::discard)
    }

    /**
     * Deletes everything unfinished, while no download is on the list: the partial files, and the folders of archives
     * whose unpacking the process's end cut short. Throws when some of it is still there.
     */
    @Throws(IOException::class)
    fun sweepAll() {
        partials().forEach(fetcher::discard)
        val folders = folders()
        folders.flatMap { it.listFiles().orEmpty().toList() }.filter(ArchiveExtractor::isStaging)
            .forEach { it.deleteTree() }
        // `delete` leaves a folder that holds anything.
        val titles = folders.filter { it != environment.booksDirectory }
        titles.sortedByDescending { it.path.length }.forEach { it.delete() }
        if (partials().isNotEmpty()) throw IOException("Deleting the partial downloads failed: a file is left")
    }

    private fun partials(): List<File> = folders().flatMap { it.listFiles().orEmpty().toList() }
        .filter { it.isFile && it.extension == FinishedFiles.PARTIAL_EXTENSION }

    /** The folders the app downloads into, the books' own first; not the unpacked archives, nor hidden ones. */
    private fun folders(): List<File> {
        val root = environment.booksDirectory
        val unpacked = environment.repository.loadDownloads().downloads.values
            .filter { it.archive }.map { File(root, it.file).absoluteFile }.toSet()
        return root.walkTopDown()
            .onEnter { it == root || (!it.name.startsWith(".") && it.absoluteFile !in unpacked) }
            .filter { it.isDirectory }
            .toList()
    }
}
