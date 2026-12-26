package io.github.scooper4711.scrollkeeper

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadLink
import io.github.scooper4711.scrollkeeper.library.downloads.FileFetcher
import io.github.scooper4711.scrollkeeper.library.downloads.NetworkWatch
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoProvider
import io.github.scooper4711.scrollkeeper.library.store.AskedBy
import io.github.scooper4711.scrollkeeper.library.store.DemoSetup
import io.github.scooper4711.scrollkeeper.library.store.DownloadDevices
import io.github.scooper4711.scrollkeeper.library.store.LibraryEnvironment
import io.github.scooper4711.scrollkeeper.library.store.LibrarySession
import io.github.scooper4711.scrollkeeper.library.stored.AccountRecords
import io.github.scooper4711.scrollkeeper.library.stored.DownloadRecord
import io.github.scooper4711.scrollkeeper.library.stored.FormerFile
import io.github.scooper4711.scrollkeeper.library.stored.LibraryOwner
import io.github.scooper4711.scrollkeeper.screens.DayFormats
import io.github.scooper4711.scrollkeeper.screens.LibraryBrowser
import io.github.scooper4711.tabletopkit.accounts.Credentials
import io.github.scooper4711.tabletopkit.accounts.InMemoryCredentialStore
import io.github.scooper4711.tabletopkit.accounts.KeptPassword
import io.github.scooper4711.tabletopkit.accounts.RefusalFile
import io.github.scooper4711.tabletopkit.http.HttpClient
import io.github.scooper4711.tabletopkit.http.HttpRequest
import io.github.scooper4711.tabletopkit.http.HttpResponse
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

/**
 * The app's own store and what the user does to it, on real files in a folder of the test's own. The account is made
 * up and every request is refused, so nothing leaves the device.
 */
internal class MadeUpLibrary : AutoCloseable {
    private val folder = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "made-up-library")
    private val books = File(folder, "Books")
    private val account = Credentials("player@example.com", "made-up")
    private val refusal = RefusalFile(File(folder, "refused"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val environment: LibraryEnvironment
    private val session: LibrarySession
    val browser: LibraryBrowser

    init {
        folder.deleteRecursively()
        val password = KeptPassword(InMemoryCredentialStore(account), refusal)
        environment = LibraryEnvironment(
            http = NoStore,
            provider = PaizoProvider(NoStore, password),
            password = password,
            devices = DownloadDevices(NoFetcher, NoNetwork) {},
            dataDirectory = File(folder, "Library"),
            booksDirectory = books
        )
        // Without a stored list the store wouldn't believe that it is complete, and would offer nothing.
        environment.repository.saveEntitlements(emptyList())
        environment.repository.updateSettings { it.withCompletedFullSync(LibrarySource.Paizo) }
        session = LibrarySession(environment, DemoSetup(File(folder, "Demo")))
        browser = LibraryBrowser(
            session.state, SessionActions(session), DayFormats.standard(), scope, scope
        )
    }

    /** Reads what the test has put on the disk, as when Android starts the app without the user. */
    fun open() = runBlocking { session.start(AskedBy.Background) }

    fun hasFile(path: String, text: String) = File(books, path).apply { parentFile?.mkdirs() }.writeText(text)

    /** Paizo has refused the kept password in an earlier run of the app. */
    fun hasRefusedPassword() = refusal.set()

    /** A file that the app has downloaded, for the package `id`. */
    fun hasDownload(id: String, path: String, text: String) {
        hasFile(path, text)
        val record = DownloadRecord(path, Instant.EPOCH, archive = false)
        environment.repository.updateDownloads { it.with(id, record) }
    }

    /** While `isLocked` nothing in the folder at `path` can be deleted: the disk itself refuses. */
    fun setLocked(path: String, isLocked: Boolean) = check(File(books, path).setWritable(!isLocked))

    /** What an account that the present one replaced had downloaded. */
    fun hasFormer(vararg files: FormerFile) {
        val records = AccountRecords(environment.dataDirectory)
        records.setOwner(LibrarySource.Paizo, LibraryOwner.of(account.email))
        records.noteFormerDownloads(LibrarySource.Paizo, "another", files.toList(), emptyList())
    }

    fun files(): Set<String> =
        books.walkTopDown().filter { it.isFile }.map { it.relativeTo(books).path }.toSet()

    override fun close() {
        scope.cancel()
        folder.deleteRecursively()
    }

    private object NoStore : HttpClient {
        override suspend fun send(request: HttpRequest): HttpResponse = throw IOException("There is no store here")
        override fun freshSession(): HttpClient = this
        override fun forgetSession() = Unit
    }

    private object NoFetcher : FileFetcher {
        override suspend fun fetch(link: DownloadLink, partial: File, onFraction: (Double) -> Unit) =
            throw IOException("There is nothing to fetch here")

        override fun discard(partial: File) {
            partial.delete()
        }
    }

    private object NoNetwork : NetworkWatch {
        override val isConnected = false
        override suspend fun awaitConnected() = Unit
    }
}
