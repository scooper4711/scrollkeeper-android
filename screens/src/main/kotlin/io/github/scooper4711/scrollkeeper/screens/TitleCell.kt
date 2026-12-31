package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.query.LibraryDownloads
import io.github.scooper4711.scrollkeeper.library.rules.TitleParts

/** The cover of a title: which one, and whether it is on this device. Without it the title is drawn in its place. */
data class CoverState(val sku: String, val title: String, val isOnDevice: Boolean)

/** What a title's mark in the list says about its books. */
enum class DownloadBadge(
    /** The word beside the mark; empty for no mark. */
    val label: String,
    /** The mark in words, for who can't see it. */
    val description: String
) {
    None("", ""),
    Downloaded("Downloaded", "Downloaded"),
    Outdated("Update Available", "Downloaded; Paizo has a newer version");

    companion object {
        fun of(titleID: String, downloads: LibraryDownloads): DownloadBadge = when (titleID) {
            in downloads.outdated -> Outdated
            in downloads.downloaded -> Downloaded
            else -> None
        }
    }
}

/** A title in the library, as a cover (`CoverCell`) and as a row of the list (`TitleRow`). */
data class TitleCell(
    val id: String,
    val title: String,
    /** The title in two for the list, when many titles share its beginning. */
    val parts: TitleParts,
    /** Type and series, under a cover. */
    val subtitle: String,
    /** Game, type, series and level, in the list. */
    val details: String,
    val tags: String,
    val formats: String,
    val badge: DownloadBadge,
    val cover: CoverState
) {
    companion object {
        internal fun of(title: LibraryTitle, library: ArrangedTitles): TitleCell {
            val classification = title.classification
            val level = classification.levelLabel.let { if (it.isEmpty()) "" else "Level $it" }
            val subtitle = listOf(classification.productLine.label, classification.series, classification.part)
            return TitleCell(
                id = title.id,
                title = title.title,
                parts = library.beginnings.parts(title.title),
                subtitle = joined(subtitle),
                details = joined(listOf(classification.gameSystem.label) + subtitle + level),
                tags = title.tags.joinToString(", "),
                formats = classification.formats.joinToString(", "),
                badge = DownloadBadge.of(title.id, library.downloads),
                cover = coverOf(title, library.source.covers)
            )
        }

        internal fun coverOf(title: LibraryTitle, covers: Set<String>) =
            CoverState(title.sku, title.title, title.sku in covers)

        private fun joined(parts: List<String>): String = parts.filter(String::isNotEmpty).joinToString(" \u00B7 ")
    }
}
