package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.tabletopkit.http.ConnectionError
import io.github.scooper4711.tabletopkit.http.ConnectionError.Code
import io.github.scooper4711.tabletopkit.http.HttpStatusError

/**
 * What to tell the user when talking to Paizo fails: one message for each kind of failure, so none of them ends as an
 * empty library or a spinner that never stops.
 */
object FailureMessage {
    /**
     * Says to try again first, since one unreadable answer is more often a passing hiccup than a change, and where to
     * find a version that follows a change that lasts.
     */
    const val SITE_CHANGED = "Scrollkeeper couldn't read Paizo's answer. Paizo's website sometimes stumbles " +
        "for a moment, so try again in a few minutes. If it keeps happening, Paizo's website may have changed: " +
        "check for a newer version of the app."

    private const val SERVER_ERROR = 500
    private val goneStatuses = setOf(404, 410)

    /** The message for `error`, as Settings and the library show it. */
    fun text(error: Throwable): String = when {
        isSiteChange(error) -> SITE_CHANGED
        error is ConnectionError -> connectionText(error)
        error is HttpStatusError -> statusText(error)
        else -> error.message.orEmpty()
    }

    /** True when what the user can do about it is under Accounts. */
    fun leadsToAccounts(error: Throwable): Boolean =
        error is PaizoError.KeptPasswordRefused || error is PaizoError.CredentialsMissing

    /** True when Paizo's pages or answers no longer look the way Scrollkeeper reads them. */
    fun isSiteChange(error: Throwable): Boolean = when (error) {
        is PayloadError, is PaizoError.UnexpectedResponse -> true
        is HttpStatusError -> error.status in goneStatuses
        else -> false
    }

    private fun statusText(error: HttpStatusError): String = if (error.status >= SERVER_ERROR) {
        "${error.operation} failed: Paizo's website is not working right now (status ${error.status}). Try again later."
    } else {
        "${error.operation} failed: Paizo answered with status ${error.status}."
    }

    private fun connectionText(error: ConnectionError): String = when (error.code) {
        Code.NotConnectedToInternet, Code.DataNotAllowed, Code.InternationalRoamingOff ->
            "You are not connected to the internet. Connect and try again."
        // A lost connection is one the site closed: the device may well be online.
        Code.NetworkConnectionLost, Code.TimedOut, Code.CannotFindHost, Code.CannotConnectToHost,
        Code.DnsLookupFailed ->
            "Paizo's website did not answer. Check your connection, or try again later."
        else -> error.code.description
    }
}
