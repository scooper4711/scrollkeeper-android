package io.github.scooper4711.scrollkeeper.library.stored

import io.github.scooper4711.scrollkeeper.library.checks.UpdateCheckLog
import io.github.scooper4711.scrollkeeper.library.models.ClassificationChoice
import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import io.github.scooper4711.scrollkeeper.library.rules.CatalogSnapshot
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** The files with what the user entered, which no store can give back. */
enum class UserDataFile(val fileName: String) {
    Tags("userdata.json"),
    Choices("choices.json")
}

/** A save was refused because the stored file is there but couldn't be read (scrollkeeper#169). */
class UnreadableFileError(val operation: String, val file: UserDataFile) :
    IOException("$operation ${file.fileName} failed: the stored file can't be read, and stays as it is.")

/**
 * Reads and writes the library's JSON files in the app's data folder: the catalog and what the user entered, with the
 * Apple app's names and fields, and this app's own settings, downloads and queue.
 *
 * **There is one repository per process**, shared by the screens and the background work. Every call takes its one
 * lock, and the `update` functions hold it from reading to writing, so no change is lost between two of them. Every
 * call reads or writes a file: not for the main thread.
 */
class LibraryRepository(private val directory: File) {
    private val lock = Any()
    private val readUserFiles = mutableSetOf<UserDataFile>()
    private val unreadable = mutableSetOf<UserDataFile>()
    private val settings = VersionedFile(file("settings.json"), LibrarySettings.serializer(), LibrarySettings())
    private val downloads = VersionedFile(file("downloads.json"), DownloadRecords.serializer(), DownloadRecords())
    private val queue = VersionedFile(file("queue.json"), DownloadQueue.serializer(), DownloadQueue())

    /** The user's files that are there but couldn't be read. They are never written over. */
    val unreadableFiles: Set<UserDataFile>
        get() = synchronized(lock) { unreadable.toSet() }

    /**
     * True when the last `load` read the list of what the account owns. False when that file is missing or can't be
     * read: whatever the settings say of it, the library has to be listed again.
     */
    var hasCatalog = false
        private set

    /**
     * The stored catalog. Files that are missing or unreadable give empty parts; `unreadableFiles` then names the
     * user's own.
     */
    fun load(): CatalogSnapshot = synchronized(lock) {
        val entitlements = StoredJson.read(file(CATALOG), entitlementsSerializer)
        hasCatalog = entitlements != null
        CatalogSnapshot(
            entitlements = entitlements.orEmpty(),
            metadata = StoredJson.read(file(METADATA), metadataSerializer).orEmpty(),
            tags = readUserData(UserDataFile.Tags, tagsSerializer),
            choices = readUserData(UserDataFile.Choices, choicesSerializer)
        )
    }

    /** When editions were last checked for an update. Empty when missing or unreadable. */
    fun loadUpdateChecks(): UpdateCheckLog = synchronized(lock) {
        StoredJson.read(file(UPDATE_CHECKS), UpdateCheckLog.serializer()) ?: UpdateCheckLog()
    }

    fun saveUpdateChecks(log: UpdateCheckLog) = synchronized(lock) {
        val sorted = log.copy(lastChecked = log.lastChecked.toSortedMap())
        StoredJson.write(file(UPDATE_CHECKS), UpdateCheckLog.serializer(), sorted)
    }

    fun saveEntitlements(entitlements: List<Entitlement>) = synchronized(lock) {
        StoredJson.write(file(CATALOG), entitlementsSerializer, entitlements)
    }

    fun saveMetadata(metadata: Map<String, ProductMetadata>) = synchronized(lock) {
        StoredJson.write(file(METADATA), metadataSerializer, metadata.toSortedMap())
    }

    /** Stores all of `tags`, also those of titles the catalog doesn't have. */
    @Throws(IOException::class)
    fun saveTags(tags: Map<String, List<String>>) = saveUserData(UserDataFile.Tags, tagsSerializer, tags)

