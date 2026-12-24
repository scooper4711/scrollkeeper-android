package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.demo.DemoFileFetcher
import io.github.scooper4711.scrollkeeper.library.demo.DemoHttpClient
import io.github.scooper4711.scrollkeeper.library.demo.DemoLibrary
import io.github.scooper4711.scrollkeeper.library.downloads.NetworkWatch
import io.github.scooper4711.scrollkeeper.library.downloads.RunStarter
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoProvider
import io.github.scooper4711.scrollkeeper.library.paizo.SessionTiming
import io.github.scooper4711.tabletopkit.accounts.InMemoryCredentialStore
import io.github.scooper4711.tabletopkit.accounts.KeptPassword
import io.github.scooper4711.tabletopkit.accounts.RefusalMark
import java.io.File
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Where the demo library is kept, and how long its downloads take. */
class DemoSetup(
    /** A folder of the demo's own, apart from the user's library and books. Leaving the demo deletes it, whole. */
    val directory: File,
    val downloadTime: Duration = 8.seconds
)

/**
 * The library the app shows: the user's own, or the demo library, which anyone can try without an account and leave
 * again (scrollkeeper#44). `store` is the one to act on, and `state` follows whichever is shown.
 *
 * The demo is kept in a folder of its own and never touches the network. Nothing of it outlasts the process: a demo
 * that the app's end cut short is removed when the app next starts.
 */
class LibrarySession(private val environment: LibraryEnvironment, private val demo: DemoSetup) {
    /** The user's own library. The background job downloads for this one only. */
    val own = LibraryStore(environment)

    private val confined = environment.dispatcher.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + confined)
    private val shown = MutableStateFlow(own)
    private val merged = MutableStateFlow(own.state.value)
    private var demoRuns: Job? = null

    /** One coming or going of the demo at a time: leaving takes a moment, and a new demo uses the same folder. */
    private val turn = Mutex()

    /** The library that is shown, to act on. */
    val store: StateFlow<LibraryStore> = shown.asStateFlow()

    /** The state of the library that is shown. */
    val state: StateFlow<LibraryState> = merged.asStateFlow()

    init {
        val folders = listOf(environment.dataDirectory, environment.booksDirectory).map { it.absoluteFile }
        val demoFolder = demo.directory.absoluteFile
        val isApart = folders.none { it.startsWith(demoFolder) || demoFolder.startsWith(it) }
        require(isApart) { "The demo needs a folder of its own." }
        scope.launch { shown.collectLatest { store -> store.state.collect { merged.value = it } } }
    }

    /** Starts the user's own library, and removes what a demo left that the app's end cut short. */
    suspend fun start(by: AskedBy) {
        withContext(confined) { turn.withLock { if (!shown.value.isDemo) removeDemoFolder() } }
        own.start(by)
    }

    /** Shows the demo library in place of the signed-out one. Nothing happens while an account is signed in. */
    fun startDemo() {
        scope.launch { turn.withLock { showDemo() } }
    }

    /** Leaves the demo library, removing its data and nothing else, and shows the user's own library again. */
    fun leaveDemo() {
        scope.launch { turn.withLock { showOwn() } }
    }

    private suspend fun showDemo() {
        if (shown.value.isDemo || own.state.value.isSignedIn) return
        removeDemoFolder()
        val runs = SupervisorJob().also { demoRuns = it }
        val store = LibraryStore(demoEnvironment(runs))
        shown.value = store
        store.start(AskedBy.User)
    }

    private suspend fun showOwn() {
        val store = shown.value.takeIf { it.isDemo } ?: return
        shown.value = own
        demoRuns?.cancelAndJoin()
        store.close()
        removeDemoFolder()
    }

    private suspend fun removeDemoFolder() = withContext(environment.dispatcher) { demo.directory.deleteRecursively() }

    /** A made-up library answered inside the app, already signed in with the demo's account, in the demo's folder. */
    private fun demoEnvironment(runs: Job): LibraryEnvironment {
        val http = DemoHttpClient(environment.now)
        val password = KeptPassword(InMemoryCredentialStore(DemoLibrary.account), DemoRefusalMark())
        val timing = SessionTiming(environment.now, environment.dispatcher)
        val downloads = CoroutineScope(runs + environment.dispatcher)
        // The demo's downloads need no job of Android's: they end with the demo.
        val starter = RunStarter { downloads.launch { runDemoDownloads() } }
        return LibraryEnvironment(
            http = http,
            provider = PaizoProvider(http, password, timing),
            password = password,
            devices = DownloadDevices(DemoFileFetcher(demo.downloadTime), AlwaysConnected, starter),
            dataDirectory = File(demo.directory, "Library"),
            booksDirectory = File(demo.directory, "Books"),
            now = environment.now,
            dispatcher = environment.dispatcher,
            isDemo = true
        )
    }

    private suspend fun runDemoDownloads() {
        try {
            shown.value.takeIf { it.isDemo }?.downloads?.run()
        } catch (_: IOException) {
            // The demo's folder is going away under it.
        }
    }

    /** Ends with the demo, as its account does. */
    private class DemoRefusalMark(override var isSet: Boolean = false) : RefusalMark {
        override fun set() {
            isSet = true
        }

        override fun clear() {
            isSet = false
        }
    }

    /** The demo fetches nothing, so it never waits for a network. */
    private object AlwaysConnected : NetworkWatch {
        override val isConnected = true

        override suspend fun awaitConnected() = Unit
    }
}
