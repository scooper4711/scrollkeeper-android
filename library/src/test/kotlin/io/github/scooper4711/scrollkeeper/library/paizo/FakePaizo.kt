package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.tabletopkit.accounts.Credentials
import io.github.scooper4711.tabletopkit.accounts.InMemoryCredentialStore
import io.github.scooper4711.tabletopkit.accounts.InMemoryRefusalMark
import io.github.scooper4711.tabletopkit.accounts.KeptPassword
import io.github.scooper4711.tabletopkit.http.HttpClient
import io.github.scooper4711.tabletopkit.http.HttpRequest
import io.github.scooper4711.tabletopkit.http.HttpResponse
import java.net.URLDecoder
import java.time.Instant
import java.util.Base64
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

val START: Instant = Instant.ofEpochSecond(1_800_000_000)

/** The test's virtual time as a date. */
@OptIn(ExperimentalCoroutinesApi::class)
val TestScope.now: Instant
    get() = START.plusMillis(testScheduler.currentTime)

/** The session runs, and reads the clock, in the test's virtual time. */
fun TestScope.virtualTiming() = SessionTiming(now = { now }, dispatcher = StandardTestDispatcher(testScheduler))

/** An account kept in memory, as the app keeps it. */
fun keptPassword(account: Credentials = FakePaizo.ACCOUNT) =
    KeptPassword(InMemoryCredentialStore(account), InMemoryRefusalMark())

/** Paizo's store and library app, made up: answers from handlers and records what was asked. No request leaves it. */
class FakePaizo : HttpClient {
    private val routes = mutableListOf<Pair<String, suspend (HttpRequest) -> HttpResponse>>()
    private val recorded = mutableListOf<HttpRequest>()

    /** What `freshSession` gives; the fake keeps no cookies, so it is itself unless a test sets another. */
    var fresh: FakePaizo = this
    var forgotten = 0
        private set

    val requests: List<HttpRequest>
        get() = synchronized(recorded) { recorded.toList() }

    /** Lines of the form `GET https://host/path?query`, in the order they were sent. */
    val requestLines: List<String>
        get() = requests.map(::line)

    /** Answers requests whose line holds `fragment`: the longest one wins, then the one registered last. */
    fun on(fragment: String, handler: suspend (HttpRequest) -> HttpResponse) {
        routes.add(0, fragment to handler)
    }

    fun on(fragment: String, text: String, status: Int = 200) = on(fragment) { answer(it, text, status) }

    fun count(fragment: String): Int = requestLines.count { fragment in it }

    override suspend fun send(request: HttpRequest): HttpResponse {
        synchronized(recorded) { recorded += request }
        val handler = routes.filter { it.first in line(request) }.maxByOrNull { it.first.length }?.second
        return handler?.invoke(request) ?: answer(request, "not found", 404)
    }

    override fun freshSession(): HttpClient = fresh

    override fun forgetSession() {
        forgotten += 1
    }

    /** A signed-in store session: token requests succeed straight away. */
    fun installSignedInStore() {
        installSignIn()
        on("GET https://store.paizo.com/customer/current.jwt", TOKEN)
    }

    /** Sign-in that accepts `ACCOUNT` and rejects everything else. */
    fun installSignIn() {
        on("GET https://store.paizo.com/login.php", "<form></form>")
        on(CHECK_LOGIN) { signedIn(formFields(it) == mapOf("login_email" to EMAIL, "login_pass" to PASSWORD)) }
        on("https://store.paizo.com/library/", "<script>const appUrl = \"https://app.paizo.com\";</script>")
    }

    /** Library pages of `pageSize` records each. */
    fun installLibrary(records: List<Map<String, Any?>>, pageSize: Int = 2) {
        val pages = records.chunked(pageSize)
        on("https://app.paizo.com/customer-library") { request ->
            val number = queryValue("page", request).toInt()
            answer(request, PaizoPages.libraryPageHTML(pages.getOrElse(number - 1) { emptyList() }, records.size))
        }
    }

    /** The two-step download API ending in a signed address. */
    fun installDownloads() {
        on(TICKETS, """{"data": "ticket-1"}""")
        on("GET https://app.paizo.com/api/library/download/ticket-1", """{"data": "$SIGNED"}""")
    }