    /** Stores all of `choices`, also those of titles the catalog doesn't have. */
    @Throws(IOException::class)
    fun saveChoices(choices: Map<String, ClassificationChoice>) =
        saveUserData(UserDataFile.Choices, choicesSerializer, choices)

    /** Renames an unreadable file to a free name beside it, so that a new one can be written. It is never deleted. */
    @Throws(IOException::class)
    fun setAside(file: UserDataFile): Unit = synchronized(lock) {
        StoredJson.setAside(file(file.fileName))
        unreadable.remove(file)
    }

    /**
     * Deletes what was fetched from the account: the catalog, the metadata and the update checks. The user's tags and
     * chosen types and game systems stay, and so do this app's own files.
     */
    @Throws(IOException::class)
    fun removeAccountData() = synchronized(lock) {
        for (name in listOf(CATALOG, METADATA, UPDATE_CHECKS)) Files.deleteIfExists(file(name).toPath())
    }

    /** Deletes the user's tags, types and games, those that were set aside too. Only for a user who chose that. */
    @Throws(IOException::class)
    fun removeUserData() = synchronized(lock) {
        for (kind in UserDataFile.entries) {
            Files.deleteIfExists(file(kind.fileName).toPath())
            StoredJson.setAsideCopies(file(kind.fileName)).forEach { Files.deleteIfExists(it.toPath()) }
            unreadable.remove(kind)
        }
    }

    fun loadSettings(): LibrarySettings = synchronized(lock) { settings.load() }

    @Throws(IOException::class)
    fun updateSettings(change: (LibrarySettings) -> LibrarySettings): LibrarySettings = settings.update(change)

    fun loadDownloads(): DownloadRecords = synchronized(lock) { downloads.load() }

    @Throws(IOException::class)
    fun updateDownloads(change: (DownloadRecords) -> DownloadRecords): DownloadRecords = downloads.update(change)

    /** The queue as it was stored: the app applies `DownloadQueue.afterRestart` to it once, when it starts. */
    fun loadQueue(): DownloadQueue = synchronized(lock) { queue.load() }

    @Throws(IOException::class)
    fun updateQueue(change: (DownloadQueue) -> DownloadQueue): DownloadQueue = queue.update(change)

    /**
     * The finished files below the books folder that no record names, for the app to offer to delete. A download that
     * has just been moved into place is one until its record is stored, so not while downloads run.
     */
    fun filesWithoutRecord(books: File): List<File> = loadDownloads().filesWithoutRecord(books)

    private fun <T : Any> VersionedFile<T>.update(change: (T) -> T): T = synchronized(lock) {
        change(load()).also(::save)
    }

    private fun <T : Any> readUserData(file: UserDataFile, serializer: KSerializer<Map<String, T>>): Map<String, T> {
        val stored = StoredJson.read(file(file.fileName), serializer)
        readUserFiles.add(file)
        if (stored == null && file(file.fileName).exists()) unreadable.add(file)
        return stored.orEmpty()
    }

    /** Reads the file first if nobody has, so that a save before `load` can't write over an unreadable one either. */
    private fun <T : Any> saveUserData(
        file: UserDataFile, serializer: KSerializer<Map<String, T>>, value: Map<String, T>
    ) = synchronized(lock) {
        if (file !in readUserFiles) readUserData(file, serializer)
        if (file in unreadable) throw UnreadableFileError("Saving", file)
        StoredJson.write(file(file.fileName), serializer, value.toSortedMap())
    }

    private fun file(name: String) = File(directory, name)

    private companion object {
        const val CATALOG = "catalog.json"
        const val METADATA = "metadata.json"
        const val UPDATE_CHECKS = "updatechecks.json"

        val entitlementsSerializer = ListSerializer(Entitlement.serializer())
        val metadataSerializer = MapSerializer(String.serializer(), ProductMetadata.serializer())
        val tagsSerializer = MapSerializer(String.serializer(), ListSerializer(String.serializer()))
        val choicesSerializer = MapSerializer(String.serializer(), ClassificationChoice.serializer())
    }
}
