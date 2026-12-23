package io.github.scooper4711.scrollkeeper.library.demo

import io.github.scooper4711.scrollkeeper.library.downloads.DownloadFailure
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadLink
import io.github.scooper4711.tabletopkit.http.FormField
import io.github.scooper4711.tabletopkit.http.HttpRequest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir

/** The demo's stand-in for Paizo, and its files. Partly ported from the Swift's `DemoModeTests` and `DemoFileTests`. */
@OptIn(ExperimentalCoroutinesApi::class)
class DemoHttpClientTest {
    @TempDir
    lateinit var temporary: File

    private val client = DemoHttpClient()

    @Test
    fun `a ticket leads to the requested file`() = runTest {
        val key = listOf(FormField("key", "rulebook.pdf"))
        val ticket = client.send(HttpRequest.postJson("https://app.paizo.com/api/library/download", key))
        assertEquals("""{"data":"rulebook.pdf"}""", ticket.text)

        val link = client.send(HttpRequest("https://app.paizo.com/api/library/download/rulebook.pdf?token=t"))

        assertEquals("""{"data":"https://files.demo.invalid/rulebook.pdf"}""", link.text)
    }

    @Test
    fun `the demo answers lookups, and what it doesn't know with not found`() = runTest {
        val lookup = "https://app.paizo.com/api/library/entitlement/customer/"
        assertContains(client.send(HttpRequest(lookup + "demo-DEMO1003E-0")).text, """"File":"rulebook.pdf"""")
        assertEquals("""{"data":{}}""", client.send(HttpRequest(lookup + "unknown")).text)

        val unknown = listOf(
            "https://store.paizo.com/nowhere", "https://covers.demo.invalid/DEMO7001E.jpg", "not an address at all"
        )
        for (address in unknown) assertEquals(404, client.send(HttpRequest(address)).statusCode, address)
        assertEquals(200, client.send(HttpRequest("https://store.paizo.com/library/")).statusCode)
        assertNull(DemoLibrary.product("NOT-IN-DEMO"))
        assertEquals("""{"data":{"site":{}}}""", client.send(HttpRequest("https://store.paizo.com/graphql")).text)
    }

    @Test
    fun `it keeps no session and has no way out`() {
        assertSame(client, client.freshSession())
        client.forgetSession()
    }

    @Test
    fun `the sample titles are made up and whole`() {
        assertEquals(24, DemoLibrary.records.size)
        val packages = DemoLibrary.records.map { it.jsonObject.getValue("DigitalPackageID").jsonPrimitive.content }
        assertEquals(24, packages.toSet().size)
        assertEquals(DemoLibrary.records.map { it.jsonObject }, packages.map(DemoLibrary::record))
        assertTrue("\"CustomerID\":\"100001\"" in DemoLibrary.records.first().toString())
    }

    @Test
    fun `a demo download takes its time and is a small PDF that says it is a sample`() = runTest {
        val partial = File(temporary, "Title/book.pdf.download")
        val fractions = mutableListOf<Double>()

        val link = DownloadLink("https://files.demo.invalid/book.epub", "Paizo")
        DemoFileFetcher(8.seconds).fetch(link, partial, fractions::add)

        assertEquals(8_000, currentTime)
        assertEquals(40, fractions.size)
        assertEquals(1.0, fractions.last())
        val text = partial.readText()
        assertTrue(text.startsWith("%PDF-1.4\n") && text.endsWith("%%EOF\n"))
        assertContains(text, "(Scrollkeeper demo file)")
        assertContains(text, "(A sample for trying the app, not a real book.)")
        val table = text.substringAfter("startxref\n").substringBefore('\n').toInt()
        assertTrue(text.substring(table).startsWith("xref\n0 6\n"))
        for (number in 1..5) {
            val offset = text.substring(table).lines()[number + 2].substringBefore(' ').toInt()
            assertTrue(text.substring(offset).startsWith("$number 0 obj\n"), "object $number")
        }
        assertTrue(partial.length() < 1_000)
    }

    @Test
    fun `the demo fetches nothing from anywhere else`() = runTest {
        val partial = File(temporary, "book.pdf.download")
        val fetcher = DemoFileFetcher()
        for (address in listOf("https://downloads.paizo.com/free.pdf", "https://files.demo.invalid.example/x.pdf")) {
            assertFailsWith<DownloadFailure> { fetcher.fetch(DownloadLink(address, "Paizo"), partial) {} }
        }
        assertFalse(partial.exists())
        partial.writeText("bytes")
        fetcher.discard(partial)
        assertFalse(partial.exists())
    }
}
