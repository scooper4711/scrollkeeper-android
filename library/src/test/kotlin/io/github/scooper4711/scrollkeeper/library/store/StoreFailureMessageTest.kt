package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.paizo.FailureMessage
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.tabletopkit.http.ConnectionError
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** What the store tells the user when Paizo fails. Ported from the Swift's `StoreFailureMessageTests`. */
@OptIn(ExperimentalCoroutinesApi::class)
class StoreFailureMessageTest {
    @TempDir
    lateinit var temporary: File

    private val signInPage = "GET https://store.paizo.com/login.php"

    /** What a sign-in says after `arrange` changed the made-up Paizo; empty when it is accepted. */
    private suspend fun TestScope.failureMessage(
        password: String = FakePaizo.PASSWORD,
        arrange: FakePaizo.() -> Unit = {}
    ): String {
        val harness = StoreHarness(this, temporary, account = null)
        harness.paizo.arrange()
        val outcome = harness.makeSyncedStore().signIn(FakePaizo.EMAIL, password)
        return (outcome as? AccountOutcome.Refused)?.message.orEmpty()
    }

    @Test
    fun `a changed sign-in page says that the Paizo site changed`() = runTest {
        assertEquals(FailureMessage.SITE_CHANGED, failureMessage { on(signInPage, "gone", 404) })
    }

    @Test
    fun `Paizo being down says so`() = runTest {
        assertContains(failureMessage { on(signInPage, "", 503) }, "not working right now")
    }

    @Test
    fun `no network says so`() = runTest {
        val offline = ConnectionError(ConnectionError.Code.NotConnectedToInternet)
        assertContains(failureMessage { on(signInPage) { throw offline } }, "not connected to the internet")
    }

    @Test
    fun `a wrong password still says Paizo did not accept it`() = runTest {
        val message = failureMessage(password = "wrong")

        assertEquals("Signing in failed: Paizo did not accept the email and password.", message)
        assertEquals("", failureMessage())
    }

    @Test
    fun `a library page that can't be read ends the sync with the site changed message`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.paizo.on("GET https://app.paizo.com/customer-library", "<html>redesigned</html>")

        val state = harness.makeSyncedStore().state.value

        assertFalse(state.sync.isRunning)
        assertEquals(FailureMessage.SITE_CHANGED, state.sync.failure)
    }
}
