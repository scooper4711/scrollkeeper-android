package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoError
import io.github.scooper4711.scrollkeeper.library.paizo.now
import io.github.scooper4711.tabletopkit.accounts.Credentials
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir

/**
 * A password that Paizo refused is not sent again by work nobody asked for, not even by a process started later.
 * The user may try once more, by opening the app.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RefusedSignInTest {
    @TempDir
    lateinit var temporary: File

    private val refusal = "Signing in failed: Paizo did not accept the email and password."
    private val changedElsewhere = Credentials(FakePaizo.EMAIL, "changed on another device")

    /** A kept account whose password Paizo no longer takes, and a store session that has ended. */
    private fun TestScope.harness() = StoreHarness(this, temporary, account = changedElsewhere).also {
        it.paizo.on("GET https://store.paizo.com/customer/current.jwt", "", 401)
    }

    private fun StoreHarness.signIns() = paizo.count("action=check_login")

    private suspend fun TestScope.started(harness: StoreHarness, by: AskedBy): LibraryStore {
        val store = harness.makeStore()
        store.start(by)
        advanceUntilIdle()
        return store
    }

    @Test
    fun `a refusal is told, and its time is kept with nothing of the account beside it`() = runTest {
        val harness = harness()

        val store = started(harness, AskedBy.User)

        assertEquals(refusal, store.state.value.sync.failure)
        assertEquals(1, harness.signIns())
        assertEquals(now, harness.stored().loadSettings().signInRefused)
        val kept = File(harness.data, "settings.json").readText()
        assertFalse(listOf("gamer", "example.com", "changed").any { it in kept })
    }

    /** What a new process gets when it lists the library with no user there. */
    private suspend fun askWithoutTheUser(harness: StoreHarness) {
        harness.makeStore()
        val core = StoreCore(harness.environment)
        withContext(core.confined) {
            core.load()
            assertFailsWith<PaizoError.SignInRejected> {
                SignInGate(core).asking(AskedBy.Background) { harness.environment.provider.fetchAll(1) {} }
            }
            core.awaitSaves()
        }
    }

    @Test
    fun `work that starts without the user doesn't ask Paizo, in a later process either`() = runTest {
        val harness = harness()
        started(harness, AskedBy.User)
        val asked = harness.paizo.requests.size

        val restarted = started(harness, AskedBy.Background)
        askWithoutTheUser(harness)

        assertEquals(AccountState.SignedIn(FakePaizo.EMAIL), restarted.state.value.account)
        assertEquals(asked, harness.paizo.requests.size)
    }

    @Test
    fun `the user may try once more by opening the app, and no more often in that launch`() = runTest {
        val harness = harness()
        started(harness, AskedBy.User)

        val reopened = started(harness, AskedBy.User)
        assertEquals(2, harness.signIns())
        reopened.loadLibrary()
        reopened.checkForNewTitles()
        advanceUntilIdle()

        assertEquals(refusal, reopened.state.value.sync.failure)
        assertEquals(2, harness.signIns())
    }

    @Test
    fun `work without the user asks while nothing was refused, and a refusal it meets is kept`() = runTest {
        val harness = harness()

        askWithoutTheUser(harness)
        assertEquals(1, harness.signIns())
        assertEquals(now, harness.stored().loadSettings().signInRefused)
        askWithoutTheUser(harness)

        assertEquals(1, harness.signIns())
    }

    @Test
    fun `an answer from Paizo ends the refusal`() = runTest {
        val harness = harness()
        started(harness, AskedBy.User)
        harness.paizo.installSignedInStore()

        val reopened = started(harness, AskedBy.User)

        assertEquals("", reopened.state.value.sync.failure)
        assertEquals(2, reopened.state.value.titles.size)
        assertNull(harness.stored().loadSettings().signInRefused)
    }

    @Test
    fun `signing in anew, or signing out, ends the refusal`() = runTest {
        val harness = harness()
        val store = started(harness, AskedBy.User)

        assertEquals(AccountOutcome.Done, store.signIn(FakePaizo.EMAIL, FakePaizo.PASSWORD))
        store.awaitIdle()
        assertNull(harness.stored().loadSettings().signInRefused)

        harness.credentials.save(changedElsewhere)
        val refused = started(harness, AskedBy.User)
        assertEquals(now, harness.stored().loadSettings().signInRefused)
        refused.signOut()
        refused.awaitIdle()

        assertNull(harness.stored().loadSettings().signInRefused)
    }
}
