package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.checks.UpdateCheckLog
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.paizo.FileCoverStore
import io.github.scooper4711.scrollkeeper.library.rules.CatalogSnapshot
import io.github.scooper4711.scrollkeeper.library.rules.EntitlementGrouper
import io.github.scooper4711.scrollkeeper.library.stored.AccountRecords
import io.github.scooper4711.scrollkeeper.library.stored.LibraryRepository
import io.github.scooper4711.scrollkeeper.library.stored.LibrarySettings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/**
 * What the store's parts share: the library as it is stored, the state that is shown, and the queue that saves.
 *
 * Everything here is read and changed on `confined` only, which runs one thing at a time. A part's work that waits
 * for Paizo gives way to the others meanwhile, so each looks at the library afresh when it goes on.
 */
internal class StoreCore(val environment: LibraryEnvironment) {
    val confined: CoroutineDispatcher = environment.dispatcher.limitedParallelism(1)
    val scope = CoroutineScope(SupervisorJob() + confined)
    val state = MutableStateFlow(LibraryState(isDemo = environment.isDemo))
    val accounts = AccountRecords(environment.dataDirectory)

    /** The way to Paizo's library for all but signing in and out: it doesn't send a refused password again. */
    val provider = GuardedProvider(this)

    val covers = FileCoverStore(environment.coversDirectory)

    var snapshot = CatalogSnapshot()
    var settings = LibrarySettings()
    var checkLog = UpdateCheckLog()

    /**
     * True while the account's list couldn't be read and hasn't been fetched again: a title that isn't there may only
     * be unknown, not gone. Read by the downloads from their own threads.
     */
    @Volatile
    var isLibraryUnknown = false

    /** True while the stored list is marked as another account's than the one signed in, and that can't be changed. */
    var isListAnothers = false

    private val saves = SaveQueue(scope, environment.dispatcher)

    val current: LibraryState
        get() = state.value

    val repository: LibraryRepository
        get() = environment.repository

    val source: LibrarySource
        get() = environment.provider.source

    /** True when the settings say that the library is known to its end. */
    val isKnownToTheEnd: Boolean
        get() = settings.hasCompletedFullSync(source)

    fun show(change: (LibraryState) -> LibraryState) {
        state.value = change(state.value)
    }

    /** Reads what is stored. Files that are missing or unreadable give empty parts. */
    fun load() {
        snapshot = repository.load()
        settings = repository.loadSettings()
        checkLog = repository.loadUpdateChecks()
        // A list that is gone or unreadable is not known to its end, whatever was noted when it was.
        if (!repository.hasCatalog) markKnownToTheEnd(false)
        val unreadable = repository.unreadableFiles
        show {
            it.copy(
                unreadableFiles = unreadable,
                showsUnreadableNotice = unreadable.isNotEmpty(),
                lastUpdateCheck = checkLog.latest
            )
        }
        showSettings()
        rebuildTitles()
    }

    /** Rebuilds the titles from the snapshot after entitlements, metadata, tags or choices changed. */
    fun rebuildTitles() {
        val titles = EntitlementGrouper.makeTitles(snapshot.adding(environment.builtInTitles), current.titles)
        showWithShelf(titles)
    }

    /** Looks again at which books and covers are on this device. */
    fun refreshShelf() = showWithShelf(current.titles)

    /** Changes a setting, shows it and stores it. */
    fun changeSettings(change: (LibrarySettings) -> LibrarySettings) {
        settings = change(settings)
        showSettings()
        saveSettings()
    }

    /**
     * Notes whether the library is known to its end. In memory at once; `saveSettings` stores it, which the caller
     * does at the moment that keeps the file true to the catalog beside it.
     */
    fun markKnownToTheEnd(isKnown: Boolean) {
        settings = if (isKnown) settings.withCompletedFullSync(source) else settings.withoutCompletedFullSync(source)
    }

    fun saveSettings() {
        val kept = settings
        saves.put(StoredFile.Settings) { repository.updateSettings { kept } }
    }

    fun saveEntitlements() {
        val kept = snapshot.entitlements
        saves.put(StoredFile.Catalog) { repository.saveEntitlements(kept) }
    }

    fun saveMetadata() {
        val kept = snapshot.metadata
        saves.put(StoredFile.Metadata) { repository.saveMetadata(kept) }
    }

    fun saveTags() {
        val kept = snapshot.tags
        saves.put(StoredFile.Tags) { repository.saveTags(kept) }
    }

    fun saveChoices() {
        val kept = snapshot.choices
        saves.put(StoredFile.Choices) { repository.saveChoices(kept) }
    }

    fun saveCheckLog() {
        val kept = checkLog
        show { it.copy(lastUpdateCheck = kept.latest) }
        saves.put(StoredFile.UpdateChecks) { repository.saveUpdateChecks(kept) }
    }

    /** Deletes what was fetched from the account, after everything that waits to be saved. Throws when it can't. */
    suspend fun removeAccountData() {
        awaitSaves()
        withContext(environment.dispatcher) { repository.removeAccountData() }
    }

    /** Deletes the user's tags, types and games, here and on the disk. Throws when it can't. */
    suspend fun removeUserData() {
        snapshot = snapshot.copy(tags = emptyMap(), choices = emptyMap())
        awaitSaves()
        withContext(environment.dispatcher) { repository.removeUserData() }
        show { it.copy(unreadableFiles = emptySet(), showsUnreadableNotice = false) }
        rebuildTitles()
    }

    /** Returns once everything asked for has been saved. */
    suspend fun awaitSaves() = saves.join()

    private fun showSettings() = show {
        it.copy(view = settings.view, sort = settings.sort, knowsBooksGoWithApp = settings.knowsBooksGoWithApp)
    }

    private fun showWithShelf(titles: List<LibraryTitle>) {
        val shelf = environment.shelf
        val books = titles.flatMap { it.editions }.mapNotNull { edition ->
            val files = shelf.files(edition)
            if (files.isEmpty()) null else edition.id to BookOnDevice(files, shelf.isOutdated(edition))
        }.toMap()
        val stored = covers.storedFileNames()
        val covered = titles.map { it.sku }.filter { FileCoverStore.fileName(it) in stored }.toSet()
        val downloads = repository.loadDownloads().filesBelow(environment.booksDirectory) { true }
        val total = DownloadTotal(downloads.size, downloads.sumOf { it.size })
        show { it.copy(titles = titles, books = books, downloaded = total, covers = covered) }
    }

    private enum class StoredFile { Catalog, Metadata, Tags, Choices, UpdateChecks, Settings }
}
