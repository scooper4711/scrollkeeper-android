package io.github.scooper4711.scrollkeeper.device.fetch

import io.github.scooper4711.scrollkeeper.library.downloads.ConnectionLost
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadLink
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlin.system.measureTimeMillis
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer

/** A fetch that is canceled, and connections that are lost in other ways than a cut-off answer. */
class FetchInterruptionTest {
    private val folder: File = Files.createTempDirectory("fetch").toFile()
    private val partial = File(folder, "Core Rules PDF.pdf.download")
    private val server = MockWebServer().also { it.start() }
    private val settings = FetchSettings(allowsCleartext = true, silenceSeconds = 1)
    private val fetcher = OkHttpFileFetcher("SampleApp/1.0", { Long.MAX_VALUE }, settings)

    @AfterTest
    fun cleanUp() {
        server.close()
        folder.deleteRecursively()
    }

    private fun link(port: Int = server.port) = DownloadLink("http://localhost:$port/core.pdf?signature=abc", "Paizo")

    /** The first bytes at once, the rest so slowly that the test is over before it. */
    private fun trickling() = MockResponse.Builder().addHeader("ETag", "\"v1\"").body("x".repeat(BYTES))
        .throttleBody(FIRST_BYTES, WAIT_SECONDS, TimeUnit.SECONDS).build()

    @Test
    fun cancelingStopsAFetchAtOnceAndKeepsItsBytes() = runBlocking {
        server.enqueue(trickling())
        val fractions = mutableListOf<Double>()
        val fetch = async(Dispatchers.Default) { fetcher.fetch(link(), partial) { fractions += it } }
        while (fractions.isEmpty()) Thread.sleep(POLL_MILLIS)

        val stopping = measureTimeMillis { fetch.cancelAndJoin() }

        assertTrue(fetch.isCancelled)
        assertFailsWith<CancellationException> { fetch.await() }
        assertTrue(stopping < PROMPT_MILLIS, "canceling took $stopping ms")
        assertEquals(FIRST_BYTES, partial.length())
    }

    @Test
    fun aServerThatFallsSilentIsALostConnection() {
        server.enqueue(trickling())

        val lost = assertFailsWith<ConnectionLost> { runBlocking { fetcher.fetch(link(), partial) {} } }

        assertNull(lost.cause)
        assertEquals("The connection was lost.", lost.message)
        assertEquals(FIRST_BYTES, partial.length())
    }

    @Test
    fun aServerThatIsNotThereIsALostConnectionWithoutItsAddress() {
        val unused = ServerSocket(0).use { it.localPort }

        val lost = assertFailsWith<ConnectionLost> { runBlocking { fetcher.fetch(link(unused), partial) {} } }

        assertFalse("localhost" in lost.toString() + lost.message)
        assertFalse(partial.exists())
    }

    private companion object {
        const val BYTES = 4096
        const val FIRST_BYTES = 1024L
        const val WAIT_SECONDS = 30L
        const val POLL_MILLIS = 10L
        const val PROMPT_MILLIS = 5_000L
    }
}
