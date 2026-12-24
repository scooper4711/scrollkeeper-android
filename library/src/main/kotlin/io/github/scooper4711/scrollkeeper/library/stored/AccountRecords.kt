package io.github.scooper4711.scrollkeeper.library.stored

import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** Whose list the catalog is: a mark made from the account's email address, never the address (scrollkeeper#185). */
object LibraryOwner {
    /** Matches no account. */
    const val NOBODY = ""

    /** The same mark as the Apple app's, whatever the address's case and the spaces around it. */
    fun of(email: String): String {
        val address = email.trim().lowercase(Locale.ROOT)
        return MessageDigest.getInstance("SHA-256").digest(address.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

/** A downloaded file, below the books folder, and its size in bytes; of an unpacked archive, that of all its files. */
@Serializable
data class FormerFile(val path: String, val size: Long)

/** What an account that another one replaced had downloaded. Kept so that the user can be offered to remove it. */
@Serializable
data class FormerDownloads(val source: String, val owner: String, val files: List<FormerFile>)

/**
 * Whose list the catalog is, `libraryOwners.json`, and what replaced accounts had downloaded, `formerDownloads.json`.
 * Neither is in a backup. Everything written is on the disk when the call returns, or the call throws.
 *
 * A file that can't be read counts as missing. Every call reads or writes a file: not for the main thread.
 */
class AccountRecords(directory: File) {
    private val ownersFile = File(directory, "libraryOwners.json")
    private val formerFile = File(directory, "formerDownloads.json")

    /** By the stores' keys. One without an entry is not known. */
    @Synchronized
    fun owners(): Map<String, String> = StoredJson.read(ownersFile, owners).orEmpty()

    @Synchronized
    @Throws(IOException::class)
    fun setOwner(source: LibrarySource, owner: String) =
        StoredJson.write(ownersFile, owners, (owners() + (source.key to owner)).toSortedMap())

    @Synchronized
    fun formerDownloads(): List<FormerDownloads> = StoredJson.read(formerFile, former).orEmpty()

    /**
     * Notes what the account `owner` leaves behind. Each file is in one entry: those of the titles it `listed` move
     * here from earlier ones, which may know them by an older size, and of the others those that no entry names.
     */
    @Synchronized
    @Throws(IOException::class)
    fun noteFormerDownloads(source: LibrarySource, owner: String, listed: List<FormerFile>, others: List<FormerFile>) {
        val moved = listed.map { it.path }.toSet()
        val earlier = formerDownloads().filterNot { it.source == source.key && it.owner == owner }
            .map { entry -> entry.copy(files = entry.files.filter { it.path !in moved }) }
        val named = earlier.flatMap { it.files }.map { it.path }.toSet()
        val files = (listed + others.filter { it.path !in named }).sortedBy { it.path }
        val entries = earlier + FormerDownloads(source.key, owner, files)
        StoredJson.write(formerFile, former, entries.filter { it.files.isNotEmpty() })
    }

    /** Drops the files of these paths, which are gone. */
    @Synchronized
    @Throws(IOException::class)
    fun forgetFiles(paths: Set<String>) {
        val left = formerDownloads().map { entry -> entry.copy(files = entry.files.filter { it.path !in paths }) }
        StoredJson.write(formerFile, former, left.filter { it.files.isNotEmpty() })
    }

    /** Deletes both files, so that nothing here says whose library was on this device. */
    @Synchronized
    @Throws(IOException::class)
    fun removeAll() = listOf(ownersFile, formerFile).forEach { Files.deleteIfExists(it.toPath()) }

    private companion object {
        val owners = MapSerializer(String.serializer(), String.serializer())
        val former = ListSerializer(FormerDownloads.serializer())
    }
}
