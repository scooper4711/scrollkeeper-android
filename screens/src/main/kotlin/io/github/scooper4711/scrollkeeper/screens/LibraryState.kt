package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.query.LibraryDownloads
import io.github.scooper4711.scrollkeeper.library.store.LibraryState

/** The titles with a book on this device, and those with one Paizo has updated since. */
internal fun LibraryState.downloads(): LibraryDownloads {
    val downloaded = titles.filter { title -> title.editions.any { it.id in books } }
    val outdated = downloaded.filter { title -> title.editions.any { books[it.id]?.isOutdated == true } }
    return LibraryDownloads(downloaded.map { it.id }.toSet(), outdated.map { it.id }.toSet())
}
