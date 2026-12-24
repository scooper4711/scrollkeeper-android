package io.github.scooper4711.scrollkeeper.library.stored

import io.github.scooper4711.scrollkeeper.library.models.StoredDate
import java.io.File
import java.time.Instant
import kotlinx.serialization.Serializable

/**
 * Where one downloaded book is and since when. `file` is its path below the books folder, with `/`; for an unpacked
 * archive that of its folder. A path that could lead out of the books folder, or be that folder, is refused.
 */
@Serializable
data class DownloadRecord(
    val file: String,
    @Serializable(with = StoredDate::class) val downloaded: Instant,
    val archive: Boolean
) {
    init {
        require(staysInside(file)) { "A download's path must stay in the books folder" }
    }

    companion object {
        /** The empty part stands for an absolute path, a doubled slash and no path at all. */
        private val refusedParts = setOf("", ".", "..")

        /** False for a path that could lead out of the books folder, or be that folder. */
        fun staysInside(path: String): Boolean = path.split('/').none { it in refusedParts }
    }
}

/**
 * The books on disk, by package ID, `downloads.json`. A book counts as downloaded only with a record here.
 *
 * When the file can't be read it is set aside and the app goes on without records. The books stay on disk then, and
 * count as not downloaded until they are downloaded again; `filesWithoutRecord` finds those that nothing names.
 */
@Serializable
data class DownloadRecords(val downloads: Map<String, DownloadRecord> = emptyMap()) {
    fun with(packageID: String, record: DownloadRecord): DownloadRecords =
        DownloadRecords(downloads + (packageID to record))

    fun without(packageID: String): DownloadRecords = DownloadRecords(downloads - packageID)

    /** The files of the recorded packages that `includes` picks, where they are below `folder`, with their sizes. */
    fun filesBelow(folder: File, includes: (packageID: String) -> Boolean): List<FormerFile> =
        downloads.filterKeys(includes).values.map { record ->
            FormerFile(record.file, FinishedFiles.sizeOf(File(folder, record.file)))
        }.filter { it.size > 0 }

    /** The finished files below `folder` that no record names, for the app to offer to delete. */
    fun filesWithoutRecord(folder: File): List<File> {
        val (archives, files) = downloads.values.partition { it.archive }
        val known = files.map { it.file }.toSet()
        val unpacked = archives.map { it.file + "/" }
        return FinishedFiles.under(folder).filter { file ->
            val path = file.relativeTo(folder).invariantSeparatorsPath
            path !in known && unpacked.none(path::startsWith)
        }
    }
}
