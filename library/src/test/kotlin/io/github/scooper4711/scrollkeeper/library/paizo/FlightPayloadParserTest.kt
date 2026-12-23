package io.github.scooper4711.scrollkeeper.library.paizo

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class FlightPayloadParserTest {
    private val parser = FlightPayloadParser()
    private val die = String(Character.toChars(0x1F3B2))

    @Test
    fun `parses entitlements across chunks`() {
        val records = listOf(
            PaizoPages.record("a", "Book One PDF"),
            PaizoPages.record("b", "Book Two PDF", sku = "PZO2000E", file = "two.zip")
        )
        val page = parser.parsePage(PaizoPages.libraryPageHTML(records, count = 120))

        assertEquals(120, page.totalCount)
        assertFalse(page.tokenExpired)
        assertEquals(listOf("a", "b"), page.entitlements.map { it.packageID })
        assertEquals("PZO2000E", page.entitlements[1].resolvedSKU)
        assertEquals("zip", page.entitlements[1].fileExtension)
        assertNotNull(page.entitlements[0].dateGranted)
    }

    @Test
    fun `parses a page delivered as one very large chunk`() {
        // Paizo sometimes sends the whole listing as a single chunk of several hundred kilobytes.
        val summary = "A long description with \"quotes\" and back\\slashes. ".repeat(40)
        val records = (1..400).map { PaizoPages.record("p$it", "Book $it $summary") }
        val html = PaizoPages.chunk("${json(PaizoPages.row(mapOf("entitlements" to records, "count" to 400)))}")
        assertTrue(html.length > 500_000)

        val page = parser.parsePage(html)

        assertEquals(400, page.entitlements.size)
        assertTrue(page.entitlements[399].displayName.endsWith("back\\slashes. "))
    }

    @Test
    fun `joins an escape sequence split across chunks`() {
        val record = mapOf("DigitalPackageID" to "a", "PackageDisplayName" to "Dice $die Tower")
        // The die is written as a surrogate pair, and the chunk boundary falls between its halves.
        val literal = "${json(PaizoPages.row(mapOf("entitlements" to listOf(record), "count" to 1)))}"
        val (before, after) = literal.split(die)
        val escape = "\\" + "u"
        val html = PaizoPages.chunk("$before${escape}d83c\"") + "\n" + PaizoPages.chunk("\"${escape}dfb2$after")

        assertEquals("Dice $die Tower", parser.parsePage(html).entitlements.single().displayName)
    }

    @Test
    fun `an unterminated chunk is ignored`() {
        assertThrows<PayloadError> {
            parser.parsePage("<script>self.__next_f.push([1,\"4:[\\\"entitlements\\\"")
        }
        assertThrows<PayloadError> { parser.parsePage("<script>self.__next_f.push([1,\"4:\\") }
    }

    @Test
    fun `reports an expired token`() {
        val html = PaizoPages.libraryPageHTML(emptyList(), count = 0, tokenExpired = true)
        assertTrue(parser.parsePage(html).tokenExpired)
    }

    @Test
    fun `skips malformed records and keeps the page`() {
        val records = listOf(
            mapOf("PackageDisplayName" to "No identifier"),
            "not a record",
            mapOf("DigitalPackageID" to "odd", "PackageDisplayName" to listOf("a list")),
            PaizoPages.record("ok", "Fine")
        )
        val page = parser.parsePage(PaizoPages.libraryPageHTML(records, count = 2))
        assertEquals(listOf("ok"), page.entitlements.map { it.packageID })
    }

    @Test
    fun `a page without a count or a token's state counts its entries`() {
        val row = PaizoPages.row(mapOf("entitlements" to listOf(PaizoPages.record("a", "Book"))))
        val page = parser.parsePage(PaizoPages.chunk("${json(row)}"))
        assertEquals(1, page.totalCount)
        assertFalse(page.tokenExpired)
    }

    @Test
    fun `rows that only look like the listing are passed over`() {
        val lookalikes = listOf(
            "\"entitlements\" without a colon", "2:[\"entitlements\"", "3:{\"entitlements\":[]}",
            "4:[\"entitlements\"]", "5:[]\"entitlements\"", "6:[{\"entitlements\":7}]"
        )
        val listing = PaizoPages.row(mapOf("entitlements" to listOf(PaizoPages.record("a", "Book"))))
        val html = PaizoPages.chunk("${json(lookalikes.joinToString("\n") + "\n" + listing)}")
        assertEquals(listOf("a"), parser.parsePage(html).entitlements.map { it.packageID })
    }

    @Test
    fun `fails when the page has no listing, in words that hold nothing of the page`() {
        val error = assertThrows<PayloadError> {
            parser.parsePage("<html><body>Please sign in</body></html>")
        }
        assertEquals(
            "Reading the library page failed: Paizo's page did not contain a list of titles.", error.message
        )
        val broken = PaizoPages.chunk("\"4:[{\\\"entitlements\\\":[\\\"token-secret\\\"\\x]\"")
        assertFalse("token-secret" in assertThrows<PayloadError> { parser.parsePage(broken) }.stackTraceToString())
    }
}
