package io.github.scooper4711.scrollkeeper.device.fetch

import io.github.scooper4711.scrollkeeper.library.downloads.ConnectionLost
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadFailure
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadLink
import io.github.scooper4711.scrollkeeper.library.downloads.FailureWords
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect

/** The fetcher against a server on this machine, over plain `http`, which only a test can allow. */
class OkHttpFileFetcherTest {
    private val folder: File = Files.createTempDirectory("fetch").toFile()
    private val titleFolder = File(folder, "Core Rules")
    private val partial = File(titleFolder, "Core Rules PDF.pdf.download")
    private val tagFile = File(titleFolder, ".Core Rules PDF.pdf.download.etag")
    private val server = MockWebServer().also { it.start() }
    private val room = StorageRoom { ROOM }
    private val fetcher = OkHttpFileFetcher(AGENT, room, FetchSettings(allowsCleartext = true, silenceSeconds = 2))
    private val fractions = mutableListOf<Double>()

    @AfterTest
    fun cleanUp() {
        server.close()
        folder.deleteRecursively()
    }

    private fun link(checksum: String = "") =
        DownloadLink(server.url("/files/core.pdf?signature=abc").toString(), "Paizo", checksum)

    private fun fetch(link: DownloadLink = link()) = runBlocking { fetcher.fetch(link, partial) { fractions += it } }

    private fun whole(tag: String = TAG) = MockResponse.Builder().addHeader("ETag", tag).body(PDF).build()

    private fun rest(range: String, body: String) =
        MockResponse.Builder().code(206).addHeader("Content-Range", range).body(body).build()

    private fun have(bytes: String, tag: String = TAG) {
        titleFolder.mkdirs()
        partial.writeText(bytes)
        if (tag.isNotEmpty()) tagFile.writeText(tag)
    }

    private fun failure(link: DownloadLink = link()): String {
        val error = assertFailsWith<DownloadFailure> { fetch(link) }
        assertFalse("signature" in error.toString(), "the link is in the message")
        return error.message.orEmpty()
    }

    @Test
    fun fetchesTheWholeFileAsTheAppAndWithoutCookies() {
        server.enqueue(whole())

        fetch()

        assertEquals(PDF, partial.readText())
        assertEquals(TAG, tagFile.readText())
        assertEquals(1.0, fractions.last())
        val request = server.takeRequest()
        assertEquals(AGENT, request.headers["User-Agent"])
        assertEquals("identity", request.headers["Accept-Encoding"])
        assertNull(request.headers["Range"])
        assertNull(request.headers["Cookie"])
    }

    @Test
    fun aFileThatWasCutOffGoesOnFromItsBytes() {
        val cut = MockResponse.Builder().addHeader("ETag", TAG).body("%PDF-").setHeader("Content-Length", "9")
            .onResponseEnd(SocketEffect.ShutdownConnection).build()
        server.enqueue(cut)
        server.enqueue(rest("bytes 5-8/9", "fake"))

        val lost = assertFailsWith<ConnectionLost> { fetch() }
        assertNull(lost.cause)
        assertEquals("%PDF-", partial.readText())
        fetch()

        assertEquals(PDF, partial.readText())
        server.takeRequest()
        val second = server.takeRequest()
        assertEquals("bytes=5-", second.headers["Range"])
        assertEquals(TAG, second.headers["If-Range"])
        assertEquals(1.0, fractions.last())
    }

    @Test
    fun aFileThatChangedOnTheServerStartsOver() {
        have("old..")
        server.enqueue(whole(tag = "\"v2\""))

        fetch()

        assertEquals(PDF, partial.readText())
        assertEquals("\"v2\"", tagFile.readText())
    }

    @Test
    fun aPartThatStartsElsewhereThanAskedForStartsOver() {
        have("%PDF-")
        server.enqueue(rest("bytes 0-8/9", PDF))
        server.enqueue(whole())

        fetch()

        assertEquals(PDF, partial.readText())
        assertEquals("bytes=5-", server.takeRequest().headers["Range"])
        assertNull(server.takeRequest().headers["Range"])
    }

