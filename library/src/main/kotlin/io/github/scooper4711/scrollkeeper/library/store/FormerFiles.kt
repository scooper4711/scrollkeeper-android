package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.stored.DownloadRecord
import io.github.scooper4711.scrollkeeper.library.stored.FinishedFiles
import io.github.scooper4711.scrollkeeper.library.stored.FormerFile
import io.github.scooper4711.scrollkeeper.library.stored.LibraryOwner
import java.io.File
import java.io.IOException
import kotlinx.coroutines.withContext

/** Books on this device that an earlier account downloaded and this library doesn't have. None: nothing to offer. */
data class FormerFiles(
    val count: Int = 0,
    val bytes: Long = 0,
    /** True from the replacement of the account until the user has read of it: until then the app says so unasked. */
    val isNew: Boolean = false
)

/** Offers to remove what an earlier account left, and removes it when the user says so (scrollkeeper#185). */
internal class FormerFilesOffer(private val core: StoreCore) {
    private val environment = core.environment

    /**
     * The user has read that there are such files: they opened Accounts, which offers them. That is on purpose
     * another moment than the Apple app's, whose line has a Keep button. The offer itself stays.
     *
     * Every new account is told, also of files that an account before the last one left: this user hasn't read of them.
     */
    fun dismissNotice() {
        core.changeSettings { it.copy(tellsOfFormerFiles = false) }
        core.show { it.copy(former = it.former.copy(isNew = false)) }
    }

    /** Before another account's list is known to its end, and signed out, there is nothing to offer. */
    fun withdraw() = core.show { it.copy(former = FormerFiles()) }

    /** Looks at what there is to offer, once the whole library is known to be that of the signed-in account. */
    suspend fun refresh() {
        val files = offered()
        val former = FormerFiles(files.size, files.sumOf(FormerFile::size), isNew(files))
        core.show { it.copy(former = former) }
    }

    /** Counts again as the user is asked about them. While the library is being listed the last count stands. */
    suspend fun recount() {
        if (!core.current.sync.isRunning) refresh()
    }

    /**
     * Removes what is offered at this moment. What can't be deleted stays, keeps nothing else from being deleted, and
     * stays on offer; the state says why. While the library is
     * being listed nobody can say what the account lacks: then nothing is removed, and the offer stands.
     */
    suspend fun remove() {
        if (!core.current.isSignedIn || core.current.sync.isRunning) return
        val files = offered()
        val refused = withContext(environment.dispatcher) { delete(files.map { it.path }) }
        core.refreshShelf()
        refresh()
        refused.firstOrNull()?.let { error ->
            core.show { it.copy(undeleted = StoreWords.notRemoved(refused.size, error)) }
        }
        if (core.current.former.count == 0) dismissNotice()
    }

    /** Deletes the books at these paths. Returns why those that are still there are. */
    private fun delete(paths: List<String>): List<IOException> {
        val refused = mutableMapOf<String, IOException>()
        for (path in paths) {
            try {
                environment.shelf.delete(path)
            } catch (error: IOException) {
                if (File(environment.booksDirectory, path).exists()) refused[path] = error
            }
        }
        try {
            core.accounts.forgetFiles(paths.toSet() - refused.keys)
        } catch (_: IOException) {
            // A path that stays noted names no file any more, and such a one isn't offered.
        }
        return refused.values.toList()
    }

    private fun isNew(files: List<FormerFile>) = core.settings.tellsOfFormerFiles && files.isNotEmpty()

    private suspend fun offered(): List<FormerFile> {
        val account = core.current.account as? AccountState.SignedIn ?: return emptyList()
        if (!core.isKnownToTheEnd || core.current.sync.isRunning) return emptyList()
        val packages = core.current.titles.flatMap { it.editions }.map { it.id }.toSet()
        return withContext(environment.dispatcher) { left(LibraryOwner.of(account.email), packages) }
    }

    private fun left(owner: String, packages: Set<String>): List<FormerFile> {
        if (core.accounts.owners()[core.source.key] != owner) return emptyList()
        val used = core.repository.loadDownloads().downloads.filterKeys { it in packages }.values.map { it.file }
        return core.accounts.formerDownloads()
            .filter { it.source == core.source.key && it.owner != owner }.flatMap { it.files }.distinctBy { it.path }
            .filter { file -> DownloadRecord.staysInside(file.path) && used.none { it.overlaps(file.path) } }
            .filter { it.size > 0 && FinishedFiles.sizeOf(File(environment.booksDirectory, it.path)) == it.size }
    }

    /** True when one of the two is the other, or a folder the other is in. */
    private fun String.overlaps(other: String) = this == other || startsWith("$other/") || other.startsWith("$this/")
}
