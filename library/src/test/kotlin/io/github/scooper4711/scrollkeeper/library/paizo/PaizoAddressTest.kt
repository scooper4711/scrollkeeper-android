package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.Fixtures
import io.github.scooper4711.tabletopkit.http.ConnectionError
import io.github.scooper4711.tabletopkit.http.HttpRequest
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** Addresses, their encoding, and the files asked for by them. */
class PaizoAddressTest {
    private val endpoints = PaizoEndpoints.standard

    @Test
    fun `an address holds its path and fields encoded`() {
        assertEquals("https://store.paizo.com/login.php", endpoints.storeURL("/login.php"))
        assertEquals(
            "https://app.paizo.com/api/a%20b%3Fc%23d%25/%C3%A9?token=a%2Bb%20c%26d&page=2",
            endpoints.appURL("/api/a b?c#d%/${Char(0xE9)}", "token" to "a+b c&d", "page" to "2")
        )
        val moved = endpoints.copy(app = "https://library.example:8443/old?q")
        assertEquals("https://library.example:8443/x", moved.appURL("/x"))
    }

    @Test
    fun `only a readable https address of Paizo's replaces the app's`() {
        listOf("", "const appUrl = \"http://app2.paizo.com\"", "const appUrl = \"https://not an address\"").forEach {
            assertEquals(endpoints, endpoints.applying(it), it)
        }
        val page = "const  appUrl=\"https://one.paizo.com\"; const appId = \"id1\"; " +
            "const appUrl = \"https://two.paizo.com\""
        assertEquals(endpoints.copy(app = "https://one.paizo.com", appID = "id1"), endpoints.applying(page))
        for (own in listOf("https://paizo.com", "https://Library.Paizo.com/path")) {
            assertEquals(own, endpoints.applying("const appUrl = \"$own\"").app)
        }
    }

    /** The customer's token goes into every address of the app's, so a page can't send it to somebody else. */
    @Test
    fun `an address outside Paizo's is never taken`() {
        val foreign = listOf(
            "https://library.example", "https://paizo.com.example", "https://notpaizo.com", "https://example/paizo.com",
            "https://app.paizo.com@library.example", "https://library.example#.paizo.com",
            "https://user@app.paizo.com", "https://app.paizo.com:8443", "https://library.example?.paizo.com",
            "https://library.example\\.paizo.com"
        )
        for (address in foreign) {
            assertEquals(endpoints.app, endpoints.applying("const appUrl = \"$address\"").app, address)
        }
    }

    @Test
    fun `decoding keeps a plus sign, and text that isn't encoded as it is`() {
        mapOf("a%2Cb+c%20d" to "a,b+c d", "%C3%A9" to "${Char(0xE9)}", "100%" to "100%", "%FF" to "%FF", "%zz" to "%zz")
            .forEach { (text, expected) -> assertEquals(expected, PercentEncoding.decode(text), text) }
    }

    @Test
    fun `a file knows its storage key`() {
        val new = RemoteFile("Book", "abc-Book%20One.pdf", "https://bucket.example/abc-Book%20One.pdf", "1001")
        assertEquals("abc-Book One.pdf", new.downloadKey)
        assertFalse(new.isLegacyStorage)
        val path = "https://s3.example/com.paizo.downloads.raw/PaizoPublishing%2CLLC/T/T.epub?X-Amz=1"
        val old = new.copy(filePath = path)
        assertEquals("PaizoPublishing,LLC/T/T.epub", old.downloadKey)
        assertTrue(old.isLegacyStorage)
    }

    @Test
    fun `a file takes its fields from the entitlement, and a built-in one is public`() {
        val entitlement = Fixtures.entitlement("Book")
        val file = RemoteFile(entitlement)
        assertEquals(RemoteFile("Book", "book.pdf", "https://bucket.example/book.pdf", "1001"), file)
        assertTrue(file.isAvailable)
        assertFalse(file.copy(filePath = "").isAvailable)
        assertTrue(RemoteFile(entitlement.copy(packageID = "builtin-PZO1")).isPublic)
    }

    @Test
    fun `the client refuses to post anywhere but to Paizo, before anything is sent`() = runTest {
        val client = PaizoHttp.client("0.1.0") { true }
        val error = assertThrows<ConnectionError> {
            client.send(HttpRequest.postForm("https://elsewhere.invalid/login", emptyList()))
        }
        assertEquals(ConnectionError.Code.BadUrl, error.code)
    }
}
