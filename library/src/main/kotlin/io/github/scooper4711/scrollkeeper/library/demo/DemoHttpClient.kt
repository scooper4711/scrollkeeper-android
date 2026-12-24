package io.github.scooper4711.scrollkeeper.library.demo

import io.github.scooper4711.tabletopkit.http.HttpClient
import io.github.scooper4711.tabletopkit.http.HttpMethod
import io.github.scooper4711.tabletopkit.http.HttpRequest
import io.github.scooper4711.tabletopkit.http.HttpResponse
import java.net.URI
import java.net.URISyntaxException
import java.time.Instant
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Stands in for Paizo's store and library in the demo: a made-up library and an instant sign-in, answered inside the
 * app. No request ever leaves it, so the demo works without a network and tells nobody that it runs.
 *
 * Unlike the Apple app's, it has no way out for the free titles and their covers: the demo has neither.
 */
class DemoHttpClient(private val now: () -> Instant = Instant::now) : HttpClient {
    override suspend fun send(request: HttpRequest): HttpResponse {
        val path = try {
            URI(request.url).path.orEmpty()
        } catch (_: URISyntaxException) {
            return HttpResponse(ByteArray(0), NOT_FOUND, request.url)
        }
        return answer(request, path)
    }

    /** The demo decides by the password alone, so a session of its own has nothing to keep apart. */
    override fun freshSession(): HttpClient = this

    override fun forgetSession() = Unit

    private fun answer(request: HttpRequest, path: String): HttpResponse = when {
        path == "/login.php" -> HttpResponse(ByteArray(0), finalURL = signInLanding(request, path))
        path == "/library/" -> HttpResponse(ByteArray(0), finalURL = request.url)
        else -> text(request, path)?.let { HttpResponse(it.toByteArray(), finalURL = request.url) }
            ?: HttpResponse(ByteArray(0), NOT_FOUND, request.url)
    }

    /** What the demo's store and library say at `path`; null where they have nothing. */
    private fun text(request: HttpRequest, path: String): String? = when {
        path == "/customer/current.jwt" -> makeToken()
        path == "/customer-library" -> libraryPage(queryValue("page", request))
        // The ticket is the file's name, the `key` that is asked for.
        path == "/api/library/download" -> data(JsonPrimitive(requested("key", request)))
        path.startsWith("/api/library/download/") -> data(JsonPrimitive(address(path)))
        path.startsWith(LOOKUP) -> data(DemoLibrary.record(lastPart(path)) ?: JsonObject(emptyMap()))
        path == "/graphql" -> products(request)
        path == "/" -> """{"graphql_token":"demo-storefront-token"}"""
        else -> null
    }

    /** Where Paizo's sign-in lands: the account page when it accepts, the sign-in page again when it refuses. */
    private fun signInLanding(request: HttpRequest, path: String): String {
        if (request.method != HttpMethod.Post) return request.url
        val isRefused = bodyOf(request).endsWith("login_pass=${DemoLibrary.REFUSED_PASSWORD}")
        return request.url.substringBefore(path) + if (isRefused) "/login.php" else "/account.php"
    }

    /** A token in the shape of Paizo's, valid for fifteen minutes from now. */
    private fun makeToken(): String {
        val claims = """{"exp":${now().epochSecond + TOKEN_SECONDS}}"""
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString(claims.toByteArray())
        return "demo.$payload.token"
    }

    /** The library page as the real site delivers it: data inside a script chunk. */
    private fun libraryPage(number: String): String {
        val properties = buildJsonObject {
            put("entitlements", if (number == "1") DemoLibrary.records else buildJsonArray { })
            put("count", JsonPrimitive(DemoLibrary.records.size))
        }
        val listing = buildJsonArray {
            add(JsonPrimitive("$"))
            add(JsonPrimitive("\$Lb"))
            add(JsonNull)
            add(properties)
        }
        val row = JsonPrimitive("4:$listing\n")
        return "<html><body><script>self.__next_f.push([1,$row])</script></body></html>"
    }

    private fun products(request: HttpRequest): String {
        val variables = body(request)["variables"] as? JsonObject ?: JsonObject(emptyMap())
        val site = buildJsonObject {
            for ((name, sku) in variables) {
                put("p" + name.drop(1), DemoLibrary.product(sku.jsonPrimitive.content) ?: JsonNull)
            }
        }
        return data(buildJsonObject { put("site", site) })
    }

    private fun address(path: String): String = "https://${DemoLibrary.FILES_HOST}/${lastPart(path)}"

    private fun requested(field: String, request: HttpRequest): String =
        (body(request)[field] as? JsonPrimitive)?.content.orEmpty()

    private fun body(request: HttpRequest): JsonObject = try {
        Json.parseToJsonElement(bodyOf(request)).jsonObject
    } catch (_: IllegalArgumentException) {
        JsonObject(emptyMap())
    }

    private fun bodyOf(request: HttpRequest): String = request.body?.decodeToString().orEmpty()

    private fun data(value: JsonElement): String = buildJsonObject { put("data", value) }.toString()

    private fun lastPart(path: String): String = path.substringAfterLast('/')

    private fun queryValue(name: String, request: HttpRequest): String =
        request.url.substringAfter('?', "").split('&').firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=') ?: "1"

    private companion object {
        const val NOT_FOUND = 404
        const val TOKEN_SECONDS = 900
        const val LOOKUP = "/api/library/entitlement/customer/"
    }
}