    @Test
    fun aPartInAnswerToARequestForTheWholeFileIsRefused() {
        have("%PDF-")
        server.enqueue(rest("bytes", "fake"))
        server.enqueue(rest("bytes 5-8/9", "fake"))

        assertEquals(Answer.WRONG_PART, failure())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun aRangeTheServerCannotSatisfyStartsOverOnce() {
        have("%PDF-fake and more")
        server.enqueue(MockResponse.Builder().code(416).build())
        server.enqueue(whole())
        fetch()
        assertEquals(PDF, partial.readText())

        have("%PDF-fake and more")
        server.enqueue(MockResponse.Builder().code(416).build())
        server.enqueue(MockResponse.Builder().code(416).build())
        assertEquals("Downloading the file failed: Paizo answered with status 416.", failure())
        assertEquals(4, server.requestCount)
    }

    @Test
    fun aFileThatIsAllThereIsNotFetchedAgain() {
        have(PDF)
        server.enqueue(MockResponse.Builder().code(416).addHeader("Content-Range", "bytes */9").build())

        fetch()

        assertEquals(PDF, partial.readText())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun bytesWithoutATagStartFromZero() {
        have("%PDF-", tag = "")
        server.enqueue(MockResponse.Builder().addHeader("ETag", "W/\"weak\"").body(PDF).build())

        fetch()

        assertEquals(PDF, partial.readText())
        assertNull(server.takeRequest().headers["Range"])
        // A weak tag can't be used to ask for a part, so it isn't kept.
        assertFalse(tagFile.exists())
    }

    @Test
    fun aRefusalIsSaidInTheAppleAppsWordsAndKeepsTheBytes() {
        have("%PDF-")
        server.enqueue(MockResponse.Builder().code(403).body("denied").build())
        server.enqueue(MockResponse.Builder().code(401).build())

        assertEquals("Downloading the file failed: Paizo answered with status 403.", failure())
        assertEquals("Downloading the file failed: Paizo answered with status 401.", failure())
        assertEquals("%PDF-", partial.readText())
    }

    @Test
    fun plainHttpIsRefusedBeforeAnythingIsSent() {
        val appsFetcher = OkHttpFileFetcher(AGENT, room)
        val refused = assertFailsWith<DownloadFailure> { runBlocking { appsFetcher.fetch(link(), partial) {} } }
        assertEquals(Answer.NOT_SECURE, refused.message)
        assertEquals(Answer.NOT_SECURE, failure(DownloadLink("not an address", "Paizo")))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aRedirectThatChangesBetweenHttpAndHttpsIsNotFollowed() {
        val elsewhere = server.url("/elsewhere").newBuilder().scheme("https").build()
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", elsewhere.toString()).build())

        assertEquals("Downloading the file failed: Paizo answered with status 302.", failure())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aRedirectThatStaysWithinItsSchemeIsFollowedWithTheSameRequest() {
        have("%PDF-")
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/elsewhere").build())
        server.enqueue(rest("bytes 5-8/9", "fake"))

        fetch()

        assertEquals(PDF, partial.readText())
        server.takeRequest()
        assertEquals("bytes=5-", server.takeRequest().headers["Range"])
    }

    @Test
    fun theStoresChecksumIsCompared() {
        val md5 = MessageDigest.getInstance("MD5").digest(PDF.toByteArray()).joinToString("") { "%02X".format(it) }
        server.enqueue(whole())
        fetch(link(checksum = md5))
        assertEquals(PDF, partial.readText())

        server.enqueue(whole())
        assertEquals(Answer.DAMAGED, failure(link(checksum = "00")))
        assertFalse(partial.exists())
        assertFalse(tagFile.exists())
    }

    @Test
    fun aPartOfAnotherLengthThanTheFileIsNotTakenForTheFile() {
        have("%PDF-")
        server.enqueue(rest("bytes 5-8/20", "fake"))
        assertFailsWith<ConnectionLost> { fetch() }
        assertEquals(PDF, partial.readText())

        have("%PDF-")
        server.enqueue(rest("bytes 5-8/7", "fake"))
        assertEquals(Answer.TOO_LONG, failure())
        assertFalse(partial.exists())
    }

    @Test
    fun aFileThatWouldNotFitIsRefusedBeforeItsFirstByte() {
        server.enqueue(MockResponse.Builder().body(PDF).setHeader("Content-Length", "${ROOM + 1}").build())
        assertEquals(FailureWords.FULL_DISK, failure())
        assertEquals(0, partial.length())

        // What is there already needs no room.
        have("%PDF-")
        server.enqueue(rest("bytes 5-${ROOM + 4}/${ROOM + 5}", "fake"))
        assertFailsWith<ConnectionLost> { fetch() }
        assertEquals(PDF, partial.readText())
    }

    @Test
    fun aFileThatCannotBeWrittenIsNoLostConnection() {
        titleFolder.writeText("a file where the folder should be")
        server.enqueue(whole())

        assertEquals(FailureWords.CANNOT_WRITE, failure())
    }

    @Test
    fun discardDeletesTheBytesAndTheirTag() {
        have("%PDF-")

        fetcher.discard(partial)
        fetcher.discard(partial)

        assertEquals(emptyList(), titleFolder.list().orEmpty().toList())
    }

    private companion object {
        const val AGENT = "Scrollkeeper/0 (Tableside Toolkit; +https://www.tablesidetoolkit.com)"
        const val PDF = "%PDF-fake"
        const val TAG = "\"v1\""
        const val ROOM = 1_000_000L
    }
}
