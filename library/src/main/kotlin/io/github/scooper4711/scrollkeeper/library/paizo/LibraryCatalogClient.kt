package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.models.FileStatus
import io.github.scooper4711.scrollkeeper.library.models.LibraryPage
import io.github.scooper4711.tabletopkit.http.FormField
import io.github.scooper4711.tabletopkit.http.HttpClient
import io.github.scooper4711.tabletopkit.http.HttpRequest
import io.github.scooper4711.tabletopkit.http.HttpStatusError
import kotlinx.serialization.Serializable

/** Reads the library listing and requests downloads from Paizo's library app. */
class LibraryCatalogClient(private val http: HttpClient, private val session: PaizoSession) : FileStatusLookup {
    private val parser = FlightPayloadParser()

    /** One page of fifty entitlements, newest first. Pages start at 1. */
    suspend fun fetchPage(number: Int): LibraryPage {
        val token = session.customerToken()
        val page = requestPage(number, token)
        if (!page.tokenExpired) return page
        val retried = requestPage(number, session.renewedCustomerToken(replacing = token))
        if (retried.tokenExpired) throw PaizoError.TokenExpired()
        return retried
    }

    /** A signed address that can be downloaded without further authentication: never to be logged or stored. */
    suspend fun signedDownloadURL(file: RemoteFile): String {
        if (!file.isAvailable) throw PaizoError.FileUnavailable(file.displayName)
        return withToken { token -> requestSignedURL(file, token) }
    }

    /** The current state of one edition's file. This costs Paizo far less than a library page. */
    override suspend fun fetchFileStatus(packageID: String): FileStatus =
        withToken { token -> requestFileStatus(packageID, token) }

    /**
     * Paizo answers with a server error when the token has lapsed, so a failed request is tried once more with a
     * renewed token.
     */
    private suspend fun <Answer> withToken(ask: suspend (String) -> Answer): Answer {
        val token = session.customerToken()
        return try {
            ask(token)
        } catch (_: HttpStatusError) {
            ask(session.renewedCustomerToken(replacing = token))
        }
    }

    private suspend fun requestPage(number: Int, token: String): LibraryPage {
        val address = session.currentEndpoints()
            .appURL("/customer-library", "token" to token, "page" to "$number")
        return parser.parsePage(http.send(HttpRequest(address)).validated("Loading library page $number").text)
    }

    private suspend fun requestFileStatus(packageID: String, token: String): FileStatus {
        val operation = "Checking $packageID for an update"
        val address = session.currentEndpoints()
            .appURL("/api/library/entitlement/customer/$packageID", "token" to token)
        val response = http.send(HttpRequest(address)).validated(operation)
        val found = WireJson.decode(FileStatusRecord.serializer(), response.text)?.data?.digitalPackage
            ?: throw PaizoError.UnexpectedResponse(operation)
        return FileStatus(
            packageID = packageID,
            dateUpdated = found.dateLastUpdated?.let(PaizoDateParser::parse),
            fileName = found.file.orEmpty(),
            filePath = found.filepath.orEmpty()
        )
    }

    private suspend fun requestSignedURL(file: RemoteFile, token: String): String {
        val operation = "Requesting the download link"
        val ticket = requestTicket(file, token)
        val address = session.currentEndpoints().appURL("/api/library/download/$ticket", "token" to token)
        val response = http.send(HttpRequest(address)).validated(operation)
        return WireJson.decode(DownloadAnswer.serializer(), response.text)?.data?.value.orEmpty()
            .ifEmpty { throw PaizoError.UnexpectedResponse(operation) }
    }

    private suspend fun requestTicket(file: RemoteFile, token: String): String {
        val operation = "Requesting the download ticket"
        // The order of these fields matters: Paizo reads them by position.
        val fields = listOf(
            FormField("key", file.downloadKey),
            FormField("legacy", "${file.isLegacyStorage}"),
            FormField("token", token),
            FormField("customer", file.customerID)
        )
        val address = session.currentEndpoints().appURL("/api/library/download")
        val response = http.send(HttpRequest.postJson(address, fields)).validated(operation)
        val answer = WireJson.decode(DownloadAnswer.serializer(), response.text)
            ?: throw PaizoError.UnexpectedResponse(operation)
        // Paizo's own words are shown to the user, but never with the token they might quote.
        val reason = answer.error.orEmpty().replace(token, "...")
        if (reason.isNotEmpty()) throw PaizoError.DownloadRefused(reason)
        return answer.data?.value.orEmpty().ifEmpty { throw PaizoError.UnexpectedResponse(operation) }
    }

    /** A ticket or a signed address, or why there is none, which comes with a status of success. */
    @Serializable
    private class DownloadAnswer(val data: FlexibleString? = null, val error: String? = null)
}
