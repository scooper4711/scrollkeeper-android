package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.downloads.OwnedEdition
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.rules.EntitlementGrouper

/**
 * The library's editions by their package, for the downloads, which ask from their own threads and often.
 *
 * Android can start the app's process for the downloads alone. They then ask before anything has read the library,
 * so what is stored is read here, once, for as long as the store hasn't.
 */
internal class LibraryMemory(private val core: StoreCore) {
    private class Index(val titles: List<LibraryTitle>, val isWhole: Boolean = true) {
        val editions: Map<String, OwnedEdition> =
            titles.flatMap { title -> title.editions.map { it.id to OwnedEdition(it, title) } }.toMap()
    }

    private val stored: Index by lazy(::readStored)

    @Volatile
    private var shown = Index(emptyList())

    /**
     * False while the account's list can't be read: an edition that isn't found may be one the account still has.
     */
    val isWhole: Boolean
        get() = if (core.state.value.isLoaded) !core.isLibraryUnknown else stored.isWhole

    fun find(packageID: String): OwnedEdition? = current().editions[packageID]

    private fun current(): Index {
        val state = core.state.value
        if (!state.isLoaded) return stored
        return shown.takeIf { it.titles === state.titles } ?: Index(state.titles).also { shown = it }
    }

    private fun readStored(): Index {
        val environment = core.environment
        val snapshot = environment.repository.load()
        val hasAccount = environment.credentials.load()?.isComplete == true
        val titles = EntitlementGrouper.makeTitles(snapshot.adding(environment.builtInTitles))
        return Index(titles, isWhole = environment.repository.hasCatalog || !hasAccount)
    }
}
