package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoPages
import io.github.scooper4711.scrollkeeper.library.paizo.START
import io.github.scooper4711.tabletopkit.accounts.Credentials
import java.util.Locale

/**
 * A Paizo store with two customers, each with a token and a library of their own. Like Paizo's, the store session is
 * that of the last customer signed in, whichever session asked.
 */
class TwoCustomers(private val paizo: FakePaizo) {
    private var current = first.email

    init {
        paizo.on(FakePaizo.CHECK_LOGIN) { FakePaizo.signedIn(signIn(FakePaizo.formFields(it))) }
        paizo.on("GET https://store.paizo.com/customer/current.jwt") { FakePaizo.answer(it, token(current)) }
        paizo.on("https://app.paizo.com/customer-library") { request ->
            val isSecond = FakePaizo.queryValue("token", request) == token(second.email)
            FakePaizo.answer(request, if (isSecond) secondPage else firstPage)
        }
    }

    /** True when the form names a customer, who is then signed in. The email matches whatever its case and spaces. */
    private fun signIn(fields: Map<String, String>): Boolean {
        val email = fields["login_email"].orEmpty().trim().lowercase(Locale.ROOT)
        val customer = listOf(first, second).firstOrNull { it.email == email && it.password == fields["login_pass"] }
        customer?.let { current = it.email }
        return customer != null
    }

    companion object {
        val first = FakePaizo.ACCOUNT
        val second = Credentials("player@example.com", "second secret")

        private val firstPage = PaizoPages.libraryPageHTML(
            listOf(PaizoPages.record("first-1", "First Customer's Book", "PZO1E")), 1
        )
        private val secondPage = PaizoPages.libraryPageHTML(
            listOf(PaizoPages.record("second-1", "Second Customer's Map", "PZO2E", "map.pdf")), 1
        )

        fun token(email: String): String = FakePaizo.makeToken(START.plusSeconds(900), email)
    }
}
