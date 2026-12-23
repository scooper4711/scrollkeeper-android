package io.github.scooper4711.scrollkeeper.library.downloads

import io.github.scooper4711.scrollkeeper.library.books.ArchiveError
import io.github.scooper4711.scrollkeeper.library.books.ArchiveExtractor
import io.github.scooper4711.scrollkeeper.library.books.BookPlace
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** One try at one file: a fresh link, the bytes, and the file into its place on the shelf. */
internal class FileTransfer(private val parts: DownloadParts) {
    /** What one try has to tell when it ends: where its bytes are, how many there were, and the link to keep quiet. */
    private class Try {
        var partial: File? = null
        var lengthBefore = 0L
        var link: DownloadLink? = null
        var isInPlace = false

        val gained: Boolean
            get() = isInPlace || (partial?.length() ?: 0L) > lengthBefore
    }

    /** Never throws: a try that is canceled ends as cut off, like one that lost its connection. */
    suspend fun run(job: DownloadJob, onFraction: (Double) -> Unit): TransferEnd {
        val attempt = Try()
        return try {
            transfer(job, attempt, onFraction)
            TransferEnd.Finished
        } catch (error: Exception) {
            val isCut = !currentCoroutineContext().isActive || error is ConnectionLost || error is CancellationException
            if (isCut) TransferEnd.Cut(attempt.gained) else TransferEnd.Failed(words(error, attempt.link))
        }
    }

    private suspend fun transfer(job: DownloadJob, attempt: Try, onFraction: (Double) -> Unit) {
        val owned = parts.library.find(job) ?: throw DownloadFailure(FailureWords.notInLibrary(job.name))
        val place = parts.shelf.placeFor(owned.edition, owned.title)
        attempt.partial = place.partial
        attempt.lengthBefore = place.partial.length()
        val link = parts.links.link(owned.edition)
        attempt.link = link
        parts.fetcher.fetch(link, place.partial, onFraction)
        // Unpacking can't stop halfway, and a book in its place without a record would count as not downloaded.
        withContext(NonCancellable) { arrive(owned, place) }
        attempt.isInPlace = true
    }

    /** The whole file is there: it goes into its place, or is unpacked there, and only then is it recorded. */
    private fun arrive(owned: OwnedEdition, place: BookPlace) {
        try {
            if (place.isArchive) ArchiveExtractor.extract(place.partial, place.file) else move(place)
            parts.shelf.keep(owned.edition, place, parts.clock())
        } catch (error: IOException) {
            // Java's own words for a file that can't be written are its path.
            throw if (error is ArchiveError) error else DownloadFailure(wordsForWriting(error))
        } finally {
            parts.fetcher.discard(place.partial)
        }
    }

    private fun move(place: BookPlace) {
        Files.createDirectories(place.file.absoluteFile.toPath().parent)
        Files.move(
            place.partial.toPath(), place.file.toPath(),
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING
        )
    }

    private fun wordsForWriting(error: IOException): String =
        if (FailureWords.isFullDisk(error)) FailureWords.FULL_DISK else FailureWords.CANNOT_WRITE

    private fun words(error: Exception, link: DownloadLink?): String {
        if (FailureWords.isFullDisk(error)) return FailureWords.FULL_DISK
        val message = error.message?.takeIf { it.isNotBlank() } ?: FailureWords.UNKNOWN
        return link?.hiddenIn(message) ?: message
    }
}