    /** The lookup of one edition: package ids to Paizo's last-updated date, or to nothing for none. */
    fun installFileStatus(updated: Map<String, String>) {
        on(FILE_STATUS) { request ->
            val packageID = request.url.substringBefore('?').substringAfterLast('/')
            val date = updated[packageID] ?: return@on answer(request, """{"error":"unknown"}""", 500)
            val found = mapOf("File" to "book-v2.pdf", "Filepath" to "https://bucket.example/book-v2.pdf") +
                if (date.isEmpty()) emptyMap() else mapOf("DateLastUpdated" to date)
            answer(request, "${json(mapOf("data" to mapOf("DigitalPackage" to found)))}")
        }
    }

    /** The storefront home page and product query. `products` maps SKU to a product node. */
    fun installStorefront(products: Map<String, Map<String, Any?>>) {
        on("GET https://store.paizo.com/", """{"graphql_token":"anonymous-token"}""")
        on(GRAPHQL) { request ->
            val variables = Json.parseToJsonElement(bodyOf(request)).jsonObject.getValue("variables").jsonObject
            val site = variables.entries.associate { (name, sku) ->
                "p${name.drop(1)}" to products[sku.jsonPrimitive.content]
            }
            answer(request, "${json(mapOf("data" to mapOf("site" to site)))}")
        }
        on("https://cdn.example/", "jpeg-bytes")
    }

    companion object {
        const val TOKEN = "header.payload.signature"
        const val EMAIL = "gamer@example.com"
        const val PASSWORD = "p&ss word=1~"
        const val SIGNED = "https://s3.example/signed?X-Amz-Signature=hush-hush"
        const val CHECK_LOGIN = "POST https://store.paizo.com/login.php?action=check_login"
        const val TICKETS = "POST https://app.paizo.com/api/library/download"
        const val FILE_STATUS = "GET https://app.paizo.com/api/library/entitlement/customer/"
        const val GRAPHQL = "POST https://store.paizo.com/graphql"
        val ACCOUNT = Credentials(EMAIL, PASSWORD)

        /** A token in JSON Web Token form that expires at the given time. The same claims give the same token. */
        fun makeToken(expiry: Instant, label: String = "t"): String {
            val claims = """{"exp":${expiry.epochSecond},"label":"$label"}"""
            val payload = Base64.getUrlEncoder().withoutPadding().encodeToString(claims.toByteArray())
            return "header.$payload.signature"
        }

        fun answer(request: HttpRequest, text: String, status: Int = 200) =
            HttpResponse(text.toByteArray(), status, request.url)

        /** Where Paizo leads after a sign-in: on to the account, or back to the form. */
        fun signedIn(accepted: Boolean): HttpResponse {
            val landing = if (accepted) "/account.php?action=order_status" else "/login.php?from=account.php"
            return HttpResponse(ByteArray(0), finalURL = "https://store.paizo.com$landing")
        }

        fun line(request: HttpRequest): String = "${request.method.text} ${request.url}"

        fun bodyOf(request: HttpRequest): String = String(request.body ?: ByteArray(0))

        fun formFields(request: HttpRequest): Map<String, String> = bodyOf(request).split('&').associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }

        fun queryValue(name: String, request: HttpRequest): String =
            request.url.substringAfter('?').split('&').first { it.startsWith("$name=") }.substringAfter('=')

        fun edges(vararg nodes: Any?): Map<String, Any?> = mapOf("edges" to nodes.map { mapOf("node" to it) })

        fun productNode(sku: String, name: String): Map<String, Any?> = mapOf(
            "sku" to sku,
            "name" to name,
            "path" to "/${sku.lowercase()}/",
            "plainTextDescription" to " An adventure for 3rd- through 5th-level characters. ",
            "brand" to mapOf("name" to "Pathfinder 2E"),
            "defaultImage" to mapOf("url" to "https://cdn.example/$sku.jpg"),
            "categories" to edges(
                mapOf("breadcrumbs" to edges(mapOf("name" to "Pathfinder"), mapOf("name" to "Adventures")))
            ),
            "customFields" to edges(mapOf("name" to "Page Count", "value" to "64"))
        )
    }
}
