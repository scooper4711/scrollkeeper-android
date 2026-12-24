package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.paizo.FileCoverStore
import io.github.scooper4711.scrollkeeper.library.stored.AccountRecords
import io.github.scooper4711.scrollkeeper.library.stored.DownloadRecord
import io.github.scooper4711.scrollkeeper.library.stored.FormerDownloads
import io.github.scooper4711.scrollkeeper.library.stored.FormerFile
import io.github.scooper4711.scrollkeeper.library.stored.LibraryOwner
import io.github.scooper4711.tabletopkit.accounts.CredentialStore
import io.github.scooper4711.tabletopkit.accounts.Credentials
import io.github.scooper4711.tabletopkit.accounts.InMemoryCredentialStore
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** Whose list is stored, and what becomes of it when another account signs in (scrollkeeper#185). */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountReplacementTest {
    @TempDir
    lateinit var temporary: File

    private val first = LibraryOwner.of(TwoCustomers.first.email)
    private val second = LibraryOwner.of(TwoCustomers.second.email)
    private val firstFile = FormerFile("First/Book.pdf", 5)

    /** An account whose changes can be watched, or fail. */
    private class WatchedAccount(kept: Credentials?) : CredentialStore {
        private val inner = InMemoryCredentialStore(kept)
        var beforeChange: () -> Unit = {}

        override fun load(): Credentials? = inner.load()
        override fun save(credentials: Credentials) = beforeChange().also { inner.save(credentials) }
        override fun delete() = beforeChange().also { inner.delete() }
    }

    private fun TestScope.harness() = StoreHarness(this, temporary).also { TwoCustomers(it.paizo) }

    private val StoreHarness.accounts: AccountRecords
        get() = AccountRecords(data)

    private val StoreHarness.owner: String?
        get() = accounts.owners()["paizo"]

    private val StoreHarness.book: File
        get() = File(books, firstFile.path)

    private suspend fun LibraryStore.signIn(account: Credentials): AccountOutcome =
        signIn(account.email, account.password).also { awaitIdle() }

    /** The first customer's library with a book on the device, as when the process ends. */
    private suspend fun StoreHarness.closeFirstLibrary() {
        makeSyncedStore().close()
        book.apply { parentFile.mkdirs() }.writeText("12345")
        val record = DownloadRecord(firstFile.path, Instant.EPOCH, archive = false)
        stored().updateDownloads { it.with("first-1", record) }
    }

    /** A folder with something in it: it can neither be replaced by a file nor be deleted as one. */
    private fun File.block() {
        delete()
        File(this, "in the way").mkdirs()
    }

    @Test
    fun `the first account to sign in owns the list, and so does its next sign-in after signing out`() = runTest {
        val harness = harness().also { it.credentials = InMemoryCredentialStore(null) }
        val store = harness.makeSyncedStore()

        store.signIn(TwoCustomers.first)
        assertEquals(first, harness.owner)
        store.signOut()
        assertEquals(first, harness.owner)
        store.signIn(TwoCustomers.first)

        assertEquals(listOf("PZO1E"), store.state.value.titles.map { it.id })
        assertEquals(first, harness.owner)
        assertEquals(emptyList(), harness.accounts.formerDownloads())
    }

    @Test
    fun `another account after a sign-out replaces the list, and the first one's book stays and is noted`() = runTest {
        val harness = harness()
        harness.closeFirstLibrary()
        val store = harness.makeSyncedStore()
        store.signOut()
        assertEquals(1, store.state.value.books.size, "signed out, the book is still shown")

        store.signIn(TwoCustomers.second)

        assertEquals(listOf("PZO2E"), store.state.value.titles.map { it.id })
        assertEquals(second, harness.owner)
        assertTrue(harness.book.exists())
        assertEquals(listOf(FormerDownloads("paizo", first, listOf(firstFile))), harness.accounts.formerDownloads())
    }

    @Test
    fun `a file of a free title is nobody's to leave behind, and one that no list names is the last account's`() =
        runTest {
            val harness = harness().also { it.builtInTitles = BuiltInTitles.all }
            harness.closeFirstLibrary()
            for (id in listOf(BuiltInTitles.webSupplement.entitlement.packageID, "left-the-library")) {
                File(harness.books, "$id.pdf").writeText("123")
                val record = DownloadRecord("$id.pdf", Instant.EPOCH, archive = false)
                harness.stored().updateDownloads { it.with(id, record) }
            }

            harness.makeSyncedStore().signIn(TwoCustomers.second)

            val files = harness.accounts.formerDownloads().single().files
            assertEquals(listOf(firstFile, FormerFile("left-the-library.pdf", 3)), files)
        }

    @Test
    fun `whose list it is and what it leaves are on the disk before the account changes`() = runTest {
        val harness = harness()
        harness.closeFirstLibrary()
        File(harness.data, "libraryOwners.json").delete()
        val account = WatchedAccount(TwoCustomers.first).also { harness.credentials = it }
        val store = harness.makeSyncedStore()
        File(harness.data, "libraryOwners.json").delete()
        var before = Pair<String?, Int>("", 0)
        account.beforeChange = { before = harness.owner to harness.accounts.formerDownloads().size }

        store.signIn(TwoCustomers.second)

        assertEquals(first to 1, before)
        assertEquals(second, harness.owner)
    }

    @Test
    fun `a change of account that was cut short is finished at the next start, before anything is shown`() = runTest {
        val harness = harness()
        harness.closeFirstLibrary()
        harness.stored().saveTags(mapOf("PZO1E" to listOf("Favorite")))
        harness.makeStore()
        // Paizo had accepted the new account, as signing in does before it is kept.
        harness.environment.provider.checkSignIn(TwoCustomers.second)
        harness.credentials.save(TwoCustomers.second)

        val store = harness.makeStore()
        store.start(AskedBy.Background)
        assertEquals(emptyList(), store.state.value.titles)
        assertEquals(emptySet(), FileCoverStore(File(harness.data, "Covers")).storedFileNames())
        assertEquals(second, harness.owner)
        store.start(AskedBy.User)
        advanceUntilIdle()

        assertEquals(listOf("PZO2E"), store.state.value.titles.map { it.id })
        assertTrue(harness.book.exists())
        assertEquals(mapOf("PZO1E" to listOf("Favorite")), harness.stored().load().tags)
    }

    @Test
    fun `an account that can't be read forgets nothing`() = runTest {
        val harness = harness()
        harness.closeFirstLibrary()
        val kept = harness.credentials
        harness.credentials = InMemoryCredentialStore(null)

        val state = harness.makeSyncedStore().state.value
        assertEquals(1 to 1, state.titles.size to state.books.size)

        harness.credentials = kept
        assertEquals(listOf("PZO1E"), harness.makeSyncedStore().state.value.titles.map { it.id })
        assertEquals(first, harness.owner)
    }

    @Test
    fun `a list without an owner is the signed-in account's, also when the mark can't be read`() = runTest {
        val harness = harness()
        harness.closeFirstLibrary()
        File(harness.data, "libraryOwners.json").writeText("{")

        assertEquals(listOf("PZO1E"), harness.makeSyncedStore().state.value.titles.map { it.id })

        assertEquals(first, harness.owner)
        assertEquals(emptyList(), harness.accounts.formerDownloads())
    }

    @Test
    fun `a list without an owner is nobody's before a new account is kept`() = runTest {
        val harness = harness()
        harness.closeFirstLibrary()
        val account = WatchedAccount(null).also { harness.credentials = it }
        File(harness.data, "libraryOwners.json").delete()
        val store = harness.makeSyncedStore()
        account.beforeChange = { throw IOException("cut off") }

        assertIs<AccountOutcome.Refused>(store.signIn(TwoCustomers.second))

        assertEquals(LibraryOwner.NOBODY, harness.owner)
        assertEquals(listOf("PZO1E"), store.state.value.titles.map { it.id })
    }

    @Test
    fun `a mark or a list of files that can't be written refuses the other account, and nothing changes`() = runTest {
        for (name in listOf("libraryOwners.json", "formerDownloads.json")) {
            val harness = StoreHarness(this, File(temporary, name)).also { TwoCustomers(it.paizo) }
            harness.closeFirstLibrary()
            val store = harness.makeSyncedStore()
            File(harness.data, "libraryOwners.json").delete()
            File(harness.data, name).block()

            assertEquals(AccountOutcome.Refused(StoreWords.NOT_KEPT), store.signIn(TwoCustomers.second), name)

            assertEquals(TwoCustomers.first, harness.credentials.load())
            assertEquals(listOf("PZO1E"), store.state.value.titles.map { it.id })
        }
    }

    @Test
    fun `the list is nobody's while something of the old one can't be removed`() = runTest {
        val harness = harness()
        harness.closeFirstLibrary()
        val store = harness.makeSyncedStore()
        val checks = File(harness.data, "updatechecks.json")
        checks.block()

        store.signIn(TwoCustomers.second)
        assertEquals(LibraryOwner.NOBODY, harness.owner)
        store.signIn(TwoCustomers.first)
        assertEquals(listOf("PZO1E"), store.state.value.titles.map { it.id }, "not the second one's")
        store.signIn(TwoCustomers.second)
        store.close()

        checks.deleteRecursively()
        assertEquals(listOf("PZO2E"), harness.makeSyncedStore().state.value.titles.map { it.id })
        assertEquals(second, harness.owner)
        assertTrue(harness.stored().loadSettings().hasCompletedFullSync(LibrarySource.Paizo))
    }

    @Test
    fun `a sign-in before the stored library has been read waits for it`() = runTest {
        val harness = harness()
        harness.closeFirstLibrary()
        val pages = harness.paizo.count("customer-library")
        val store = harness.makeStore()

        assertEquals(AccountOutcome.Done, store.signIn(TwoCustomers.first.email, TwoCustomers.first.password))
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("PZO1E"), store.state.value.titles.map { it.id })
        assertEquals(pages, harness.paizo.count("customer-library"), "the list is known, so it isn't asked for")
    }

    @Test
    fun `nothing is listed under the first one's mark while it can't be changed`() = runTest {
        val harness = harness()
        harness.closeFirstLibrary()
        val mark = File(harness.data, "libraryOwners.json")
        val account = WatchedAccount(TwoCustomers.first)
        harness.credentials = account
        val store = harness.makeSyncedStore()
        val pages = harness.paizo.count("customer-library")
        account.beforeChange = { mark.block() }

        assertEquals(AccountOutcome.Done, store.signIn(TwoCustomers.second))
        store.checkForNewTitles()
        store.loadLibrary()
        store.awaitIdle()

        assertEquals(emptyList(), store.state.value.titles)
        assertEquals(StoreWords.NOT_REPLACED, store.state.value.sync.failure)
        assertEquals(pages, harness.paizo.count("customer-library"))
        store.close()

        mark.deleteRecursively()
        AccountRecords(harness.data).setOwner(LibrarySource.Paizo, first)
        assertEquals(listOf("PZO2E"), harness.makeSyncedStore().state.value.titles.map { it.id })
    }

    @Test
    fun `another account's sign-in while the first one signs out waits for it`() = runTest {
        val harness = harness()
        val store = harness.makeSyncedStore()
        val leaving = CoroutineStart.UNDISPATCHED
        val signOut = async(start = leaving) { store.signOut() }

        assertEquals(AccountOutcome.Done, store.signIn(TwoCustomers.second))

        assertEquals(AccountOutcome.Done, signOut.await())
        assertEquals(AccountState.SignedIn(TwoCustomers.second.email), store.state.value.account)
        assertEquals(listOf("PZO2E"), store.state.value.titles.map { it.id })
    }
}
