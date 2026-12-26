package io.github.scooper4711.scrollkeeper.library.books

import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.query.LibraryDownloads
import io.github.scooper4711.scrollkeeper.library.stored.DownloadRecord
import io.github.scooper4711.scrollkeeper.library.stored.DownloadRecords
import io.github.scooper4711.scrollkeeper.library.stored.FinishedFiles
import io.github.scooper4711.scrollkeeper.library.stored.LibraryRepository
import java.io.File
import java.io.IOException
import java.time.Instant

/**
 * Books as plain files below one folder, `root`. A book is downloaded when `repository` has a record of it and its
 * file is there. There is one shelf per process, as there is one repository.
 */
class FileBookShelf(private val root: File, private val repository: LibraryRepository) : BookShelf {
    /** The paths given to downloads that aren't recorded yet, by package ID. */
    private val promised = mutableMapOf<String, String>()

    override fun files(edition: Edition): List<File> = files(edition, repository.loadDownloads())

    override fun isDownloaded(edition: Edition): Boolean = files(edition).isNotEmpty()

    override fun isOutdated(edition: Edition): Boolean = isOutdated(edition, repository.loadDownloads())

    override fun downloads(titles: List<LibraryTitle>): LibraryDownloads {
        val records = repository.loadDownloads()
        val recorded = titles.filter { title -> title.editions.any { it.id in records.downloads } }
        val downloaded = recorded.filter { title -> title.editions.any { files(it, records).isNotEmpty() } }
        val outdated = downloaded.filter { title -> title.editions.any { isOutdated(it, records) } }
        return LibraryDownloads(downloaded.map { it.id }.toSet(), outdated.map { it.id }.toSet())
    }

    override fun placeFor(edition: Edition, title: LibraryTitle): BookPlace = synchronized(promised) {
        val records = repository.loadDownloads().downloads
        val path = promised[edition.id]
            ?: records[edition.id]?.takeIf { it.fits(edition) }?.file
            ?: freePath(edition, title, records)
        promised[edition.id] = path
        BookPlace(path, File(root, path), edition.isUnpackedArchive)
    }

    override fun keep(edition: Edition, place: BookPlace, downloaded: Instant) {
        val before = repository.loadDownloads().downloads[edition.id]
        val record = DownloadRecord(place.path, downloaded, place.isArchive)
        repository.updateDownloads { it.with(edition.id, record) }
        synchronized(promised) { promised.remove(edition.id) }
        if (before != null && before.file != place.path) deleteFiles(before.file)
    }

    override fun delete(edition: Edition) {
        val record = repository.loadDownloads().downloads[edition.id] ?: return
        deleteFiles(record.file)
        repository.updateDownloads { it.without(edition.id) }
    }

    override fun delete(path: String) {
        require(DownloadRecord.staysInside(path)) { "Only a book below the books folder is deleted" }
        deleteFiles(path)
        repository.updateDownloads { records -> DownloadRecords(records.downloads.filterValues { it.file != path }) }
    }

    override fun deleteAll() {
        val refused = mutableMapOf<String, IOException>()
        for ((id, record) in repository.loadDownloads().downloads) {
            try {
                deleteFiles(record.file)
            } catch (error: IOException) {
                refused[id] = error
            }
        }
        repository.updateDownloads { records -> DownloadRecords(records.downloads.filterKeys { it in refused }) }
        refused.values.firstOrNull()?.let { throw it }
    }

    private fun files(edition: Edition, records: DownloadRecords): List<File> {
        val record = records.downloads[edition.id] ?: return emptyList()
        val files = filesOnDisk(record)
        return if (record.archive) BookNames.inReadingOrder(files, File(root, record.file)) else files
    }

    /** In no particular order: that is work, and not needed to know whether a book is there. */
    private fun filesOnDisk(record: DownloadRecord): List<File> {
        val file = File(root, record.file)
        return when {
            record.archive -> FinishedFiles.under(file)
            file.isFile -> listOf(file)
            else -> emptyList()
        }
    }

    private fun isOutdated(edition: Edition, records: DownloadRecords): Boolean {
        val updated = edition.entitlement.dateUpdated ?: return false
        val record = records.downloads[edition.id] ?: return false
        return updated > record.downloaded && filesOnDisk(record).isNotEmpty()
    }

    /** False when Paizo has replaced a PDF with a zip or the other way around, which needs another kind of place. */
    private fun DownloadRecord.fits(edition: Edition): Boolean =
        archive == edition.isUnpackedArchive && (archive || file.endsWith(BookNames.extension(edition)))

    private fun freePath(edition: Edition, title: LibraryTitle, records: Map<String, DownloadRecord>): String {
        val taken = (records.filterKeys { it != edition.id }.values.map { it.file } + promised.values)
            .map { it.lowercase() }.toSet()
        val paths = BookNames.paths(edition, title)
        return paths.firstOrNull { it.lowercase() !in taken } ?: paths.last()
    }

    private fun deleteFiles(path: String) {
        val file = File(root, path)
        file.deleteTree()
        // The title's folder goes with its last book; `delete` leaves a folder that holds anything.
        file.parentFile?.takeIf { it != root }?.delete()
    }
}
