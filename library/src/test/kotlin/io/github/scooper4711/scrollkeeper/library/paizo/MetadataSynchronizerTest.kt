package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo.Companion.productNode
import io.github.scooper4711.tabletopkit.http.ConnectionError
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class MetadataSynchronizerTest {
    @TempDir
    lateinit var folder: File
    private val paizo = FakePaizo()
    private val covers by lazy { FileCoverStore(File(folder, "Covers")) }
    private val adventure = mapOf("PZO1E" to productNode("PZO1E", "Adventure One"))

    private suspend fun fetch(vararg requests: MetadataRequest) =
        MetadataSynchronizer(StorefrontClient(paizo), paizo, covers).fetch(requests.toList())

    @Test
    fun `returns metadata for every SKU and caches the covers`() = runTest {
        paizo.installStorefront(adventure)

        val metadata = fetch(
            MetadataRequest("PZO1E", fallbackImageURL = "https://cdn.example/sample.jpg"),
            MetadataRequest("PZOGONE"),
            MetadataRequest("PZOOLD", fallbackImageURL = "https://cdn.example/old-sample.jpg")
        )

        assertEquals(listOf("PZO1E", "PZOGONE", "PZOOLD"), metadata.map { it.sku })
        assertEquals("https://cdn.example/PZO1E.jpg", metadata[0].coverURL)
        assertTrue(metadata[1].isEmpty && metadata[2].isEmpty)
        assertEquals("https://cdn.example/old-sample.jpg", metadata[2].coverURL)
        assertEquals(setOf("PZO1E.jpg", "PZOOLD.jpg"), covers.storedFileNames())
        assertEquals("jpeg-bytes", covers.file("PZO1E").readText())
    }

    @Test
    fun `does not download a cover twice`() = runTest {
        paizo.installStorefront(adventure)
        repeat(2) { fetch(MetadataRequest("PZO1E")) }
        assertEquals(1, paizo.count("https://cdn.example/PZO1E.jpg"))
    }

    @Test
    fun `keeps the metadata when the cover cannot be fetched`() = runTest {
        paizo.installStorefront(adventure)
        val failures = listOf(
            suspend { FakePaizo.answer(paizo.requests.last(), "gone", 404) },
            suspend { FakePaizo.answer(paizo.requests.last(), "") },
            suspend { throw ConnectionError(ConnectionError.Code.TimedOut) }
        )
        for (failure in failures) {
            paizo.on("https://cdn.example/") { failure() }
            assertEquals("Adventure One", fetch(MetadataRequest("PZO1E")).single().name)
            assertFalse(covers.hasCover("PZO1E"))
        }
    }

    @Test
    fun `returns nothing when the storefront is unreachable or nothing is asked`() = runTest {
        assertTrue(fetch(MetadataRequest("PZO1E")).isEmpty())
        assertEquals(1, paizo.requests.size)
        assertTrue(fetch().isEmpty())
        assertEquals(1, paizo.requests.size)
    }

    @Test
    fun `covers have safe names, and all can be removed`() {
        covers.store(byteArrayOf(1), "A/B: C")
        assertEquals(setOf("A-B- C.jpg"), covers.storedFileNames())
        assertTrue(covers.hasCover("A/B: C"))
        covers.removeAll()
        assertTrue(covers.storedFileNames().isEmpty())
    }

    @Test
    fun `a cover that cannot be written is left out`() {
        val file = File(folder, "a file").apply { writeText("x") }
        val blocked = FileCoverStore(file)
        blocked.store(byteArrayOf(1), "PZO1E")
        assertFalse(blocked.hasCover("PZO1E"))
        assertTrue(blocked.storedFileNames().isEmpty())
        blocked.removeAll()
        assertTrue(file.exists())
    }
}
