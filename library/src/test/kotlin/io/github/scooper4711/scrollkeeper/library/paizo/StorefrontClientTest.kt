package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo.Companion.answer
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo.Companion.edges
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo.Companion.productNode
import io.github.scooper4711.tabletopkit.http.HttpStatusError
import java.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class StorefrontClientTest {
    private val paizo = FakePaizo()
    private val client = StorefrontClient(paizo)
    private val home = "GET https://store.paizo.com/"

    @Test
    fun `fetches metadata for known products only`() = runTest {
        paizo.installStorefront(mapOf("PZO1E" to productNode("PZO1E", "Adventure One PDF")))
        val product = client.fetchMetadata(listOf("PZO1E", "PZOUNKNOWN")).single()
        assertEquals("PZO1E", product.sku)
        assertEquals("Adventure One PDF", product.name)
        assertEquals("An adventure for 3rd- through 5th-level characters.", product.summary)
        assertEquals("Pathfinder 2E", product.brand)
        assertEquals(listOf("Pathfinder", "Adventures"), product.categoryPath)
        assertEquals(64, product.pageCount)
        assertEquals("https://cdn.example/PZO1E.jpg", product.coverURL)
        assertEquals("https://store.paizo.com/pzo1e/", product.storeURL)
    }

    @Test
    fun `takes the author from the custom field or the summary`() = runTest {
        val novel = productNode("NOVEL", "Lord of Penance ePub") + mapOf(
            "customFields" to edges(
                mapOf("name" to "Author(s)", "value" to " Richard Lee Byers "),
                mapOf("name" to "Starting Level", "value" to "10-14"),
                mapOf("name" to "Release Date", "value" to "8/4/2011")
            )
        )
        val scenario = productNode("SCENARIO", "Scenario #6-06") + mapOf(
            "plainTextDescription" to "For 1st-4th level characters.\nWritten by Josh Foster\nScenario tags"
        )
        paizo.installStorefront(mapOf("NOVEL" to novel, "SCENARIO" to scenario))

        val metadata = client.fetchMetadata(listOf("NOVEL", "SCENARIO"))

        assertEquals(listOf("Richard Lee Byers", "Josh Foster"), metadata.map { it.author })
        assertEquals(listOf("10-14", ""), metadata.map { it.startingLevel })
        assertEquals(listOf(0, 64), metadata.map { it.pageCount })
        assertEquals(Instant.parse("2011-08-04T12:00:00Z"), metadata[0].releaseDate)
        assertNull(metadata[1].releaseDate)
    }

    @Test
    fun `a product with nothing but nulls is empty, and one of another shape is left out`() = runTest {
        val bare = listOf("name", "path", "brand", "defaultImage", "categories", "customFields").associateWith { null }
        val sparse = mapOf("brand" to mapOf("name" to null), "categories" to edges(mapOf("breadcrumbs" to null)))
        paizo.installStorefront(mapOf("BARE" to bare, "SPARSE" to sparse, "ODD" to mapOf("name" to listOf(1))))
        val metadata = client.fetchMetadata(listOf("BARE", "SPARSE", "ODD"))
        assertEquals(listOf("BARE", "SPARSE"), metadata.map { it.sku })
        assertTrue(metadata.all { it.isEmpty && it.categoryPath.isEmpty() })
    }

    @Test
    fun `keeps a long description whole, including the notice at its end`() = runTest {
        val notice = "Pathfinder Campaign Setting: Giants Revisited ${Char(0xA9)} 2012, Paizo Publishing, LLC"
        val description = "Bestiary pawn. ".repeat(600) + "\n15. COPYRIGHT NOTICE\n" + notice
        paizo.installStorefront(
            mapOf("LONG" to productNode("LONG", "Giants Revisited PDF") + ("plainTextDescription" to description))
        )
        assertEquals(description, client.fetchMetadata(listOf("LONG")).single().summary)
    }

    @Test
    fun `sends the anonymous token, loaded once, and the SKUs as variables`() = runTest {
        paizo.installStorefront(emptyMap())
        listOf("A", "B").map { async { client.fetchMetadata(listOf(it)) } }.awaitAll()
        client.fetchMetadata(listOf("C\"", "D"))

        val query = paizo.requests.last()
        assertEquals("Bearer anonymous-token", query.header("Authorization"))
        assertEquals("application/json", query.header("Content-Type"))
        assertTrue(FakePaizo.bodyOf(query).endsWith("""},"variables":{"s0":"C\"","s1":"D"}}""".drop(1)))
        assertEquals(1, paizo.requestLines.count { it == home })
    }

    @Test
    fun `refreshes the token once when it is rejected, however many were told so`() = runTest {
        paizo.installStorefront(emptyMap())
        var loads = 0
        paizo.on(home) { answer(it, "graphql_token\\\": \\\"token-${++loads}\\\"") }
        paizo.on(FakePaizo.GRAPHQL) {
            yield()
            val isNew = it.header("Authorization") == "Bearer token-2"
            answer(it, """{"data":{"site":{}}}""", status = if (isNew) 200 else 401)
        }
        List(2) { async { client.fetchMetadata(listOf("A")) } }.awaitAll().forEach { assertTrue(it.isEmpty()) }
        assertEquals(2, loads)
    }

    @Test
    fun `a token rejected twice is a failure`() = runTest {
        paizo.installStorefront(emptyMap())
        paizo.on(FakePaizo.GRAPHQL, "", status = 401)
        val error = assertThrows<HttpStatusError> { client.fetchMetadata(listOf("A")) }
        assertEquals(HttpStatusError("Loading product details", 401), error)
        assertEquals(2, paizo.count(FakePaizo.GRAPHQL))
    }

    @Test
    fun `reports failures`() = runTest {
        val closed = assertThrows<HttpStatusError> { client.fetchMetadata(listOf("A")) }
        assertEquals(HttpStatusError("Opening the Paizo store", 404), closed)
        paizo.on(home, "<html>no token here</html>")
        val tokenless = assertThrows<PaizoError.UnexpectedResponse> { client.fetchMetadata(listOf("A")) }
        assertEquals("Opening the Paizo store", tokenless.operation)
        paizo.installStorefront(emptyMap())
        for (answer in listOf("""{"errors":[{"message":"too complex"}]}""", """{"data":null}""", "<html>")) {
            paizo.on(FakePaizo.GRAPHQL, answer)
            val error = assertThrows<PaizoError.UnexpectedResponse> { client.fetchMetadata(listOf("A")) }
            assertEquals("Loading product details", error.operation)
        }
    }

    @Test
    fun `the query aliases one product per variable`() {
        val query = StorefrontClient.makeQuery(2)
        listOf(
            "query Products(\$s0: String!, \$s1: String!) { site { p0: product(sku: \$s0) { ...Details } ",
            "p1: product(sku: \$s1) { ...Details } } } fragment Details on Product { sku name path ",
            "url(width: 480)", "customFields(first: 30)", "plainTextDescription(characterLimit: 1000000)"
        ).forEach { assertTrue(it in query, it) }
        assertEquals(query.count { it == '{' }, query.count { it == '}' })
    }
}
