package io.github.scooper4711.scrollkeeper.library.paizo

import java.time.Instant
import java.util.Base64
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TokenClaimsTest {
    private fun token(claims: String): String =
        "header.${Base64.getUrlEncoder().withoutPadding().encodeToString(claims.toByteArray())}.signature"

    @Test
    fun `reads the expiry claim`() {
        val expiry = Instant.ofEpochSecond(1_800_000_900)
        assertEquals(expiry, TokenClaims.expiry(FakePaizo.makeToken(expiry)))
        assertEquals(expiry.plusMillis(500), TokenClaims.expiry(token("""{"exp":1800000900.5}""")))
    }

    @Test
    fun `a token whose expiry cannot be read has none`() {
        listOf(
            "header.payload.signature", "header.!!!.signature", "not a token", "", token("[1]"), token("{}"),
            token("""{"exp":"soon"}"""), token("""{"exp":"1800000900"}"""), token("""{"exp":null}"""),
            token("""{"exp":{}}""")
        ).forEach { assertNull(TokenClaims.expiry(it), it) }
    }

    @Test
    fun `a token has three parts and no markup`() {
        assertTrue(TokenClaims.isToken(FakePaizo.TOKEN))
        listOf("", "a.b", "a..b", "a.b.c.d", "<p>a.b.c</p>").forEach { assertFalse(TokenClaims.isToken(it), it) }
    }
}
