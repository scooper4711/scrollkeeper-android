package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.tabletopkit.http.ClientTimeouts
import io.github.scooper4711.tabletopkit.http.HttpClient
import io.github.scooper4711.tabletopkit.http.HttpResponse
import io.github.scooper4711.tabletopkit.http.OkHttpHttpClient
import io.github.scooper4711.tabletopkit.http.suiteUserAgent
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.Duration
import kotlinx.coroutines.CancellationException

/** The HTTP client Paizo's store and library app are talked to with. */
object PaizoHttp {
    /** The only hosts a password or a token is posted to. */
    private val bodyHosts = setOf("store.paizo.com", "app.paizo.com")

    /**
     * A library page takes about fifteen seconds to begin its answer and can take far longer, so three minutes of
     * silence are allowed. The limit on the whole call must be longer still, or it would cut off a slow page.
     */
    private val timeouts = ClientTimeouts(silence = Duration.ofMinutes(3), call = Duration.ofMinutes(15))

    /**
     * A client for one `PaizoProvider` alone: forgetting the account drops every cookie the client has. `isOnline`
     * says whether the system has a network.
     */
    fun client(appVersion: String, isOnline: () -> Boolean): HttpClient =
        OkHttpHttpClient(suiteUserAgent("ScrollkeeperAndroid", appVersion), bodyHosts, timeouts, isOnline)
}

private val SUCCESS = 200 until 300

internal val HttpResponse.isSuccess: Boolean
    get() = statusCode in SUCCESS

/** What `ask` gives, or null when it fails. A canceled coroutine stays canceled. */
internal suspend fun <Answer> answerOrNull(ask: suspend () -> Answer): Answer? = try {
    ask()
} catch (failure: Exception) {
    if (failure is CancellationException) throw failure
    null
}

/** Percent-encoding as addresses have it, where a plus sign is a plus sign. */
internal object PercentEncoding {
    private val unreadable = Char(0xFFFD)

    fun encode(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    /** `text` decoded, or as it is when it isn't percent-encoded UTF-8. */
    fun decode(text: String): String {
        val decoded = try {
            URLDecoder.decode(text.replace("+", "%2B"), "UTF-8")
        } catch (_: IllegalArgumentException) {
            return text
        }
        return if (unreadable in decoded) text else decoded
    }
}
