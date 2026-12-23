package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.Fixtures
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo.Companion.answer
import io.github.scooper4711.tabletopkit.accounts.InMemoryCredentialStore
import io.github.scooper4711.tabletopkit.http.HttpStatusError
import java.time.Instant
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class LibraryCatalogClientTest {
    private val paizo = FakePaizo().apply { installSignedInStore() }
    private val library = "https://app.paizo.com/customer-library"
    private val link = "GET https://app.paizo.com/api/library/download/ticket-1"
    private val book = RemoteFile(Fixtures.entitlement("Book"))

    private fun TestScope.makeClient() = LibraryCatalogClient(
        paizo, PaizoSession(paizo, InMemoryCredentialStore(FakePaizo.ACCOUNT), timing = virtualTiming())
    )

    private fun ticketRequest(): String = FakePaizo.bodyOf(paizo.requests.last { "POST" == it.method.text })

    @Test
    fun `fetches the requested page with the token`() = runTest {
        paizo.installLibrary((1..5).map { PaizoPages.record("p$it", "Book $it") })
        val page = makeClient().fetchPage(3)
        assertEquals(listOf("p5"), page.entitlements.map { it.packageID })
        assertEquals(5, page.totalCount)
        assertEquals(1, paizo.count("customer-library?token=${FakePaizo.TOKEN}&page=3"))
    }

    @Test
    fun `renews the token once when a page reports it expired`() = runTest {
        var attempts = 0
        paizo.on(library) {
            attempts += 1
            answer(it, PaizoPages.libraryPageHTML(emptyList(), 0, tokenExpired = attempts == 1))
        }
        assertFalse(makeClient().fetchPage(1).tokenExpired)
        assertEquals(2, paizo.count("current.jwt"))
    }

    @Test
    fun `fails when the token stays expired`() = runTest {
        paizo.on(library, PaizoPages.libraryPageHTML(emptyList(), 0, tokenExpired = true))
        assertThrows<PaizoError.TokenExpired> { makeClient().fetchPage(1) }
        assertEquals(2, paizo.count("customer-library"))
    }

    @Test
    fun `reports a failed status with the operation`() = runTest {
        paizo.on(library, "busy", status = 503)
        val error = assertThrows<HttpStatusError> { makeClient().fetchPage(2) }
        assertEquals(HttpStatusError("Loading library page 2", 503), error)
    }

    @Test
    fun `signs a download for the new storage by file name`() = runTest {
        paizo.installDownloads()
        val file = book.copy(fileName = "abc-Book One.pdf")
        assertEquals(FakePaizo.SIGNED, makeClient().signedDownloadURL(file))
        // Paizo reads the fields by position, so their order is part of the contract.
        assertEquals(
            """{"key":"abc-Book One.pdf","legacy":"false","token":"header.payload.signature","customer":"1001"}""",
            ticketRequest()
        )
        assertEquals(1, paizo.count("$link?token=${FakePaizo.TOKEN}"))
    }

    @Test
    fun `signs a download for the legacy storage by its decoded path`() = runTest {
        paizo.installDownloads()
        val path = "https://s3.example/com.paizo.downloads.raw/PaizoPublishing%2CLLC/T/T.epub?X-Amz=1"
        makeClient().signedDownloadURL(book.copy(filePath = path))
        assertTrue(ticketRequest().startsWith("""{"key":"PaizoPublishing,LLC/T/T.epub","legacy":"true","""))
    }

    @Test
    fun `a download refused for a lapsed token is tried again with a renewed one`() = runTest {
        paizo.installDownloads()
        var attempts = 0
        paizo.on(FakePaizo.TICKETS) {
            attempts += 1
            answer(it, """{"data":"ticket-1"}""", status = if (attempts == 1) 500 else 200)
        }
        assertEquals(FakePaizo.SIGNED, makeClient().signedDownloadURL(book))
        assertEquals(2, attempts)
        assertEquals(2, paizo.count("current.jwt"))
    }

    @Test
    fun `a download that keeps failing reports the step`() = runTest {
        paizo.installDownloads()
        paizo.on(link, "", status = 500)
        val error = assertThrows<HttpStatusError> { makeClient().signedDownloadURL(book) }
        assertEquals(HttpStatusError("Requesting the download link", 500), error)
    }

    @Test
    fun `refuses files Paizo has not attached`() = runTest {
        val file = RemoteFile(Fixtures.entitlement("Unreleased Scenario", file = ""))
        val error = assertThrows<PaizoError.FileUnavailable> { makeClient().signedDownloadURL(file) }
        assertEquals("Unreleased Scenario", error.name)
        assertEquals(emptyList<String>(), paizo.requestLines)
    }

    @Test
    fun `a refusal is an answer of success with a reason, which is not asked again`() = runTest {
        paizo.on(FakePaizo.TICKETS, """{"error":"Not entitled","data":null}""")
        val error = assertThrows<PaizoError.DownloadRefused> { makeClient().signedDownloadURL(book) }
        assertEquals("Not entitled", error.reason)
        assertEquals(1, paizo.count(FakePaizo.TICKETS))
    }

    @Test
    fun `reports malformed tickets and links`() = runTest {
        for (malformed in listOf("""{"data":""}""", "{}", "<html>", """{"data":"t","error":7}""")) {
            paizo.on(FakePaizo.TICKETS, malformed)
            val error = assertThrows<PaizoError.UnexpectedResponse> { makeClient().signedDownloadURL(book) }
            assertEquals("Requesting the download ticket", error.operation, malformed)
        }
        paizo.installDownloads()
        for (malformed in listOf("""{"data":null}""", "{}", "<html>")) {
            paizo.on(link, malformed)
            val error = assertThrows<PaizoError.UnexpectedResponse> { makeClient().signedDownloadURL(book) }
            assertEquals("Requesting the download link", error.operation, malformed)
        }
    }

    @Test
    fun `a ticket can be a number`() = runTest {
        paizo.installDownloads()
        paizo.on(FakePaizo.TICKETS, """{"data":77}""")
        paizo.on("GET https://app.paizo.com/api/library/download/77", """{"data":"https://s3.example/other"}""")
        assertEquals("https://s3.example/other", makeClient().signedDownloadURL(book))
    }

    @Test
    fun `a file's status carries the update date and the current file`() = runTest {
        paizo.installFileStatus(
            mapOf("core" to "Tue Jul 21 2026 20:35:38 GMT+0000 (Coordinated Universal Time)", "map" to "")
        )
        val client = makeClient()
        val core = client.fetchFileStatus("core")
        assertEquals(Instant.parse("2026-07-21T20:35:38Z"), core.dateUpdated)
        assertEquals("book-v2.pdf", core.fileName)
        assertEquals("https://bucket.example/book-v2.pdf", core.filePath)
        assertNull(client.fetchFileStatus("map").dateUpdated)
        assertTrue("${FakePaizo.FILE_STATUS}core?token=${FakePaizo.TOKEN}" in paizo.requestLines)
    }

    @Test
    fun `an unknown edition is an error after one retry`() = runTest {
        paizo.installFileStatus(emptyMap())
        val error = assertThrows<HttpStatusError> { makeClient().fetchFileStatus("gone") }
        assertEquals(HttpStatusError("Checking gone for an update", 500), error)
        assertEquals(2, paizo.count("/customer/gone"))
    }

    @Test
    fun `an answer without a package is unexpected, and one with an empty package knows nothing`() = runTest {
        paizo.on(FakePaizo.FILE_STATUS, """{"data":{"x":1}}""")
        for (malformed in listOf("""{"data":{"x":1}}""", "{}", "<html>")) {
            paizo.on(FakePaizo.FILE_STATUS, malformed)
            val error = assertThrows<PaizoError.UnexpectedResponse> { makeClient().fetchFileStatus("odd") }
            assertEquals("Checking odd for an update", error.operation)
        }
        paizo.on(FakePaizo.FILE_STATUS, """{"data":{"DigitalPackage":{}}}""")
        assertEquals("", makeClient().fetchFileStatus("odd").fileName)
    }

    @Test
    fun `fetching statuses stops at the first failure and keeps what it learned`() = runTest {
        paizo.installFileStatus(listOf("a", "b", "d", "e").associateWith { "" })
        // d only ends when it is canceled, so c's failure, after its retry, lands while d is still running.
        paizo.on("${FakePaizo.FILE_STATUS}d") { awaitCancellation() }

        val learned = FileStatusFetcher(makeClient(), concurrentLookups = 2).fetch(listOf("a", "b", "c", "d", "e"))

        assertEquals(setOf("a", "b"), learned.map { it.packageID }.toSet())
        assertEquals(2, paizo.count("/customer/c?"))
        assertEquals(0, paizo.count("/customer/e?"))
        assertTrue(FileStatusFetcher(makeClient(), concurrentLookups = 2).fetch(emptyList()).isEmpty())
    }
}
