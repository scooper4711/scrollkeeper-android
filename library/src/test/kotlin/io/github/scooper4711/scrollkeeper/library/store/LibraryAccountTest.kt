package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.tabletopkit.accounts.CredentialStore
import io.github.scooper4711.tabletopkit.accounts.CredentialStoreError
import io.github.scooper4711.tabletopkit.accounts.Credentials
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** Ported from the Swift's `LibraryStoreAccountTests` and `UpdatePasswordTests`. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryAccountTest {
    @TempDir
    lateinit var temporary: File

    private val rejected = AccountOutcome.Refused("Signing in failed: Paizo did not accept the email and password.")
    private val wrong = Credentials(FakePaizo.EMAIL, "wrong")

    private fun TestScope.signedOut() = StoreHarness(this, temporary, account = null)

    private fun StoreHarness.isKnownToTheEnd() = stored().loadSettings().hasCompletedFullSync(LibrarySource.Paizo)

    private suspend fun LibraryStore.signIn(account: Credentials) = signIn(account.email, account.password)

    @Test
    fun `signing in stores the account and starts the first sync`() = runTest {
        val harness = signedOut()
        val store = harness.makeSyncedStore()

        assertEquals(AccountOutcome.Done, store.signIn(FakePaizo.ACCOUNT))
        store.awaitIdle()

        assertEquals(AccountState.SignedIn("gamer@example.com"), store.state.value.account)
        assertEquals(FakePaizo.ACCOUNT, harness.credentials.load())
        assertEquals(2, store.state.value.titles.size)
    }

    @Test
    fun `a rejected sign-in explains and stores nothing`() = runTest {
        val harness = signedOut()
        val store = harness.makeSyncedStore()

        assertEquals(rejected, store.signIn(wrong))

        assertEquals(AccountState.SignedOut, store.state.value.account)
        assertNull(harness.credentials.load())
        assertFalse(harness.refusal.isSet, "nothing is kept, so nothing can be sent again")
    }

    @Test
    fun `an incomplete account is not sent`() = runTest {
        val harness = signedOut()
        val store = harness.makeSyncedStore()
        val incomplete = AccountOutcome.Refused(
            "Enter both the email address and the password of your Paizo Library account."
        )

        assertEquals(incomplete, store.signIn("", "x"))
        assertEquals(incomplete, store.signIn("gamer@example.com", ""))

        assertEquals(emptyList(), harness.paizo.requests)
    }

    @Test
    fun `signing out forgets the account and keeps its library`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        val before = store.state.value

        assertEquals(AccountOutcome.Done, store.signOut())
        store.awaitIdle()

        assertEquals(before.copy(account = AccountState.SignedOut, sync = SyncProgress()), store.state.value)
        assertNull(harness.credentials.load())
        assertEquals(1, harness.paizo.forgotten)
        val asked = harness.paizo.requests.size
        val reopened = harness.makeSyncedStore()
        reopened.checkForUpdates("PZO1E")
        reopened.checkForNewTitles()
        reopened.awaitIdle()
        assertEquals(before.titles, reopened.state.value.titles)
        assertEquals(before.covers, reopened.state.value.covers)
        assertEquals(asked, harness.paizo.requests.size, "nothing is asked of Paizo without an account")
    }

    @Test
    fun `signing out keeps the tags, the choices and the downloaded books`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.stored().saveTags(mapOf("PZO1E" to listOf("Favorite")))
        val store = harness.makeSyncedStore()
        val book = File(harness.books, "Kept.pdf").apply { parentFile.mkdirs() }
        book.writeText("pdf")

        store.signOut()
        assertTrue(book.exists())
        assertEquals(mapOf("PZO1E" to listOf("Favorite")), harness.stored().load().tags)
        store.signIn(FakePaizo.ACCOUNT)
        store.awaitIdle()

        assertEquals(listOf("Favorite"), store.state.value.title("PZO1E")?.tags)
    }

    @Test
    fun `signing in again shows the library at once, and lists it in full`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        store.signOut()

        val pages = harness.paizo.count("customer-library")

        store.signIn(FakePaizo.ACCOUNT)
        assertEquals(2, store.state.value.titles.size)
        store.awaitIdle()

        assertTrue(harness.paizo.count("customer-library") > pages)
        assertEquals(AccountState.SignedIn(FakePaizo.EMAIL), store.state.value.account)
        assertEquals(2, store.state.value.titles.size)
        assertTrue(harness.isKnownToTheEnd())
    }

    @Test
    fun `a wrong new password leaves the account signed in with the old one`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()

        assertEquals(rejected, store.signIn(wrong))

        assertEquals(AccountState.SignedIn(FakePaizo.EMAIL), store.state.value.account)
        assertEquals(FakePaizo.ACCOUNT, harness.credentials.load())
        assertFalse(harness.refusal.isSet, "the kept account wasn't the one refused")
    }

    @Test
    fun `an accepted password is checked, and the working session uses it when it next asks`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        val checking = FakePaizo().apply { installSignIn() }
        harness.paizo.fresh = checking
        val before = harness.paizo.count("action=check_login")

        assertEquals(AccountOutcome.Done, store.signIn(FakePaizo.ACCOUNT))

        assertEquals(1, checking.count("action=check_login"))
        assertEquals(before, harness.paizo.count("action=check_login"))
        assertEquals(1, harness.paizo.forgotten)
        assertEquals(AccountState.SignedIn(FakePaizo.EMAIL), store.state.value.account)

        harness.paizo.on("GET https://store.paizo.com/customer/current.jwt") { request ->
            val isSignedIn = harness.paizo.count("action=check_login") > before
            FakePaizo.answer(request, if (isSignedIn) FakePaizo.TOKEN else "")
        }
        store.checkForNewTitles()
        store.awaitIdle()
        assertEquals(before + 1, harness.paizo.count("action=check_login"))
        assertEquals("", store.state.value.sync.failure)
    }

    @Test
    fun `an account that can't be kept is not used`() = runTest {
        val harness = signedOut()
        harness.credentials = FailingCredentialStore()
        val store = harness.makeSyncedStore()

        val outcome = store.signIn(FakePaizo.ACCOUNT)

        assertEquals(AccountOutcome.Refused("Saving your password failed: IOException"), outcome)
        assertEquals(AccountState.SignedOut, store.state.value.account)
    }

    @Test
    fun `a sign-out that can't remove the account keeps it`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.credentials = FailingCredentialStore(FakePaizo.ACCOUNT)
        val store = harness.makeSyncedStore()

        val outcome = store.signOut()

        assertEquals(AccountOutcome.Refused("Removing your password failed: IOException"), outcome)
        assertEquals(AccountState.SignedIn(FakePaizo.EMAIL), store.state.value.account)
        assertEquals(2, store.state.value.titles.size)
    }

    @Test
    fun `a failure that isn't the app's own is told without its message`() = runTest {
        val harness = StoreHarness(this, temporary)
        val store = harness.makeSyncedStore()
        val foreign = IllegalStateException("gamer@example.com at alpha.example.org")
        harness.paizo.on(FakePaizo.CHECK_LOGIN) { throw foreign }
        harness.credentials = LeakingCredentialStore(FakePaizo.ACCOUNT)

        assertEquals(AccountOutcome.Refused("Signing in failed."), store.signIn(FakePaizo.ACCOUNT))
        val leaking = harness.makeSyncedStore()
        assertEquals(AccountOutcome.Refused("Signing out failed."), leaking.signOut())
    }

    @Test
    fun `a sign-in canceled while Paizo checks it leaves all as it was`() = runTest {
        val harness = signedOut()
        val store = harness.makeSyncedStore()
        harness.paizo.on(FakePaizo.CHECK_LOGIN) { kotlinx.coroutines.awaitCancellation() }

        val signIn = async { store.signIn(FakePaizo.ACCOUNT) }
        runCurrent()
        signIn.cancelAndJoin()
        advanceUntilIdle()

        assertTrue(signIn.isCancelled)
        assertEquals(AccountState.SignedOut, store.state.value.account)
        assertNull(harness.credentials.load())
    }
}

/** A place for the account that refuses to keep or remove anything. */
private class FailingCredentialStore(private val kept: Credentials? = null) : CredentialStore {
    override fun load(): Credentials? = kept

    override fun save(credentials: Credentials) = throw CredentialStoreError.of("Saving your password", IOException())

    override fun delete() = throw CredentialStoreError.of("Removing your password", IOException())
}

/** A place for the account whose failures name the account. */
private class LeakingCredentialStore(private val kept: Credentials) : CredentialStore {
    override fun load(): Credentials = kept

    override fun save(credentials: Credentials) = error("can't keep ${credentials.email}")

    override fun delete() = error("can't remove ${kept.email}")
}
