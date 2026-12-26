package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.paizo.FailureMessage
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoError
import io.github.scooper4711.tabletopkit.files.StorageError
import io.github.scooper4711.tabletopkit.http.ConnectionError
import io.github.scooper4711.tabletopkit.http.HttpStatusError
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException

/** What the store tells the user when something fails. Its words are shown, and a download's are stored too. */
internal object StoreWords {
    const val SYNC = "Loading your library failed."
    const val NOT_REPLACED = "Loading your library failed: the list of the account before can't be replaced on this " +
        "device. Check that there is free space, then close Scrollkeeper and open it again."
    const val SIGN_IN = "Signing in failed."
    const val NOT_KEPT = "Signing in failed: the account can't be stored on this device. " +
        "Check that there is free space."
    const val SIGN_OUT = "Signing out failed."

    /** Removing the library stopped halfway. */
    fun notRemoved(error: IOException): String =
        sentences("Removing the library failed: some of it is still on this device.", reason(error), "Try again.")

    /** The download of this name was to be deleted, and is still there. */
    fun notDeleted(name: String, error: IOException) = UndeletedNotice(
        "The Download Wasn't Deleted", sentences("\u201C$name\u201D is still on this device.", reason(error))
    )

    /** So many of an earlier account's downloads were to be removed, and are still there. */
    fun notRemoved(count: Int, error: IOException): UndeletedNotice {
        val left = if (count == 1) "1 download is" else "$count downloads are"
        return UndeletedNotice("Not Everything Was Removed", sentences("$left still on this device.", reason(error)))
    }

    /**
     * What the device gives as its reason, without the file's path, which its own message begins with. Empty when it
     * gives none.
     */
    private fun reason(error: IOException): String {
        if (error is AccessDeniedException) return "Android didn't allow it."
        val given = (error as? FileSystemException)?.reason.orEmpty()
        return if (given.isBlank()) "" else "The device's reason: $given."
    }

    private fun sentences(vararg all: String) = all.filter(String::isNotEmpty).joinToString(" ")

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
