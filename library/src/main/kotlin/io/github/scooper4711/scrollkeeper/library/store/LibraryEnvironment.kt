package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.books.BookShelf
import io.github.scooper4711.scrollkeeper.library.books.FileBookShelf
import io.github.scooper4711.scrollkeeper.library.checks.UpdateCheckPolicy
import io.github.scooper4711.scrollkeeper.library.downloads.FileFetcher
import io.github.scooper4711.scrollkeeper.library.downloads.NetworkWatch
import io.github.scooper4711.scrollkeeper.library.downloads.RunStarter
import io.github.scooper4711.scrollkeeper.library.paizo.LibraryProvider
import io.github.scooper4711.scrollkeeper.library.stored.LibraryRepository
import io.github.scooper4711.tabletopkit.accounts.KeptPassword
import io.github.scooper4711.tabletopkit.http.HttpClient
import java.io.File
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** The outside world the store depends on. Tests supply stubs, a temporary folder and a clock they control. */
class LibraryEnvironment(
    /** Asks the storefront about titles and fetches their covers. */
    val http: HttpClient,
    /** Talks to the store the library comes from. */
    val provider: LibraryProvider,
    /** The kept account, and the only way its password is sent. One for the process, since it counts. */
    val password: KeptPassword,
    /** What the device does for a download. */
    val devices: DownloadDevices,
    /** Holds the catalog, what the user entered and the app's own files. */
    val dataDirectory: File,
    /** The one repository of `dataDirectory` in this process, which the downloads share. */
    val repository: LibraryRepository = LibraryRepository(dataDirectory),
    /** The folder of the downloaded books: the one another app is handed a file from. */
    val booksDirectory: File = File(dataDirectory, "Books"),
    /** The books on this device. */
    val shelf: BookShelf = FileBookShelf(booksDirectory, repository),
    /** Cover artwork, one image per SKU. */
    val coversDirectory: File = File(dataDirectory, "Covers"),
    /** How much the app asks Paizo about updated files. */
    val updateCheckPolicy: UpdateCheckPolicy = UpdateCheckPolicy.standard,
    /** The free titles added to every library; the app adds `BuiltInTitles.all`. */
    val builtInTitles: List<BuiltInTitle> = emptyList(),
    val now: () -> Instant = Instant::now,
    /** Where files are read and written. The store's own state changes on one thread of it at a time. */
    val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** True for the demo library, whose data is thrown away when it ends. */
    val isDemo: Boolean = false
)

/** What only the device can do for a download: fetch the bytes, watch the network, start the background job. */
class DownloadDevices(val fetcher: FileFetcher, val network: NetworkWatch, val starter: RunStarter)
