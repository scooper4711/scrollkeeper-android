package io.github.scooper4711.scrollkeeper.library.books

import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile

/** An archive couldn't be unpacked. The message is for the user. */
class ArchiveError(val archiveName: String, val detail: String, cause: Throwable) :
    IOException("Unpacking $archiveName failed: $detail", cause)

/** Unpacks zip archives. */
object ArchiveExtractor {
    private const val STAGING = ".unpacking"
    private const val RESOURCE_FORKS = "__MACOSX"
    private const val OLD_NAMES = "IBM437"
    private const val REPLACEMENT = '\uFFFD'
    private const val DAMAGED = "the archive is damaged."
    private val uploadPrefix = TextPattern("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}-")

    /**
     * Unpacks `archive` into `folder`, replacing it. The folder only appears once the whole archive has been unpacked.
     * Paizo prefixes file names with an upload identifier (`beb8a193-...-PZO15223E.pdf`); the prefix is removed. An
     * archive with an entry that would leave the folder is refused. There is no limit on how much it may unpack to.
     */
    @Throws(IOException::class)
    fun extract(archive: File, folder: File) {
        val staging = folder.absoluteFile.resolveSibling(".${folder.name}$STAGING")
        staging.deleteTree()
        Files.createDirectories(staging.toPath())
        try {
            unzip(archive, staging)
            removeUploadPrefixes(staging)
            folder.deleteTree()
            Files.move(staging.toPath(), folder.toPath())
        } finally {
            staging.deleteRecursively()
        }
    }

    /** True for the folder an archive is unpacked in. One that no unpacking is using was left by a cut-off one. */
    internal fun isStaging(file: File): Boolean =
        file.isDirectory && file.name.startsWith(".") && file.name.endsWith(STAGING)

    private fun unzip(archive: File, folder: File) = try {
        open(archive).use { zip -> zip.entries().asSequence().forEach { unpack(it, zip, folder.toPath()) } }
    } catch (error: IOException) {
        throw ArchiveError(archive.name, describe(error), error)
    } catch (error: IllegalArgumentException) {
        // A name that is no text, or no path.
        throw ArchiveError(archive.name, DAMAGED, error)
    }

    /**
     * Reads names as UTF-8, whether or not the archive says they are: archives made on a Mac don't. One with a name
     * that can't be UTF-8 is read in the character set of the first zip programs, where this device has it. The
     * desktop's Java refuses such an archive when it is opened, and Android 10 when its names are read. Android 17
     * refuses nothing and puts a replacement character into the name.
     */
    private fun open(archive: File): ZipFile = try {
        withReadableNames(ZipFile(archive))
    } catch (error: ZipException) {
        openWithOldNames(archive, error)
    } catch (error: IllegalArgumentException) {
        openWithOldNames(archive, error)
    }

    private fun withReadableNames(zip: ZipFile): ZipFile = try {
        zip.apply { require(entries().asSequence().none { REPLACEMENT in it.name }) { "A name isn't UTF-8" } }
    } catch (error: IllegalArgumentException) {
        zip.close()
        throw error
    }

    private fun openWithOldNames(archive: File, error: Exception): ZipFile {
        if (!Charset.isSupported(OLD_NAMES)) throw error
        return ZipFile(archive, Charset.forName(OLD_NAMES))
    }

    private fun unpack(entry: ZipEntry, zip: ZipFile, folder: Path) {
        val destination = folder.resolve(entry.name).normalize()
        if (!destination.startsWith(folder)) throw IOException("it has a file that belongs outside its folder.")
        when {
            destination.startsWith(folder.resolve(RESOURCE_FORKS)) -> return
            entry.isDirectory -> Files.createDirectories(destination)
            else -> copy(entry, zip, destination)
        }
    }

    /** Compares the checksum too, which `ZipFile` leaves to its caller. */
    private fun copy(entry: ZipEntry, zip: ZipFile, destination: Path) {
        Files.createDirectories(destination.parent)
        CheckedInputStream(zip.getInputStream(entry), CRC32()).use { contents ->
            Files.copy(contents, destination)
            if (contents.checksum.value != entry.crc) throw ZipException("${entry.name} has another checksum")
        }
    }

    private fun describe(error: IOException): String =
        if (error is ZipException || error is EOFException) DAMAGED else error.message ?: "the disk can't be written."

    private fun removeUploadPrefixes(folder: File) = folder.walkBottomUp().filter { it != folder }.forEach { file ->
        val tidyName = uploadPrefix.removingMatches(file.name)
        val renamed = file.resolveSibling(tidyName)
        if (tidyName != file.name && tidyName.isNotEmpty() && !renamed.exists()) file.renameTo(renamed)
    }
}
