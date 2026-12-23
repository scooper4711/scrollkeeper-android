package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.tabletopkit.accounts.Credentials
import io.github.scooper4711.tabletopkit.accounts.InMemoryCredentialStore
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PaizoProviderTest {
    private val paizo = FakePaizo()

    @Test
    fun `a new password is checked in a session of its own, which leaves the working one as it is`() = runTest {
        val checking = FakePaizo().apply { installSignIn() }
        paizo.fresh = checking
        val provider = PaizoProvider(paizo, InMemoryCredentialStore(FakePaizo.ACCOUNT), virtualTiming())

        provider.checkSignIn(FakePaizo.ACCOUNT)
        assertThrows<PaizoError.SignInRejected> { provider.checkSignIn(Credentials(FakePaizo.EMAIL, "wrong")) }

        assertEquals(2, checking.count("action=check_login"))
        assertEquals(emptyList<String>(), paizo.requestLines)
        assertEquals(0, paizo.forgotten)
    }

    @Test
    fun `the provider asks Paizo for downloads and statuses, and forgets the account`() = runTest {
        val provider = PaizoProvider(paizo, InMemoryCredentialStore(FakePaizo.ACCOUNT), virtualTiming())
        paizo.installSignedInStore()
        paizo.installDownloads()
        paizo.installFileStatus(mapOf("core" to ""))
        provider.signIn(FakePaizo.ACCOUNT)
        val file = RemoteFile("Book", "book.pdf", "https://bucket.example/book.pdf", "1001")
        assertEquals(FakePaizo.SIGNED, provider.downloadURL(file))
        assertEquals("book-v2.pdf", provider.fetchFileStatus("core").fileName)
        assertEquals(5, provider.maximumConcurrentDownloads)
        assertEquals("Paizo", provider.source.label)
        provider.forgetLibrary()
        assertEquals(1, paizo.forgotten)
    }
}
