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
    private var isNew = false

    /** Another account's sign-in replaced the list: the offer waits until the new one is known to its end. */
    fun noteReplaced() {
        isNew = true
        withdraw()
    }

    /** The user has read that there are such files. The offer itself stays. */
    fun dismissNotice() {
        isNew = false
        core.show { it.copy(former = it.former.copy(isNew = false)) }
    }

    fun withdraw() = core.show { it.copy(former = FormerFiles()) }

    /** Looks at what there is to offer, once the whole library is known to be that of the signed-in account. */
    suspend fun refresh() {
        val files = offered()
        val former = FormerFiles(files.size, files.sumOf(FormerFile::size), isNew && files.isNotEmpty())
        core.show { it.copy(former = former) }
    }

    /** Removes what is offered at this moment. What can't be deleted stays, and stays on offer. */
    suspend fun remove() {
        val files = offered()
        withContext(environment.dispatcher) {
            try {
                files.forEach { environment.shelf.delete(it.path) }
                core.accounts.forgetFiles(files.map { it.path }.toSet())
            } catch (_: IOException) {
                // Shown again below, with what is left.
            }
        }
        core.refreshShelf()
        refresh()
    }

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
