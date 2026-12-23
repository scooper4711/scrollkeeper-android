package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.tabletopkit.accounts.CredentialStore
import io.github.scooper4711.tabletopkit.accounts.Credentials
import io.github.scooper4711.tabletopkit.http.FormField
import io.github.scooper4711.tabletopkit.http.HttpClient
import io.github.scooper4711.tabletopkit.http.HttpRequest
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The session's view of time, and where it runs. Tests give both a clock they control. */
class SessionTiming(
    val now: () -> Instant = Instant::now,
    val dispatcher: CoroutineDispatcher = Dispatchers.IO
)

/**
 * Signs in to the Paizo store and hands out customer tokens for the library app.
 *
 * A token is valid for fifteen minutes, and the store keeps handing out the same one, to every session of the
 * customer, until it has expired. A token can therefore arrive with little time left, and signing in again does not
 * produce a newer one.
 *
 * Its state is read and written only on `confined`, which runs one thing at a time. A sign-in and a renewal run in
 * the session's own scope, so a caller that is canceled doesn't take them from the others who wait for them.
 */
class PaizoSession(
    private val http: HttpClient,
    private val credentials: CredentialStore,
    private var endpoints: PaizoEndpoints = PaizoEndpoints.standard,
    private val timing: SessionTiming = SessionTiming()
) {
    private val confined = timing.dispatcher.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + confined)
    private var cachedToken = ""
    private var tokenExpiry = Instant.EPOCH
    private var pendingRenewal: Deferred<String>? = null

    /** Counts the sign-ins and forgets: a token asked for before one of them may be the old account's. */
    private var generation = 0

    /** The last sign-in: while it is under way token requests wait for it, so that they ask as the new customer. */
    private var lastSignIn: Job? = null

    /** The account Paizo refused last. It is not sent again until the user signs in. */
    private var refusedAccount: Credentials? = null

    suspend fun currentEndpoints(): PaizoEndpoints = withContext(confined) { endpoints }

    /**
     * Signs in with the given account, which may be another customer's than the last one. Throws
     * `PaizoError.SignInRejected` when Paizo refuses it.
     */
    suspend fun signIn(account: Credentials) = withContext(confined) {
        dropToken()
        val attempt = scope.async { signInToStore(account) }
        lastSignIn = attempt
        attempt.await()
    }

    /** Drops the token and Paizo's cookies, which name the customer, as when the account is removed. */
    suspend fun forget() = withContext(confined) {
        dropToken()
        http.forgetSession()
    }

    /** A token for the library app, reused until shortly before it expires. */
    suspend fun customerToken(): String = withContext(confined) {
        if (cachedToken.isNotEmpty() && remainingLife(tokenExpiry) > MINIMUM_USABLE_LIFE) {
            cachedToken
        } else {
            renewedCustomerToken(replacing = cachedToken)
        }
    }

    /**
     * A token to use instead of `replacing`, which Paizo rejected or which is about to expire. Callers that hold the
     * same stale token share one renewal.
     */
    suspend fun renewedCustomerToken(replacing: String): String = withContext(confined) {
        var token: String? = null
        while (token == null) {
            awaitSignIn()
            token = cachedToken.takeIf { it.isNotEmpty() && it != replacing } ?: awaitRenewal()
        }
        token
    }

    /** A sign-in can start while an earlier one is waited for, so this looks again after each. */
    private suspend fun awaitSignIn() {
        while (lastSignIn?.isActive == true) {
            lastSignIn?.join()
        }
    }

    /**
     * The token of the renewal under way, or of a new one. Null when somebody signed in or the account was forgotten
     * meanwhile: whatever the renewal brought, a token or an error, was the old account's, and the new one asks afresh.
     */
    private suspend fun awaitRenewal(): String? {
        val started = generation
        val renewal = pendingRenewal ?: startRenewal()
        return try {
            renewal.await().takeIf { generation == started }
        } catch (failure: Exception) {
            // Also thrown when it is this caller that was canceled: then the wait ends here.
            currentCoroutineContext().ensureActive()
            if (generation == started) throw failure
            null
        }
    }

    /** The renewal keeps its token itself, so it isn't lost when everyone who waited for it was canceled. */
    private fun startRenewal(): Deferred<String> {
        val started = generation
        val renewal = scope.async {
            try {
                fetchToken().also { if (generation == started) keep(it) }
            } finally {
                if (generation == started) pendingRenewal = null
            }
        }
        pendingRenewal = renewal
        return renewal
    }

    private fun keep(token: String) {
        cachedToken = token
        tokenExpiry = TokenClaims.expiry(token) ?: timing.now().plus(FALLBACK_LIFETIME)
    }

    /** Also cancels a renewal on its way, which could sign the old account in again by itself. */
    private fun dropToken() {
        generation += 1
        pendingRenewal?.cancel()
        pendingRenewal = null
        cachedToken = ""
        tokenExpiry = Instant.EPOCH
    }

    /**
     * Asks the store for a token. When the store hands out one that is about to expire, waits until it has, because
     * only then does the store issue the next one.
     */
    private suspend fun fetchToken(): String {
        val token = obtainToken()
        val remaining = TokenClaims.expiry(token)?.let(::remainingLife) ?: return token
        if (remaining > MINIMUM_USABLE_LIFE) return token
        delay(maxOf(remaining, Duration.ZERO).plus(AFTER_EXPIRY).toMillis())
        return obtainToken()
    }

    /** The store's current token, signing in first when the store session is not signed in. */
    private suspend fun obtainToken(): String {
        requestToken()?.let { return it }
        val account = credentials.load()?.takeIf { it.isComplete } ?: throw PaizoError.CredentialsMissing()
        if (account == refusedAccount) throw PaizoError.SignInRejected()
        signInToStore(account)
        return requestToken() ?: throw PaizoError.UnexpectedResponse("Requesting the customer token")
    }

    /** The token, or null when the store session is not signed in. */
    private suspend fun requestToken(): String? {
        val address = endpoints.storeURL("/customer/current.jwt", "app_client_id" to endpoints.appID)
        val response = http.send(HttpRequest(address))
        return response.text.trim().takeIf { response.isSuccess && TokenClaims.isToken(it) }
    }

    /** A refused sign-in is no HTTP error: Paizo leads back to its sign-in page instead of on to the account's. */
    private suspend fun signInToStore(account: Credentials) {
        http.send(HttpRequest(endpoints.storeURL("/login.php"))).validated("Opening Paizo's sign-in page")
        val fields = listOf(FormField("login_email", account.email), FormField("login_pass", account.password))
        val checkLogin = endpoints.storeURL("/login.php", "action" to "check_login")
        val response = http.send(HttpRequest.postForm(checkLogin, fields)).validated("Signing in")
        if ("account.php" !in response.finalURL.orEmpty().substringBefore('?').substringBefore('#')) {
            refusedAccount = account
            throw PaizoError.SignInRejected()
        }
        refusedAccount = null
        loadEndpoints()
    }

    /** The known ones stay when the page can't be loaded. */
    private suspend fun loadEndpoints() {
        val response = answerOrNull { http.send(HttpRequest(endpoints.storeURL("/library/"))) }
        if (response?.isSuccess == true) endpoints = endpoints.applying(response.text)
    }

    private fun remainingLife(expiry: Instant): Duration = Duration.between(timing.now(), expiry)

    internal companion object {
        /**
         * A token with less than this long to live is not used to start a request; a library page takes about fifteen
         * seconds to answer.
         */
        val MINIMUM_USABLE_LIFE: Duration = Duration.ofSeconds(45)

        /** Assumed life of a token whose expiry cannot be read. */
        val FALLBACK_LIFETIME: Duration = Duration.ofMinutes(10)

        /** How long after a token's expiry the store is asked for the next one. */
        private val AFTER_EXPIRY: Duration = Duration.ofSeconds(2)
    }
}
