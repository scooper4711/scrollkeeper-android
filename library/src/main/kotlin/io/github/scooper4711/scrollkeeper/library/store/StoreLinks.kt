package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.downloads.ConnectionLost
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadFailure
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadLink
import io.github.scooper4711.scrollkeeper.library.downloads.FailureWords
import io.github.scooper4711.scrollkeeper.library.downloads.LinkSource
import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoError
import io.github.scooper4711.scrollkeeper.library.paizo.RemoteFile
import io.github.scooper4711.tabletopkit.http.ConnectionError
import io.github.scooper4711.tabletopkit.http.ConnectionError.Code
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.withContext

/**
 * Asks the store for the link of a file, for the downloads. A free file of the app's own has its public address, and
 * nothing is asked for it.
 *
 * A download runs in the background, also in a process that Android started with no user there. So a link is asked
 * for without the user, and a password that Paizo refused is not sent for it, unless the user has just asked for
 * that very file: then it is tried once.
 */
internal class StoreLinks(
    private val core: StoreCore,
    private val gate: SignInGate,
    /** Reads the stored library and the kept account, unless that is done. */
    private val load: suspend () -> Unit
) : LinkSource {
    private val askedByUser = mutableSetOf<String>()
    private val asking = mutableSetOf<Job>()

    /** The user asked for this file, by downloading it or trying it again. */
    fun noteUserAsked(packageID: String) {
        askedByUser += packageID
    }

    /**
     * Throws `ConnectionLost` when Paizo couldn't be reached, which the run tries again by itself. Anything else ends
     * the download with words for the user; a refused sign-in is among those, and is never tried again by itself.
     */
    override suspend fun link(edition: Edition): DownloadLink = withContext(core.confined) {
        val job = coroutineContext.job
        asking += job
        try {
            // Asked in a process that Android started for the downloads alone, nothing has read the account yet.
            load()
            linkNow(edition)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw if (isInterruption(error)) ConnectionLost() else DownloadFailure(words(error))
        } finally {
            asking -= job
        }
    }

    /** Returns once no link is being asked for. */
    suspend fun join() = asking.toList().joinAll()

    private suspend fun linkNow(edition: Edition): DownloadLink {
        val file = RemoteFile(edition.entitlement)
        val store = edition.entitlement.source.label
        if (file.isPublic) return DownloadLink(file.filePath, store)
        val by = if (askedByUser.remove(edition.id)) AskedBy.User else AskedBy.Background
        if (!core.current.isSignedIn) throw PaizoError.CredentialsMissing()
        return DownloadLink(gate.asking(by) { core.environment.provider.downloadURL(file) }, store)
    }

    /** Never the client's own exception or its message: what is thrown here is stored with the download. */
    private fun words(error: Exception): String = StoreWords.text(error, FailureWords.UNKNOWN)

    private fun isInterruption(error: Exception): Boolean = error is ConnectionError && error.code in interruptions

    private companion object {
        /** The failures of a connection that a later try can get past. */
        val interruptions = setOf(
            Code.NetworkConnectionLost, Code.NotConnectedToInternet, Code.TimedOut, Code.CannotConnectToHost,
            Code.CannotFindHost, Code.DnsLookupFailed, Code.DataNotAllowed, Code.InternationalRoamingOff
        )
    }
}
