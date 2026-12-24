package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.downloads.JobState
import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.store.BookOnDevice
import io.github.scooper4711.scrollkeeper.library.store.BuiltInTitles
import io.github.scooper4711.scrollkeeper.library.store.LibraryState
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

    /** Not on this device, and nobody is signed in to download it for. */
    data object NeedsAccount : EditionControls

    data object Waiting : EditionControls

    data class Running(val fraction: Float) : EditionControls

    /**
     * On this device. `file` is what Open and Share take: null for an unpacked archive, whose files have buttons of
     * their own. A zip that isn't for reading in an app is only shared. Downloading it again takes an account.
     */
    data class Downloaded(
        val canUpdate: Boolean, val file: BookFile?, val canOpen: Boolean, val canDownloadAgain: Boolean = true
    ) : EditionControls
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
            val job = library.jobs.firstOrNull { it.packageID == edition.id }
            val files = book.files.map(::BookFile)
            val hasAccount = library.isSignedIn || edition.entitlement in BuiltInTitles
            return EditionState(
                packageID = edition.id,
                label = edition.label,
                caption = caption(edition, formats),
                controls = controls(edition, book, job?.state).let { if (hasAccount) it else it.withoutAccount() },
                notes = notes(book, job?.state),
                files = if (edition.isUnpackedArchive) files else emptyList()
            )
        }

        private fun controls(edition: Edition, book: BookOnDevice, job: JobState?): EditionControls = when {
            !edition.entitlement.hasFile -> EditionControls.NotAvailable
            job is JobState.InProgress -> EditionControls.Running(job.fraction.toFloat())
            job?.isPending == true -> EditionControls.Waiting
            book.files.isEmpty() -> EditionControls.NotDownloaded
            edition.isUnpackedArchive -> EditionControls.Downloaded(book.isOutdated, null, canOpen = false)
            else -> EditionControls.Downloaded(
                book.isOutdated, BookFile(book.files.first()), canOpen = !edition.isSavedElsewhere
            )
        }

        private fun EditionControls.withoutAccount(): EditionControls = when (this) {
            EditionControls.NotDownloaded -> EditionControls.NeedsAccount
            is EditionControls.Downloaded -> copy(canUpdate = false, canDownloadAgain = false)
            else -> this
        }

        private fun notes(book: BookOnDevice, job: JobState?): List<EditionNote> = listOfNotNull(
            EditionNote("Paizo updated this file after you downloaded it.").takeIf { book.isOutdated },
            when (job) {
                JobState.WaitingForNetwork -> EditionNote("The download goes on when the network is back.")
                JobState.Interrupted -> EditionNote("The download was interrupted and will resume.")
                is JobState.Failed -> EditionNote(job.message, isFailure = true)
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
