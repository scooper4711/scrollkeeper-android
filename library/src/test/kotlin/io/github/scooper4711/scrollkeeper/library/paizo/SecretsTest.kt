package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.Fixtures
import io.github.scooper4711.tabletopkit.accounts.InMemoryCredentialStore
import io.github.scooper4711.tabletopkit.http.HttpStatusError
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** No error, `toString` or output holds a token, a signed address, the email address or the password. */
class SecretsTest {
    private val paizo = FakePaizo()
    private val signedPath = "https://s3.example/com.paizo.downloads.raw/T.pdf?X-Amz-Signature=hush-hush"
    private val file = RemoteFile("Book", "T.pdf", signedPath, "1001")
    private val secrets = listOf(FakePaizo.TOKEN, "payload", FakePaizo.EMAIL, FakePaizo.PASSWORD, "hush-hush", "1001")

    private fun assertHidden(text: String) =
        secrets.forEach { assertTrue(it !in text) { "shows a secret of ${it.length} characters" } }

    private fun TestScope.makeProvider() =
        PaizoProvider(paizo, InMemoryCredentialStore(FakePaizo.ACCOUNT), virtualTiming())

    /** Every step fails in every way, with an answer that quotes the secrets back. */
    @Test
    fun `no failure shows a secret, in its message, its words for the user or its stack trace`() = runTest {
        val echo = """{"error":{"token":"${FakePaizo.TOKEN}"},"email":"${FakePaizo.EMAIL}","x":"hush-hush"""
        val refusal = """{"error":"Bad token ${FakePaizo.TOKEN}"}"""
        val steps = listOf(
            "GET https://store.paizo.com/login.php", FakePaizo.CHECK_LOGIN, "/customer/current.jwt",
            "https://app.paizo.com/customer-library", FakePaizo.TICKETS,
            "GET https://app.paizo.com/api/library/download/ticket-1", FakePaizo.FILE_STATUS
        )
        val failures = mutableListOf<Throwable>()
        for (step in steps) for ((text, status) in listOf(echo to 200, echo to 500, echo to 403, refusal to 200)) {
            paizo.installSignedInStore()
            paizo.installDownloads()
            paizo.on(step, text, status)
            val provider = makeProvider()
            val calls = listOf<suspend () -> Unit>(
                { provider.checkSignIn(FakePaizo.ACCOUNT) }, { provider.signIn(FakePaizo.ACCOUNT) },
                { provider.fetchNew(emptySet()) {} }, { provider.downloadURL(file) },
                { provider.fetchFileStatus("core") }
            )
            calls.forEach { call -> runCatching { call() }.exceptionOrNull()?.let { failures += it } }
        }
        assertTrue(failures.any { it is PaizoError.DownloadRefused })
        assertTrue(failures.any { it is PaizoError.SignInRejected })
        failures.forEach {
            assertHidden("$it ${it.message} ${FailureMessage.text(it)}")
            assertHidden(it.stackTraceToString())
        }
    }

    @Test
    fun `nothing prints itself with a secret`() = runTest {
        paizo.installSignedInStore()
        paizo.installDownloads()
        val provider = makeProvider()
        val page = SyncPage(listOf(Fixtures.entitlement("Book").copy(filePath = signedPath)), 1, 1, 1)
        assertEquals("SyncPage(1 entitlements, 1 of 1, page 1)", "$page")
        assertHidden("$page $file $provider ${paizo.requests} ${FlexibleString(FakePaizo.TOKEN)}")
        val session = PaizoSession(paizo, InMemoryCredentialStore(FakePaizo.ACCOUNT), timing = virtualTiming())
        session.customerToken()
        assertHidden("$session ${session.currentEndpoints()}")
    }

    @Test
    fun `nothing is written to the output`() = runTest {
        val output = ByteArrayOutputStream()
        val (out, err) = System.out to System.err
        PrintStream(output, true).let { System.setOut(it); System.setErr(it) }
        try {
            paizo.installSignedInStore()
            paizo.installDownloads()
            val provider = makeProvider()
            provider.signIn(FakePaizo.ACCOUNT)
            provider.downloadURL(file)
            assertThrows<HttpStatusError> { provider.fetchFileStatus("core") }
        } finally {
            System.setOut(out)
            System.setErr(err)
        }
        assertHidden(output.toString())
    }
}
