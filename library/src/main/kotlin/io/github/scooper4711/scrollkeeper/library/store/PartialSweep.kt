package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.downloads.FileFetcher
import io.github.scooper4711.scrollkeeper.library.downloads.OwnedEdition
import io.github.scooper4711.scrollkeeper.library.stored.FinishedFiles
import java.io.File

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

    private fun partials(): List<File> {
        val root = environment.booksDirectory
        val unpacked = environment.repository.loadDownloads().downloads.values
            .filter { it.archive }.map { File(root, it.file).absoluteFile }.toSet()
        return root.walkTopDown()
            .onEnter { it == root || (!it.name.startsWith(".") && it.absoluteFile !in unpacked) }
            .filter { it.isFile && it.extension == FinishedFiles.PARTIAL_EXTENSION }
            .toList()
    }
}
