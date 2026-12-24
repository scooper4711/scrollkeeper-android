package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.downloads.JobState
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoError
import io.github.scooper4711.scrollkeeper.library.paizo.now
import io.github.scooper4711.scrollkeeper.library.stored.DownloadRecord
import io.github.scooper4711.tabletopkit.accounts.Credentials
import io.github.scooper4711.tabletopkit.http.ConnectionError
import io.github.scooper4711.tabletopkit.http.HttpRequest
import io.github.scooper4711.tabletopkit.http.HttpResponse
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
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
        harness.stored().updateSettings { it.copy(signInRefused = now) }
    }

    private fun StoreHarness.signIns() = paizo.count("action=check_login")

    private suspend fun TestScope.started(harness: StoreHarness, by: AskedBy = AskedBy.User): LibraryStore {
        val store = harness.makeStore()
        store.start(by)
        advanceUntilIdle()
        return store
    }

    @Test
    fun `a refusal is told, and its time is kept with nothing of the account beside it`() = runTest {
        val harness = harness()

        val store = started(harness)

        assertEquals(refusal, store.state.value.sync.failure)
        assertEquals(1, harness.signIns())
        assertEquals(now, harness.stored().loadSettings().signInRefused)
        val kept = File(harness.data, "settings.json").readText()
        assertFalse(listOf("gamer", "example.com", "changed").any { it in kept })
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
        assertEquals(now, harness.stored().loadSettings().signInRefused)

        harness.paizo.installSignedInStore()
        assertEquals(AccountOutcome.Done, store.signIn(FakePaizo.EMAIL, FakePaizo.PASSWORD))
        store.awaitIdle()

        assertNull(harness.stored().loadSettings().signInRefused)
        assertEquals("", store.state.value.sync.failure)
        assertEquals(2, store.state.value.titles.size)
    }

    @Test
    fun `signing out and removing the library end the refusal`() = runTest {
        val harness = harness()
        for (leave in listOf<suspend LibraryStore.() -> Unit>({ signOut() }, { removeLibrary(AlsoRemoved()) })) {
            harness.credentials.save(changedElsewhere)
            val store = started(harness)
            assertEquals(now, harness.stored().loadSettings().signInRefused)

            store.leave()
            store.awaitIdle()

            assertNull(harness.stored().loadSettings().signInRefused)
        }
    }

    /** Then nobody has said whether the password is good. The list's page is tried once more, and no more often. */
    @Test
    fun `no network, a timeout or an error status is no refusal`() = runTest {
        val failures = listOf<(HttpRequest) -> HttpResponse>(
            { throw ConnectionError(ConnectionError.Code.NotConnectedToInternet) },
            { throw ConnectionError(ConnectionError.Code.TimedOut) },
            { FakePaizo.answer(it, "", 503) }, { FakePaizo.answer(it, "", 403) }
        )
        val harness = harness()
        for ((tries, failure) in failures.withIndex()) {
            harness.paizo.on(FakePaizo.CHECK_LOGIN) { failure(it) }
            val store = started(harness)

            assertNotEquals("", store.state.value.sync.failure)
            assertNull(harness.stored().loadSettings().signInRefused)
            assertEquals(2 * (tries + 1), harness.signIns())
        }
    }

    /** The old password's answer can come when the new one is already kept. */
    @Test
    fun `a refusal that comes after the account has changed isn't held against the new one`() = runTest {
        val harness = harness()
        harness.makeStore()
        val core = StoreCore(harness.environment)
        withContext(core.confined) {
            core.load()
            harness.paizo.on(FakePaizo.CHECK_LOGIN) { request ->
                core.provider.clearRefusal()
                FakePaizo.answer(request, "")
            }
            assertFailsWith<PaizoError.KeptPasswordRefused> { core.provider.fetchAll(1) {} }
            core.awaitSaves()
        }
        assertEquals(1, harness.signIns())
        assertNull(harness.stored().loadSettings().signInRefused)
    }
}
