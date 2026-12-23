package io.github.scooper4711.scrollkeeper.device.fetch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response

/** What an answer says, read from answers made by hand: a test has no `https` server to get them from. */
class AnswerTest {
    private fun answer(code: Int, from: String = SECURE, vararg headers: Pair<String, String>) =
        Response.Builder().request(Request.Builder().url(from).build()).protocol(Protocol.HTTP_1_1)
            .code(code).message("made by hand")
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()

    private fun part(range: String) = Answer.part(answer(206, headers = arrayOf("Content-Range" to range)))

    @Test
    fun aRedirectFromHttpsToHttpIsRefusedInItsOwnWords() {
        val insecure = answer(302, headers = arrayOf("Location" to "http://files.example/core.pdf"))
        assertEquals(Answer.SENT_ON_INSECURELY, Answer.refusal(insecure, "Paizo"))
    }

    @Test
    fun otherAnswersWithoutAFileAreSaidWithTheirStatus() {
        val status = "Downloading the file failed: Paizo answered with status 302."
        val secure = answer(302, headers = arrayOf("Location" to "https://cdn.example/core.pdf"))
        val fromHttp = answer(302, "http://files.example/a", "Location" to "http://files.example/b")
        val nowhere = answer(302)
        val notARedirect = answer(403, headers = arrayOf("Location" to "http://files.example/core.pdf"))
        assertEquals(status, Answer.refusal(secure, "Paizo"))
        assertEquals(status, Answer.refusal(fromHttp, "Paizo"))
        assertEquals(status, Answer.refusal(nowhere, "Paizo"))
        assertEquals(Answer.status(403, "Paizo"), Answer.refusal(notARedirect, "Paizo"))
        assertEquals("Downloading the file failed: Paizo answered with status 403.", Answer.status(403, "Paizo"))
    }

    @Test
    fun aPartSaysWhereItStartsAndHowLongTheFileIs() {
        assertEquals(FilePart(5, 9), part("bytes 5-8/9"))
        assertEquals(FilePart(5, -1), part(" bytes 5-8/* "))
        assertNull(part("bytes */9"))
        assertNull(part("items 5-8/9"))
        assertNull(part("bytes 99999999999999999999-8/9"))
        assertNull(Answer.part(answer(206)))
    }

    @Test
    fun onlyAnAnswerThatNamesTheSameLengthSaysAllIsThere() {
        val nine = answer(416, headers = arrayOf("Content-Range" to "bytes */9"))
        assertTrue(Answer.saysAllIsThere(nine, 9))
        assertFalse(Answer.saysAllIsThere(nine, 5))
        assertFalse(Answer.saysAllIsThere(answer(416), 9))
        assertFalse(Answer.saysAllIsThere(answer(416, headers = arrayOf("Content-Range" to "bytes */0")), 0))
    }

    private companion object {
        const val SECURE = "https://files.example/core.pdf"
    }
}
