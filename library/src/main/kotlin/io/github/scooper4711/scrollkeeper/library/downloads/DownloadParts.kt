package io.github.scooper4711.scrollkeeper.library.downloads

import io.github.scooper4711.scrollkeeper.library.books.BookShelf
import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.stored.LibraryRepository
import java.io.File
import java.time.Instant

/** An edition with the title it belongs to, as the library has them now. */
data class OwnedEdition(val edition: Edition, val title: LibraryTitle)

/** The library as it is now. The queue keeps only identifiers, so that a new process can go on with it. */
fun interface EditionLookup {
    /** The edition a download is for, or null when the library no longer has it. Asked often: answer from memory. */
    fun find(job: DownloadJob): OwnedEdition?
}

/** Asks the edition's store for a link. */
fun interface LinkSource {
    /**
     * A link made now: one is asked for at every start of a file, since a link expires. Throws `ConnectionLost` when
     * the store couldn't be reached, and for nothing else: only that is tried again without the user.
     *
     * Anything else it throws ends the download as failed, with the error's message shown to the user. So a store
     * whose account was refused answers with its sign-in error, without sending the password again, and no run
     * comes back to it: only the user's Retry does.
     */
    suspend fun link(edition: Edition): DownloadLink
}

/** Brings a file from its link to this device. */
interface FileFetcher {
    /**
     * Fetches the file into `partial`, going on from the bytes an earlier try left there where the server allows it,
     * and returns once the whole file is there. `onFraction` is told how far it is, from any thread.
     *
     * Throws `ConnectionLost` when the connection was lost: the bytes stay. Anything else it throws ends the download
     * as failed, with the error's message shown to the user.
     */
    suspend fun fetch(link: DownloadLink, partial: File, onFraction: (Double) -> Unit)

    /** Deletes `partial` and what the fetcher keeps beside it. Never called while the file is being fetched. */
    fun discard(partial: File)
}

/** Whether the device has a network. A run waits for one itself, so that Android keeps the app awake meanwhile. */
interface NetworkWatch {
    val isConnected: Boolean

    /** Returns once there is a network: at once when there is one. */
    suspend fun awaitConnected()
}

/** Starts the background job that calls `DownloadRunner.run`, whether or not the app is on screen. */
fun interface RunStarter {
    /** Asked for only when no run is going. A job that waits for a later time is replaced by one that starts now. */
    fun startRun()
}

/** What the runner works with. There is one of each per process. */
class DownloadParts(
    val library: EditionLookup,
    val links: LinkSource,
    val fetcher: FileFetcher,
    val shelf: BookShelf,
    /** Keeps the queue's file. */
    val repository: LibraryRepository,
    val network: NetworkWatch,
    val starter: RunStarter,
    val clock: () -> Instant = Instant::now
)
