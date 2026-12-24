package io.github.scooper4711.scrollkeeper.library.books

import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.text.FileNameSanitizer
import io.github.scooper4711.scrollkeeper.library.text.TextOrder
import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import io.github.scooper4711.scrollkeeper.library.text.characterCount
import io.github.scooper4711.scrollkeeper.library.text.firstCharacters
import java.io.File

/**
 * Names books by what their store calls them: `<title>/<edition>.<ext>`, or `<title>/<edition>` for the folder of an
 * unpacked archive.
 */
internal object BookNames {
    private const val SHORT_ID = 8

    /**
     * Android's file systems take names of 255 bytes, and 120 characters of Japanese are 360. The rest is room for
     * what is added while a book is downloaded and unpacked.
     */
    private const val MAXIMUM_BYTES = 200
    private val extraFile = TextPattern("""\bmaps?\b|poster|handouts?|\bpawns?\b|\btokens?\b""")

    /**
     * An archive's files, all below `folder`: the book before what comes with it, "2" before "10". Each name is looked
     * at once, not at every comparison, since an archive can hold hundreds.
     */
    fun inReadingOrder(files: List<File>, folder: File): List<File> =
        files.map { Triple(it, isExtra(it), TextOrder.Key(it.path.removePrefix(folder.path))) }
            .sortedWith(compareBy({ it.second }, { it.third }))
            .map { it.first }

    /**
     * True for a file that comes with the book rather than being it: its interactive maps, poster or handouts. Those
     * come last, so the book is what opens first.
     */
    fun isExtra(file: File): Boolean {
        // "Vol. 2 maps" has no extension, though it has a dot.
        val isWholeName = ' ' in file.extension
        return extraFile.matches(if (isWholeName) file.name else file.nameWithoutExtension)
    }

    /** The file name offered when the user is asked where to save an edition. */
    fun suggestedFileName(edition: Edition, title: LibraryTitle): String =
        named(edition, namesakeEnding(edition, title), extension(edition))

    /**
     * The paths for `edition`, the preferred one first. The others, with more of its identifier, are for when another
     * book already has that one, as when two titles differ only in a character a file name can't have.
     */
    fun paths(edition: Edition, title: LibraryTitle): List<String> {
        val folder = shortened(title.title, "", "")
        val endings = listOf(
            namesakeEnding(edition, title), ending(edition.id.take(SHORT_ID)), ending(edition.id)
        )
        val extension = if (edition.isUnpackedArchive) "" else extension(edition)
        return endings.map { folder + "/" + named(edition, it, extension) }.distinct()
    }

    fun extension(edition: Edition): String =
        edition.entitlement.fileExtension.let { if (it.isEmpty()) "" else ".$it" }

    /**
     * Entitlements of one title can share a name; those get part of their identifier appended. A Paizo edition is
     * compared with Paizo's only. A copy bought from another store always carries its store's name ("Player Core
     * (DriveThruRPG)"), and its identifier too when one store has two of the name.
     */
    private fun namesakeEnding(edition: Edition, title: LibraryTitle): String {
        val entitlement = edition.entitlement
        val hasNamesake = title.editions.map { it.entitlement }
            .count { it.displayName == entitlement.displayName && it.source == entitlement.source } > 1
        val store = entitlement.source.label
        return when {
            entitlement.source == LibrarySource.Paizo -> if (hasNamesake) ending(edition.id.take(SHORT_ID)) else ""
            hasNamesake -> ending(store + " " + edition.id.takeLast(SHORT_ID))
            else -> ending(store)
        }
    }

    private fun ending(text: String): String = " (${FileNameSanitizer.sanitize(text)})"

    private fun named(edition: Edition, ending: String, extension: String): String =
        shortened(edition.entitlement.displayName, ending, extension) + ending + extension

    /**
     * `name` as a file name that leaves room for what follows it. A long one is cut before its ending, which would
     * otherwise be lost and tell nothing apart, and at the edge of a character.
     */
    private fun shortened(name: String, ending: String, extension: String): String {
        val whole = FileNameSanitizer.sanitize(name)
        val bytes = MAXIMUM_BYTES - (ending + extension).toByteArray().size
        val characters = minOf(whole.characterCount(), FileNameSanitizer.MAXIMUM_LENGTH - ending.length)
        return (characters downTo 1).asSequence().map(whole::firstCharacters)
            .firstOrNull { it.toByteArray().size <= bytes }.orEmpty()
    }
}
