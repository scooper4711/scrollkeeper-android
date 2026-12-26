package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.books.BookNames
import io.github.scooper4711.scrollkeeper.library.downloads.ConnectionLost
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadJob
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadParts
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadRunner
import io.github.scooper4711.scrollkeeper.library.downloads.EditionLookup
import io.github.scooper4711.scrollkeeper.library.downloads.JobState
import io.github.scooper4711.scrollkeeper.library.downloads.OwnedEdition
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The store's side of the downloads: it answers the runner's questions about the library and about links, shows the
 * runner's list and the shelf in the state, and passes on what the user asks for, in the order it was asked.
 */
internal class StoreDownloads(
    private val core: StoreCore,
    load: suspend () -> Unit
) : EditionLookup {
    private val environment = core.environment
    private val links = StoreLinks(core, load)
    private val asked = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val library = LibraryMemory(core)
    private var hasBegun = false

    /** The one runner of this library. The background job calls its `run`. */
    val runner = DownloadRunner(
        DownloadParts(
            library = this,
            links = links,
            fetcher = environment.devices.fetcher,
            shelf = environment.shelf,
            repository = environment.repository,
            network = environment.devices.network,
            starter = environment.devices.starter,
            clock = environment.now
        ),
        environment.dispatcher
    )

    /**
     * From memory, and from any thread. Throws `ConnectionLost` while the library isn't known, so that the download
     * waits as one whose connection was lost: null would end it for good, as a title that has left the library.
     */
    override fun find(job: DownloadJob): OwnedEdition? =
        library.find(job.packageID) ?: if (library.isWhole) null else throw ConnectionLost()

    /**
     * Once, when the library has been read: shows the downloads from now on, deletes the partial files nobody owns
     * and goes on with what an earlier process left.
     */
    suspend fun begin() {
        if (hasBegun) return
        hasBegun = true
        core.scope.launch { runner.jobs.collect { jobs -> core.show { it.copy(jobs = jobs) } } }
        core.scope.launch { runner.finishedCount.drop(1).collect { core.refreshShelf() } }
        onDisk { PartialSweep(environment, environment.devices.fetcher).sweep(library::find) }
        runner.resume()
        // Only now: nothing the user asks for starts a file while the partial files are swept.
        core.scope.launch { for (step in asked) attempt(step) }
    }

    /** Downloads the edition, again if it is on this device. One of the account's needs the account. */
    fun download(packageID: String) = ask {
        val owned = library.find(packageID) ?: return@ask
        if (owned.edition.entitlement !in BuiltInTitles && !core.current.isSignedIn) return@ask
        environment.password.userAsked()
        runner.add(owned.edition, owned.title)
    }

    fun retry(packageID: String) = ask {
        environment.password.userAsked()
        runner.retry(packageID)
    }

    fun cancel(packageID: String) = ask { leaving { runner.cancel(packageID) } }

    fun cancelAll() = ask { leaving { runner.cancelAll() } }

    fun dismiss(packageID: String) = ask { leaving { runner.dismiss(packageID) } }

    /** Deletes the book from this device. When it is still there afterward, the state says why. */
    fun delete(packageID: String) = ask {
        val owned = library.find(packageID) ?: return@ask
        try {
            onDisk { environment.shelf.delete(owned.edition) }
            core.refreshShelf()
        } catch (error: IOException) {
            core.refreshShelf()
            // Its files can be gone and only the record of it left, which is no book any more.
            if (packageID !in core.current.books) return@ask
            core.show { it.copy(undeleted = StoreWords.notDeleted(owned.edition.entitlement.displayName, error)) }
        }
    }

    /**
     * Empties the list, the failed ones too, after what the user asked for before. Returns once no file of the list
     * is being written and no link is on its way: nothing of the account is asked for afterward.
     */
    suspend fun clear() {
        val done = CompletableDeferred<Unit>()
        asked.send {
            try {
                clearNow()
            } finally {
                done.complete(Unit)
            }
        }
        done.await()
    }

    /** What the app needs to offer "save as" for a zip that isn't kept in the app; null for any other edition. */
    suspend fun fileToSaveElsewhere(packageID: String): SaveElsewhere? {
        val owned = library.find(packageID)?.takeIf { it.edition.isSavedElsewhere } ?: return null
        val file = onDisk { environment.shelf.files(owned.edition).firstOrNull() } ?: return null
        return SaveElsewhere(file, BookNames.suggestedFileName(owned.edition, owned.title))
    }

    private suspend fun clearNow() {
        val listed = runner.jobs.value.map { it.packageID }.toSet()
        leaving { runner.cancelAll() }
        runner.jobs.value.filterNot { it.state.isPending }.forEach { job -> leaving { runner.dismiss(job.packageID) } }
        // A file that was being written leaves the list once its writer has stopped.
        runner.jobs.first { jobs -> jobs.none { it.packageID in listed && it.state is JobState.InProgress } }
        links.join()
    }

    /**
     * Takes downloads off the list. The runner asks `find` for each, to delete its partial file, and while the
     * library isn't known that throws: the download has left the list by then and its bytes wait for the sweep, so
     * the step is taken again for the others. It ends, since each time one more has left.
     */
    private suspend fun leaving(step: suspend () -> Unit) {
        while (true) {
            try {
                return step()
            } catch (_: ConnectionLost) {
                // The list shows the change with the runner's next step, which this asks for.
                runner.hasUnfinished()
            }
        }
    }

    private fun ask(step: suspend () -> Unit) {
        asked.trySend(step)
    }

    /** A step that fails leaves the next ones their turn. What failed shows in the list, or not at all. */
    private suspend fun attempt(step: suspend () -> Unit) {
        try {
            step()
        } catch (error: CancellationException) {
            throw error
        } catch (_: IOException) {
            // The disk refused: the list in memory is the one that counts.
        } catch (_: RuntimeException) {
            // Android refused to start the background job. The next download asks for it again.
        }
    }

    private suspend fun <Result> onDisk(work: () -> Result): Result = withContext(environment.dispatcher) { work() }
}

/** A downloaded zip that the user saves where they choose, and the name to suggest for it. */
data class SaveElsewhere(val file: File, val suggestedName: String)
