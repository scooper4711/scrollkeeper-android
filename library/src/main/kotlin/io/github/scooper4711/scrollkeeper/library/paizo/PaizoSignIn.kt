package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.tabletopkit.accounts.Credentials
import io.github.scooper4711.tabletopkit.accounts.SignInAnswer
import io.github.scooper4711.tabletopkit.http.FormField
import io.github.scooper4711.tabletopkit.http.HttpClient
import io.github.scooper4711.tabletopkit.http.HttpRequest

/** The two requests that sign in to the Paizo store. The cookies they bring stay in `http`. */
internal class PaizoSignIn(private val http: HttpClient, private val endpoints: PaizoEndpoints) {
    /** A step of its own, before the password is sent: when it fails, nothing was. */
    suspend fun openPage() {
        http.send(HttpRequest(endpoints.storeURL("/login.php"))).validated("Opening Paizo's sign-in page")
    }

    /**
     * Sends the account, once, and says what Paizo answered. A refused sign-in is no HTTP error: Paizo leads back to
     * its sign-in page instead of on to the account's. No answer, or an error status, is no refusal: it throws.
     *
     * Any other page counts as a refusal, also one of an outage that is sent as a success. That costs the user one
     * sign-in, where an outage page taken for "try again" would send a refused password again and again. The Apple
     * app has the same rule. It gets narrower only when somebody comes across a real refusal page.
     */
    suspend fun send(account: Credentials): SignInAnswer {
        val fields = listOf(FormField("login_email", account.email), FormField("login_pass", account.password))
        val checkLogin = endpoints.storeURL("/login.php", "action" to "check_login")
        val response = http.send(HttpRequest.postForm(checkLogin, fields)).validated("Signing in")
        val landing = response.finalURL.orEmpty().substringBefore('?').substringBefore('#')
        return if ("account.php" in landing) SignInAnswer.Accepted else SignInAnswer.Refused()
    }
}
