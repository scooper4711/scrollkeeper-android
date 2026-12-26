package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.downloads.JobState
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.paizo.now
import io.github.scooper4711.scrollkeeper.library.stored.DownloadRecord
import io.github.scooper4711.tabletopkit.accounts.Credentials
import io.github.scooper4711.tabletopkit.accounts.signInsPerLaunch
import io.github.scooper4711.tabletopkit.http.ConnectionError
import io.github.scooper4711.tabletopkit.http.HttpRequest
import io.github.scooper4711.tabletopkit.http.HttpResponse
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/**
 * A password that Paizo refused is sent again by the sign-in form alone: not by a launch, a check, a download or the
 * user's wish for new titles, and not in a process started later.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RefusedSignInTest {
    @TempDir
    lateinit var temporary: File

    private val refusal =
        "Signing in failed: Paizo did not accept the email and password. Update your password under Accounts."
    private val changedElsewhere = Credentials(FakePaizo.EMAIL, "changed on another device")
    private val token = "GET https://store.paizo.com/customer/current.jwt"
    private val book = "ap-single"

    /** A kept account whose password Paizo no longer takes, and a store session that has ended. */
    private fun TestScope.harness() = StoreHarness(this, temporary, account = changedElsewhere)
        .also { it.paizo.on(token, "", 401) }

    /** The same, with a library that was listed to its end while the password was good, and a downloaded book. */
    private suspend fun TestScope.harnessWithLibrary() = StoreHarness(this, temporary).also { harness ->
        harness.makeSyncedStore().close()
        File(harness.books, "Adventure.pdf").apply { parentFile.mkdirs() }.writeText("%PDF")
        harness.stored().updateDownloads { it.with(book, DownloadRecord("Adventure.pdf", now, false)) }
        harness.credentials.save(changedElsewhere)
        harness.paizo.on(token, "", 401)
        harness.refusal.set()
    }

    private fun StoreHarness.signIns() = paizo.count("action=check_login")

    private suspend fun TestScope.started(harness: StoreHarness, by: AskedBy = AskedBy.User): LibraryStore {
        val store = harness.makeStore()
        store.start(by)
        advanceUntilIdle()
        return store
    }

    @Test
    fun `a refusal is told, and the mark of it is an empty file`() = runTest {
        val harness = harness()

        val store = started(harness)

        assertEquals(refusal, store.state.value.sync.failure)
        assertTrue(store.state.value.sync.leadsToAccounts)
        assertEquals(1, harness.signIns())
        assertEquals(0, File(temporary, "paizo-account.refused").length())
        assertTrue(harness.refusal.isSet)
    }

    @Test
    fun `the first launch sends a password that Paizo refuses, and no later one does`() = runTest {
        val harness = harness()
        assertEquals(listOf(1, 0, 0), signInsPerLaunch(counted = { harness.signIns() }) { started(harness) })
    }

    @Test
    fun `a launch with a known library says that the password was refused`() = runTest {
        val harness = harnessWithLibrary()
        for (by in listOf(AskedBy.User, AskedBy.Background)) {
            val sync = started(harness, by).state.value.sync
            assertEquals(refusal, sync.failure)
            assertTrue(sync.leadsToAccounts)
        }

        harness.paizo.installSignedInStore()
        val store = started(harness)
        assertEquals(AccountOutcome.Done, store.signIn(FakePaizo.EMAIL, FakePaizo.PASSWORD))
        assertEquals("", store.state.value.sync.failure)
        assertFalse(store.state.value.sync.leadsToAccounts)
    }

    @Test
    fun `launches after a refusal ask Paizo nothing with it, and say why nothing is loaded`() = runTest {
        val harness = harness()
        started(harness)

        repeat(3) { assertEquals(refusal, started(harness).state.value.sync.failure) }
        started(harness, AskedBy.Background)

        assertEquals(1, harness.signIns())
        assertEquals(1, harness.paizo.count("current.jwt"))
    }

    @Test
    fun `a due check, an opened title, a download, a retry and a wish for new titles don't send it`() = runTest {
        val harness = harnessWithLibrary()
        val before = harness.signIns()
        val tokens = harness.paizo.count("current.jwt")
        delay(2.days)

        val store = started(harness)
        store.checkForUpdates("PZO1E")
        store.download(book)
        advanceUntilIdle()
        store.retryDownload(book)
        store.checkForNewTitles()
        store.loadLibrary()
        advanceUntilIdle()

        assertEquals(listOf(JobState.Failed(refusal)), store.state.value.jobs.map { it.state })
        assertEquals(refusal, store.state.value.sync.failure)
        assertEquals(before, harness.signIns())
        assertEquals(tokens, harness.paizo.count("current.jwt"))
    }

    @Test
    fun `the form sends one, and what Paizo takes ends the refusal`() = runTest {
        val harness = harness()
        val store = started(harness)

        assertIs<AccountOutcome.Refused>(store.signIn(FakePaizo.EMAIL, "wrong again"))
        assertEquals(2, harness.signIns())
        assertTrue(harness.refusal.isSet)

        harness.paizo.installSignedInStore()
        assertEquals(AccountOutcome.Done, store.signIn(FakePaizo.EMAIL, FakePaizo.PASSWORD))
        store.awaitIdle()

        assertFalse(harness.refusal.isSet)
        assertEquals("", store.state.value.sync.failure)
        assertEquals(2, store.state.value.titles.size)
    }

    @Test
    fun `signing out and removing the library end the refusal`() = runTest {
        val harness = harness()
        for (leave in listOf<suspend LibraryStore.() -> Unit>({ signOut() }, { removeLibrary(AlsoRemoved()) })) {
            harness.credentials.save(changedElsewhere)
            val store = started(harness)
            assertTrue(harness.refusal.isSet)

            store.leave()
            store.awaitIdle()

            assertFalse(harness.refusal.isSet)
        }
    }

    /**
     * Then nobody has said whether the password is good, and Paizo may have refused it without the app hearing of it.
     * A run of the app sends it twice by itself, and once more each time the user presses a button that needs Paizo.
     */
    @Test
    fun `without an answer it is sent twice in a run, and then once for each wish of the user`() = runTest {
        val failures = listOf<(HttpRequest) -> HttpResponse>(
            { throw ConnectionError(ConnectionError.Code.NetworkConnectionLost) },
            { throw ConnectionError(ConnectionError.Code.TimedOut) },
            { FakePaizo.answer(it, "", 503) }, { FakePaizo.answer(it, "", 403) }
        )
        val wishes = listOf<LibraryStore.() -> Unit>({ loadLibrary() }, { checkForNewTitles() })
        val harness = harness()
        for (failure in failures) {
            harness.paizo.on(FakePaizo.CHECK_LOGIN) { failure(it) }
            val before = harness.signIns()
            val store = started(harness)
            assertEquals(before + 2, harness.signIns())
            for ((asked, wish) in wishes.withIndex()) {
                store.wish()
                advanceUntilIdle()
                assertEquals(before + 3 + asked, harness.signIns())
            }
            assertEquals("Signing in failed: Paizo did not answer. Try again later.", store.state.value.sync.failure)
            assertFalse(store.state.value.sync.leadsToAccounts)
            assertFalse(harness.refusal.isSet)
        }
    }

    @Test
    fun `a download and its retry are the user's wishes too`() = runTest {
        val harness = harnessWithLibrary().also { it.refusal.clear() }
        harness.paizo.on(FakePaizo.CHECK_LOGIN, "", 503)
        val store = started(harness)
        val before = harness.signIns()

        for (sent in 1..3) {
            if (sent == 1) store.download(book) else store.retryDownload(book)
            advanceUntilIdle()
            assertEquals(before + sent, harness.signIns())
        }

        harness.paizo.installSignedInStore()
        store.retryDownload(book)
        advanceUntilIdle()
        assertEquals(1, harness.fetcher.links.size)
    }

    /** The old password's answer can come when the new one is already kept. */
    @Test
    fun `a refusal that comes after the account has changed isn't held against the new one`() = runTest {
        val harness = harness()
        val store = harness.makeStore()
        val sent = mutableListOf<String>()
        harness.paizo.on(FakePaizo.CHECK_LOGIN) { request ->
            sent += FakePaizo.formFields(request).getValue("login_pass")
            if (sent.size == 1) harness.environment.password.keep(FakePaizo.ACCOUNT)
            harness.paizo.installSignedInStore()
            FakePaizo.signedIn(sent.size > 1)
        }

        store.start(AskedBy.User)
        advanceUntilIdle()

        assertEquals(changedElsewhere.password, sent.first())
        assertFalse(harness.refusal.isSet)
        assertEquals(2, store.state.value.titles.size)
    }
}
