package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.stored.DownloadState
import java.io.File
import java.util.Locale

/** One file of a downloaded book. `name` leaves out the extension; `fileName` has it. */
data class BookFile(val file: File) {
    val name: String
        get() = file.nameWithoutExtension
    val fileName: String
        get() = file.name
}

/** The buttons of an edition, or what stands in their place. */
sealed interface EditionControls {
    /** Paizo has attached no file to it. */
    data object NotAvailable : EditionControls

    data object NotDownloaded : EditionControls

    data object Waiting : EditionControls

    data class Running(val fraction: Float) : EditionControls

    /**
     * On this device. `file` is what Open and Share take: null for an unpacked archive, whose files have buttons of
     * their own. A zip that isn't for reading in an app is only shared.
     */
    data class Downloaded(val canUpdate: Boolean, val file: BookFile?, val canOpen: Boolean) : EditionControls
}

/** A line under an edition: something to know, or a failure. */
data class EditionNote(val text: String, val isFailure: Boolean = false)

/** One edition of a title with its downloads (`EditionRow`). */
data class EditionState(
    val packageID: String,
    val label: String,
    val caption: String,
    val controls: EditionControls,
    val notes: List<EditionNote>,
    /** An unpacked archive's files; empty for a single file. */
    val files: List<BookFile>
) {
    /** "3 files". */
    val filesLabel: String
        get() = if (files.size == 1) "1 file" else "${files.size} files"

    companion object {
        internal fun of(edition: Edition, library: LibraryState, formats: DayFormats): EditionState {
            val book = library.books[edition.id] ?: BookOnDevice(emptyList())
            val job = library.jobs.firstOrNull { it.download.packageID == edition.id }
            val files = book.files.map(::BookFile)
            return EditionState(
                packageID = edition.id,
                label = edition.label,
                caption = caption(edition, formats),
                controls = controls(edition, book, job),
                notes = notes(book, job),
                files = if (edition.isUnpackedArchive) files else emptyList()
            )
        }

        private fun controls(edition: Edition, book: BookOnDevice, job: DownloadJob?): EditionControls = when {
            !edition.entitlement.hasFile -> EditionControls.NotAvailable
            job?.download?.state == DownloadState.Running -> EditionControls.Running(job.fraction)
            job?.download?.state == DownloadState.Waiting -> EditionControls.Waiting
            book.files.isEmpty() -> EditionControls.NotDownloaded
            edition.isUnpackedArchive -> EditionControls.Downloaded(book.isOutdated, null, canOpen = false)
            else -> EditionControls.Downloaded(
                book.isOutdated, BookFile(book.files.first()), canOpen = !edition.isSavedElsewhere
            )
        }

        private fun notes(book: BookOnDevice, job: DownloadJob?): List<EditionNote> = listOfNotNull(
            EditionNote("Paizo updated this file after you downloaded it.").takeIf { book.isOutdated },
            when (job?.download?.state) {
                DownloadState.Interrupted -> EditionNote("The download was interrupted and will resume.")
                DownloadState.Failed -> EditionNote(job.download.failure, isFailure = true)
                else -> null
            }
        )

        /** The format, how it is delivered and when Paizo last changed it. */
        private fun caption(edition: Edition, formats: DayFormats): String {
            val updated = edition.entitlement.dateUpdated ?: return delivery(edition)
            return delivery(edition) + " \u00B7 Updated " + formats.day(updated)
        }

        private fun delivery(edition: Edition): String {
            val count = edition.entitlement.assetCount
            return when {
                edition.isSavedElsewhere -> "ZIP, passed on with the share sheet"
                !edition.isUnpackedArchive -> edition.entitlement.fileExtension.uppercase(Locale.ROOT)
                count > 1 -> "$count files, delivered as a ZIP and unpacked"
                else -> "Delivered as a ZIP and unpacked"
            }
        }
    }
}
