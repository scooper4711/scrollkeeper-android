package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.tabletopkit.accounts.KeptPasswordError
import io.github.scooper4711.tabletopkit.http.ConnectionError
import io.github.scooper4711.tabletopkit.http.ConnectionError.Code
import io.github.scooper4711.tabletopkit.http.HttpStatusError
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FailureMessageTest {
    @Test
    fun `unreadable pages and answers mean the site changed`() {
        val errors = listOf(
            PayloadError(),
            PaizoError.UnexpectedResponse("Loading library page 1"),
            HttpStatusError("Opening Paizo's sign-in page", 404),
            HttpStatusError("Opening Paizo's sign-in page", 410)
        )
        errors.forEach {
            assertTrue(FailureMessage.isSiteChange(it))
            assertEquals(FailureMessage.SITE_CHANGED, FailureMessage.text(it))
        }
    }

    /** One unreadable answer is more often a hiccup than a change, so the words say to try again first. */
    @Test
    fun `a site change says to try again before blaming a change`() {
        assertEquals(
            "Scrollkeeper couldn't read Paizo's answer. Paizo's website sometimes stumbles for a moment, so try " +
                "again in a few minutes. If it keeps happening, Paizo's website may have changed: check for a newer " +
                "version of the app.",
            FailureMessage.SITE_CHANGED
        )
    }

    @Test
    fun `offline, slow and other connection failures each get their own message`() {
        val messages = Code.entries.groupBy { FailureMessage.text(ConnectionError(it)) }
        assertEquals(
            listOf(
                Code.NotConnectedToInternet, Code.DataNotAllowed, Code.InternationalRoamingOff
            ),
            messages["You are not connected to the internet. Connect and try again."]
        )
        assertEquals(
            setOf(
                Code.NetworkConnectionLost, Code.TimedOut, Code.CannotFindHost, Code.CannotConnectToHost,
                Code.DnsLookupFailed
            ),
            messages["Paizo's website did not answer. Check your connection, or try again later."]?.toSet()
        )
        assertEquals(listOf(Code.Other), messages[Code.Other.description])
        assertFalse(FailureMessage.isSiteChange(ConnectionError(Code.TimedOut)))
    }

    @Test
    fun `Paizo being down is not a site change`() {
        val error = HttpStatusError("Signing in", 503)
        assertFalse(FailureMessage.isSiteChange(error))
        assertEquals(
            "Signing in failed: Paizo's website is not working right now (status 503). Try again later.",
            FailureMessage.text(error)
        )
        assertEquals(
            "Signing in failed: Paizo answered with status 403.",
            FailureMessage.text(HttpStatusError("Signing in", 403))
        )
    }

    @Test
    fun `a refused or missing account leads to the accounts, and nothing else does`() {
        val mended = listOf(PaizoError.KeptPasswordRefused(), PaizoError.CredentialsMissing())
        val others = listOf(
            PaizoError.SignInUnanswered(), PaizoError.TokenExpired(), HttpStatusError("Signing in", 503), Exception()
        )
        assertEquals(mended, (mended + others).filter(FailureMessage::leadsToAccounts))
    }

    @Test
    fun `other failures keep their own words`() {
        val sentences = mapOf(
            PaizoError.CredentialsMissing() to
                "Signing in failed: no Paizo account is set up. Add your account under Accounts.",
            PaizoError.of(KeptPasswordError.Unanswered()) to
                "Signing in failed: Paizo did not answer. Try again later.",
            PaizoError.of(KeptPasswordError.NoAccount()) to
                "Signing in failed: no Paizo account is set up. Add your account under Accounts.",
            PaizoError.SignInRejected() to "Signing in failed: Paizo did not accept the email and password.",
            PaizoError.TokenExpired() to
                "Loading the library failed: the Paizo session expired and could not be renewed.",
            PaizoError.DownloadRefused("No") to "Requesting the download failed: No",
            PaizoError.FileUnavailable("Book") to "Downloading failed: Paizo has no file attached to Book.",
            SourceUnavailableError("Downloading", "DriveThruRPG") to
                "Downloading failed: this version of Scrollkeeper can't reach DriveThruRPG.",
            Exception() to ""
        )
        sentences.forEach { (error, sentence) -> assertEquals(sentence, FailureMessage.text(error)) }
        assertEquals(
            "Loading failed: Paizo's answer was not in the expected form.",
            PaizoError.UnexpectedResponse("Loading").message
        )
    }
}
