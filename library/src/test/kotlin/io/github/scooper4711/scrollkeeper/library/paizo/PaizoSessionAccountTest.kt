package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo.Companion.answer
import io.github.scooper4711.tabletopkit.accounts.Credentials
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The session's token belongs to the customer signed in last. */
@OptIn(ExperimentalCoroutinesApi::class)
class PaizoSessionAccountTest {
    private val first = FakePaizo.ACCOUNT
    private val second = Credentials("player@example.com", "second secret")
    private val paizo = FakePaizo()

    /** Whose store session it is: like Paizo's, that of the last customer signed in, whichever session asked. */
    private var current = first.email

    private val password = keptPassword(first)

    /** As the store does when the user signs in as another customer. */
    private suspend fun PaizoSession.replaceAccount() {
        password.keep(second)
        current = second.email
        forget()
    }

    private fun TestScope.makeSession(): PaizoSession {
        paizo.installSignIn()
        paizo.on(FakePaizo.CHECK_LOGIN) { request ->
            val fields = FakePaizo.formFields(request)
            val customer = listOf(first, second)
                .firstOrNull { it == Credentials(fields.getValue("login_email"), fields.getValue("login_pass")) }
            customer?.let { current = it.email }
            FakePaizo.signedIn(customer != null)
        }
        paizo.on("/customer/current.jwt") { answer(it, tokenOf(current)) }
        return PaizoSession(paizo, password, timing = virtualTiming())
    }

    private fun tokenOf(email: String) = FakePaizo.makeToken(START.plusSeconds(900), email)

    @Test
    fun `signing in as another customer drops the cached token`() = runTest {
        val session = makeSession()
        assertEquals(tokenOf(first.email), session.customerToken())
        session.replaceAccount()
        assertEquals(tokenOf(second.email), session.customerToken())
    }

    @Test
    fun `a token on its way during a sign-in is asked for again`() = runTest {
        for (endsWhenCanceled in listOf(true, false)) {
            current = first.email
            password.keep(first)
            val session = makeSession()
            paizo.on("/customer/current.jwt") { request ->
                // Read now, answered later: by then it is the old customer's.
                val answer = answer(request, tokenOf(current))
                if (endsWhenCanceled) delay(5.seconds) else withContext(NonCancellable) { delay(5.seconds) }
                answer
            }
            val token = async { session.customerToken() }
            runCurrent()

            session.replaceAccount()

            assertEquals(tokenOf(second.email), token.await())
            assertEquals(tokenOf(second.email), session.customerToken())
        }
    }

    @Test
    fun `a renewal that fails for the old account is no failure of the new one's`() = runTest {
        val session = makeSession()
        var asked = 0
        paizo.on("/customer/current.jwt") { request ->
            asked += 1
            if (asked == 1) {
                withContext(NonCancellable) { delay(5.seconds) }
                throw PaizoError.TokenExpired()
            }
            answer(request, tokenOf(current))
        }
        val token = async { session.customerToken() }
        runCurrent()
        session.replaceAccount()
        assertEquals(tokenOf(second.email), token.await())
    }

    @Test
    fun `a token on its way when the account is forgotten is worthless`() = runTest {
        val session = makeSession()
        paizo.on("/customer/current.jwt") { request ->
            val answer = answer(request, tokenOf(current))
            delay(5.seconds)
            answer
        }
        val token = async { session.customerToken() }
        runCurrent()
        // The answer on its way was already read as the first customer's.
        current = second.email
        session.forget()
        assertEquals(tokenOf(second.email), token.await())
    }

    @Test
    fun `a token that arrived just before the account was forgotten is worthless too`() = runTest {
        val session = makeSession()
        paizo.on("/customer/current.jwt") { request ->
            val answer = answer(request, tokenOf(current))
            delay(5.seconds)
            answer
        }
        val token = async { session.customerToken() }
        runCurrent()
        // Lands between the renewal's end and the moment its caller goes on.
        val forgetting = async {
            delay(5.seconds)
            current = second.email
            session.forget()
        }
        assertEquals(tokenOf(second.email), token.await())
        forgetting.await()
    }

    @Test
    fun `forgetting drops the token and the cookies`() = runTest {
        val session = makeSession()
        session.customerToken()
        session.forget()
        session.customerToken()
        assertEquals(1, paizo.forgotten)
        assertEquals(2, paizo.count("current.jwt"))
    }

    @Test
    fun `an answer that comes after another customer signed in is dropped, with the cookies it brought`() = runTest {
        val session = makeSession()
        var isSignedIn = false
        paizo.on("/customer/current.jwt") { answer(it, if (isSignedIn) tokenOf(current) else "") }
        paizo.on(FakePaizo.CHECK_LOGIN) { request ->
            val email = FakePaizo.formFields(request).getValue("login_email")
            // Kept, but the session hasn't been told yet.
            if (email == first.email) password.keep(second)
            isSignedIn = true
            current = email
            FakePaizo.signedIn(true)
        }

        assertEquals(tokenOf(second.email), session.customerToken())

        assertEquals(2, paizo.count("action=check_login"))
        assertEquals(1, paizo.forgotten)
    }
}
