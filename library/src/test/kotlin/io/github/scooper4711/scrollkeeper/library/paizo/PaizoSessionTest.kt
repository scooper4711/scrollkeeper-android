package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo.Companion.ACCOUNT
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo.Companion.answer
import io.github.scooper4711.tabletopkit.accounts.Credentials
import io.github.scooper4711.tabletopkit.accounts.InMemoryCredentialStore
import io.github.scooper4711.tabletopkit.accounts.InMemoryRefusalMark
import io.github.scooper4711.tabletopkit.accounts.KeptPassword
import io.github.scooper4711.tabletopkit.http.ConnectionError
import io.github.scooper4711.tabletopkit.http.HttpRequest
import io.github.scooper4711.tabletopkit.http.HttpResponse
import java.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toKotlinDuration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** Signing in and the life of a token, in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class PaizoSessionTest {
    private val paizo = FakePaizo()
    private val credentials = InMemoryCredentialStore(ACCOUNT)
    private val refusal = InMemoryRefusalMark()
    private val lifetime = Duration.ofMinutes(15)

    private fun TestScope.makeSession() =
        PaizoSession(paizo, KeptPassword(credentials, refusal), timing = virtualTiming())

    /** A store that, like Paizo's, hands out one token until it has expired and then the next. */
    private fun TestScope.installCachingStore() {
        paizo.installSignIn()
        paizo.on("/customer/current.jwt") { answer(it, currentToken()) }
    }

    private fun TestScope.currentToken(): String {
        val period = currentTime / lifetime.toMillis()
        return FakePaizo.makeToken(START.plus(lifetime.multipliedBy(period + 1)), "period $period")
    }

    private val tokenRequests: Int
        get() = paizo.count("current.jwt")

    private val signIns: Int
        get() = paizo.count("action=check_login")

    /** A store whose session is signed in only once the account has been sent. */
    private fun installSignedOutStore() {
        paizo.installSignIn()
        paizo.on("/customer/current.jwt") { answer(it, if (signIns > 0) FakePaizo.TOKEN else "<html></html>") }
    }

    @Test
    fun `sign-in opens the form, posts the kept account as form fields, then reads the library page`() = runTest {
        installSignedOutStore()
        makeSession().customerToken()
        val token = paizo.requestLines.first()
        assertEquals(
            listOf(
                token, "GET https://store.paizo.com/login.php", FakePaizo.CHECK_LOGIN,
                "GET https://store.paizo.com/library/", token
            ),
            paizo.requestLines
        )
        assertEquals("application/x-www-form-urlencoded", paizo.requests[2].header("Content-Type"))
        assertEquals(
            mapOf("login_email" to FakePaizo.EMAIL, "login_pass" to FakePaizo.PASSWORD),
            FakePaizo.formFields(paizo.requests[2])
        )
    }

    @Test
    fun `sign-in adopts the endpoints published by the library page`() = runTest {
        installSignedOutStore()
        paizo.on(
            "https://store.paizo.com/library/", """const appUrl = "https://new.paizo.com"; const appId = "abc123";"""
        )
        val session = makeSession()
        session.customerToken()
        assertEquals(PaizoEndpoints("https://store.paizo.com", "https://new.paizo.com", "abc123"),
            session.currentEndpoints())
    }

    @Test
    fun `the known endpoints stay when the library page cannot be loaded`() = runTest {
        val failures = listOf<(HttpRequest) -> HttpResponse>(
            { answer(it, "const appId = \"wrong\";", 503) },
            { throw ConnectionError(ConnectionError.Code.TimedOut) }
        )
        for (failure in failures) {
            installSignedOutStore()
            paizo.on("https://store.paizo.com/library/") { failure(it) }
            val session = makeSession()
            session.renewedCustomerToken(replacing = "")
            assertEquals(PaizoEndpoints.standard, session.currentEndpoints())
        }
    }

    @Test
    fun `a refused account is asked nothing with until the user signs in`() = runTest {
        paizo.installSignIn()
        paizo.on("/customer/current.jwt", "", status = 404)
        credentials.save(Credentials(FakePaizo.EMAIL, "old password"))
        val password = KeptPassword(credentials, refusal)
        val session = PaizoSession(paizo, password, timing = virtualTiming())

        repeat(3) { assertThrows<PaizoError.KeptPasswordRefused> { session.customerToken() } }
        assertEquals(1, signIns)
        assertEquals(1, tokenRequests)

        password.keep(ACCOUNT)
        assertThrows<PaizoError.UnexpectedResponse> { session.customerToken() }
        assertEquals(2, signIns)
    }

    @Test
    fun `a sign-in page that doesn't open isn't a password sent without an answer`() = runTest {
        paizo.installSignIn()
        paizo.on("/customer/current.jwt", "", status = 404)
        paizo.on("GET https://store.paizo.com/login.php") { throw ConnectionError(ConnectionError.Code.TimedOut) }
        val session = makeSession()

        repeat(5) { assertThrows<ConnectionError> { session.customerToken() } }

        assertEquals(0, signIns)
        assertEquals(5, paizo.count("GET https://store.paizo.com/login.php"))
    }

    @Test
    fun `a token is reused until 45 seconds before it expires`() = runTest {
        installCachingStore()
        val session = makeSession()
        val first = session.customerToken()

        delay((lifetime - PaizoSession.MINIMUM_USABLE_LIFE).toKotlinDuration() - 1.seconds)

        assertEquals(first, session.customerToken())
        assertEquals(1, tokenRequests)
        assertEquals(0, signIns)
        delay(1.seconds)
        assertNotEquals(first, session.customerToken())
    }

    @Test
    fun `waits out a token that is about to expire`() = runTest {
        installCachingStore()
        val session = makeSession()
        val first = session.customerToken()

        delay(880.seconds)
        val second = session.customerToken()

        assertEquals(TokenClaims.expiry(first)?.plus(lifetime), TokenClaims.expiry(second))
        // One request returned the dying token, the next one, after the wait, its successor.
        assertEquals(3, tokenRequests)
        assertEquals(902_000, currentTime)
    }

    @Test
    fun `a token that arrives already expired is asked for again two seconds later`() = runTest {
        paizo.installSignIn()
        paizo.on("/customer/current.jwt") {
            answer(it, FakePaizo.makeToken(START.plusSeconds(if (currentTime == 0L) -100 else 900)))
        }
        assertEquals(FakePaizo.makeToken(START.plusSeconds(900)), makeSession().customerToken())
        assertEquals(2_000, currentTime)
    }

    @Test
    fun `renewal returns the same token while the store has no newer one`() = runTest {
        installCachingStore()
        val session = makeSession()
        val token = session.customerToken()

        assertEquals(token, session.renewedCustomerToken(replacing = token))
        assertEquals(2, tokenRequests)
        assertEquals(0, signIns)
    }

    @Test
    fun `callers holding an older token get the current one without asking`() = runTest {
        installCachingStore()
        val session = makeSession()
        val current = session.customerToken()

        assertEquals(current, session.renewedCustomerToken(replacing = "an.older.token"))
        assertEquals(1, tokenRequests)
    }

    @Test
    fun `a token with an unreadable expiry is renewed after the fallback lifetime`() = runTest {
        paizo.installSignedInStore()
        val session = makeSession()
        session.customerToken()

        delay((PaizoSession.FALLBACK_LIFETIME - PaizoSession.MINIMUM_USABLE_LIFE).toKotlinDuration() - 1.seconds)
        session.customerToken()
        assertEquals(1, tokenRequests)

        delay(2.seconds)
        session.customerToken()
        assertEquals(2, tokenRequests)
    }

    @Test
    fun `signs in with the kept account when the store session is missing`() = runTest {
        var signedIn = false
        paizo.installSignIn()
        paizo.on(FakePaizo.CHECK_LOGIN) { FakePaizo.signedIn(true).also { signedIn = true } }
        paizo.on("/customer/current.jwt") {
            answer(it, if (signedIn) " ${FakePaizo.TOKEN}\n" else "<html>Please.sign.in</html>")
        }
        assertEquals(FakePaizo.TOKEN, makeSession().customerToken())
    }

    @Test
    fun `a token in an answer of failure is none`() = runTest {
        paizo.installSignIn()
        paizo.on("/customer/current.jwt", FakePaizo.TOKEN, status = 404)
        val error = assertThrows<PaizoError.UnexpectedResponse> { makeSession().customerToken() }
        assertEquals("Requesting the customer token", error.operation)
        assertEquals(1, signIns)
    }

    @Test
    fun `a token needs a complete account`() = runTest {
        paizo.installSignIn()
        paizo.on("/customer/current.jwt", "", status = 401)
        credentials.delete()
        assertThrows<PaizoError.CredentialsMissing> { makeSession().customerToken() }
        credentials.save(Credentials(FakePaizo.EMAIL, ""))
        assertThrows<PaizoError.CredentialsMissing> { makeSession().customerToken() }
        assertEquals(0, signIns)
    }

    @Test
    fun `callers at the same time share one renewal, and its failure`() = runTest {
        paizo.on("/customer/current.jwt") {
            delay(1.seconds)
            throw ConnectionError(ConnectionError.Code.TimedOut)
        }
        val session = makeSession()
        val failed = List(3) { async { runCatching { session.customerToken() } } }.awaitAll()
        assertTrue(failed.all { it.exceptionOrNull() is ConnectionError })
        assertEquals(1, tokenRequests)

        paizo.installSignedInStore()
        val tokens = List(3) { async { session.renewedCustomerToken(replacing = "") } }.awaitAll()
        assertEquals(List(3) { FakePaizo.TOKEN }, tokens)
        assertEquals(2, tokenRequests)
    }

    @Test
    fun `canceling one caller leaves the renewal to the others`() = runTest {
        paizo.on("/customer/current.jwt") {
            delay(10.seconds)
            answer(it, FakePaizo.TOKEN)
        }
        val session = makeSession()
        val first = async { session.customerToken() }
        val second = async { session.customerToken() }
        runCurrent()

        first.cancelAndJoin()

        assertEquals(0, currentTime, "the canceled caller doesn't wait")
        assertEquals(FakePaizo.TOKEN, second.await())
        assertEquals(1, tokenRequests)
    }

    @Test
    fun `a renewal whose callers all left still gives its token to the next`() = runTest {
        paizo.on("/customer/current.jwt") {
            delay(10.seconds)
            answer(it, FakePaizo.TOKEN)
        }
        val session = makeSession()
        val only = async { session.customerToken() }
        runCurrent()
        only.cancelAndJoin()

        delay(11.seconds)

        assertEquals(FakePaizo.TOKEN, session.customerToken())
        assertEquals(1, tokenRequests)
    }

    @Test
    fun `live timing uses the real clock`() {
        val before = java.time.Instant.now()
        assertTrue(SessionTiming().now() >= before)
    }
}
