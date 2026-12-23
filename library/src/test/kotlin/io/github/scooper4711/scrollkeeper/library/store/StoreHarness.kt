package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.checks.UpdateCheckPolicy
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoPages
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoProvider
import io.github.scooper4711.scrollkeeper.library.paizo.now
import io.github.scooper4711.scrollkeeper.library.paizo.virtualTiming
import io.github.scooper4711.scrollkeeper.library.stored.LibraryRepository
import io.github.scooper4711.tabletopkit.accounts.CredentialStore
import io.github.scooper4711.tabletopkit.accounts.Credentials
import io.github.scooper4711.tabletopkit.accounts.InMemoryCredentialStore
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle

/**
 * A `LibraryStore` wired to a made-up Paizo, a temporary folder and an account in memory, all in the test's virtual
 * time. Every store it makes is a new launch of the app: the files stay, what was in memory is gone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StoreHarness(
    private val scope: TestScope,
    temporary: File,
    account: Credentials? = FakePaizo.ACCOUNT,
    records: List<Map<String, Any?>> = StoreHarness.records
) {
    val paizo = FakePaizo()
    val data = File(temporary, "Library")
    val books = File(temporary, "Books")
    var credentials: CredentialStore = InMemoryCredentialStore(account)
    var updateCheckPolicy = UpdateCheckPolicy.standard

    /** The free titles added to the library; none unless a test asks for them. */
    var builtInTitles: List<BuiltInTitle> = emptyList()

    /** The environment of the store made last. */
    lateinit var environment: LibraryEnvironment
        private set

    init {
        paizo.installSignedInStore()
        paizo.installLibrary(records)
        paizo.installDownloads()
        paizo.installStorefront(mapOf("PZO1E" to FakePaizo.productNode("PZO1E", "Pathfinder Adventure PDF")))
    }

    /** What the files hold now, as a new launch would read them. */
    fun stored(): LibraryRepository = LibraryRepository(data)

    fun makeStore(): LibraryStore {
        environment = LibraryEnvironment(
            http = paizo,
            provider = PaizoProvider(paizo, credentials, scope.virtualTiming()),
            credentials = credentials,
            dataDirectory = data,
            booksDirectory = books,
            updateCheckPolicy = updateCheckPolicy,
            builtInTitles = builtInTitles,
            now = { scope.now },
            dispatcher = StandardTestDispatcher(scope.testScheduler)
        )
        return LibraryStore(environment)
    }

    /** A store that the user opened, and that has finished what it does then. */
    suspend fun makeSyncedStore(): LibraryStore {
        val store = makeStore()
        store.start(AskedBy.User)
        scope.advanceUntilIdle()
        return store
    }

    companion object {
        val records: List<Map<String, Any?>> = listOf(
            PaizoPages.record("ap-single", "Pathfinder Adventure PDF - Single File", "PZO1E"),
            PaizoPages.record("ap-chapters", "Pathfinder Adventure PDF - File per Chapter", "PZO1E", "chapters.zip"),
            PaizoPages.record("map", "Pathfinder Flip-Mat: Carnival PDF", "PZO2E", "map.pdf")
        )
    }
}
