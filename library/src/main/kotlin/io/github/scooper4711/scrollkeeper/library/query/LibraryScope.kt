package io.github.scooper4711.scrollkeeper.library.query

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.ProductLine

/** The part of the library the sidebar selects. */
sealed interface LibraryScope {
    data object All : LibraryScope
    data object Downloaded : LibraryScope
    data class OfProductLine(val productLine: ProductLine) : LibraryScope
    data class OfGameSystem(val gameSystem: GameSystem) : LibraryScope
    data class Tagged(val tag: String) : LibraryScope

    /** The titles with an edition from this store. */
    data class FromSource(val source: LibrarySource) : LibraryScope

    fun matches(title: LibraryTitle, downloads: LibraryDownloads): Boolean = when (this) {
        All -> true
        Downloaded -> title.id in downloads.downloaded
        is OfProductLine -> title.classification.productLine == productLine
        is OfGameSystem -> title.classification.gameSystem == gameSystem
        is Tagged -> tag in title.tags
        is FromSource -> source in title.sources
    }
}
