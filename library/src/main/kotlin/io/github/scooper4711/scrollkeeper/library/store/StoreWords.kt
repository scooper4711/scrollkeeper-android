package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.paizo.FailureMessage
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoError
import io.github.scooper4711.tabletopkit.files.StorageError
import io.github.scooper4711.tabletopkit.http.ConnectionError
import io.github.scooper4711.tabletopkit.http.HttpStatusError

/** What the store tells the user when something fails. Its words are shown, and a download's are stored too. */
internal object StoreWords {
    const val SYNC = "Loading your library failed."
    const val NOT_REPLACED = "Loading your library failed: the list of the account before can't be replaced on this " +
        "device. Check that there is free space, then close Scrollkeeper and open it again."
    const val NOT_REMOVED = "Removing the library failed: some of it is still on this device. Try again."
    const val SIGN_IN = "Signing in failed."
    const val NOT_KEPT = "Signing in failed: the account can't be stored on this device. " +
        "Check that there is free space."
    const val SIGN_OUT = "Signing out failed."

    /**
     * The words for `error` when this app wrote them. Any other error gets `otherwise`: its message is some library's
     * own, and can hold a host name or an address.
     */
    fun text(error: Throwable, otherwise: String): String {
        val isOurs = error is PaizoError || error is HttpStatusError || error is ConnectionError ||
            error is StorageError || FailureMessage.isSiteChange(error)
        return if (isOurs) FailureMessage.text(error).ifBlank { otherwise } else otherwise
    }
}
