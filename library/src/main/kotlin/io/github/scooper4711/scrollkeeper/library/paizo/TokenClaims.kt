package io.github.scooper4711.scrollkeeper.library.paizo

import java.time.Instant
import java.util.Base64
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** Reads claims from a JSON Web Token without verifying it; the token is only passed on. */
internal object TokenClaims {
    private const val PARTS = 3
    private const val MILLIS = 1000

    /** True for text in the form of a token: anything else the store answers means that nobody is signed in. */
    fun isToken(text: String): Boolean = parts(text).size == PARTS && '<' !in text

    fun expiry(token: String): Instant? {
        val parts = parts(token)
        if (parts.size != PARTS) return null
        val claims = decoded(parts[1])?.let { WireJson.decode(JsonElement.serializer(), it) } as? JsonObject
        val seconds = (claims?.get("exp") as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull ?: return null
        return Instant.ofEpochMilli((seconds * MILLIS).toLong())
    }

    private fun parts(token: String): List<String> = token.split('.').filter(String::isNotEmpty)

    private fun decoded(part: String): String? = try {
        String(Base64.getDecoder().decode(part.replace('-', '+').replace('_', '/')), Charsets.UTF_8)
    } catch (_: IllegalArgumentException) {
        null
    }
}
