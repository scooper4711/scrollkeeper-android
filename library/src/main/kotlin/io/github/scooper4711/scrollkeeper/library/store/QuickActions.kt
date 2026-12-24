package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.books.BookNames
import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.models.EditionKind
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import java.io.File

/** What can be done with a title at a glance, without opening its details. */
data class QuickActions(
    /** The copy on this device to open, when there is one. */
    val open: Edition? = null,
    /** The edition to download: the preferred one when nothing is here, or the copy that Paizo has updated since. */
    val download: Edition? = null,
    /** True when `download` replaces an out-of-date copy. */
    val isUpdate: Boolean = false
) {
    companion object {
        /** The quick actions for `title`, given the books on this device by edition (`LibraryStoreState.books`). */
        fun of(title: LibraryTitle, books: Map<String, BookOnDevice>): QuickActions {
            val editions = title.editions.filter(::isQuickDownloadable)
                .sortedWith(compareBy(::downloadPreference, { it.entitlement.source.ordinal }))
            val here = editions.filter { it.id in books }
            val outdated = here.firstOrNull { books.getValue(it.id).isOutdated }
            return when {
                outdated != null -> QuickActions(here.first(), outdated, isUpdate = true)
                here.isEmpty() -> QuickActions(download = editions.firstOrNull())
                else -> QuickActions(open = here.first())
            }
        }

        /**
         * What opening a download opens: the file itself, or the book when an unpacked archive holds one beside its
         * maps or posters. Null when it holds several books, and the user has to pick one.
         */
        fun fileToOpen(book: BookOnDevice): File? =
            book.files.singleOrNull() ?: book.files.filterNot(BookNames::isExtra).singleOrNull()

        /**
         * Lower is preferred when one edition has to be picked for the user: the single file over the chapters, a PDF
         * over an ePub, full quality over lite.
         */
        private fun downloadPreference(edition: Edition): Int = when (edition.kind) {
            EditionKind.SingleFile -> SINGLE_FILE
            EditionKind.FilePerChapter -> FILE_PER_CHAPTER
            EditionKind.LiteSingleFile -> LITE_SINGLE_FILE
            EditionKind.LiteFilePerChapter -> LITE_FILE_PER_CHAPTER
            EditionKind.Epub -> EPUB
            EditionKind.Other -> if (edition.entitlement.fileExtension == "pdf") OTHER_PDF else OTHER
        }

        /**
         * False for editions that can't be fetched with one tap: those Paizo has attached no file to, and asset
         * packs, which ask where to be saved.
         */
        private fun isQuickDownloadable(edition: Edition): Boolean =
            edition.entitlement.hasFile && !edition.isSavedElsewhere

        private const val SINGLE_FILE = 0
        private const val OTHER_PDF = 1
        private const val FILE_PER_CHAPTER = 2
        private const val LITE_SINGLE_FILE = 3
        private const val LITE_FILE_PER_CHAPTER = 4
        private const val OTHER = 5
        private const val EPUB = 6
    }
}
