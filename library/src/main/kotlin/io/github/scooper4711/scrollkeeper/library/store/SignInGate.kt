package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.paizo.PaizoError

/**
 * Keeps a password that Paizo refused from being sent again by work nobody asked for. Android can start the app's
 * process for a download with no user there, and the session's own memory of the refusal is gone by then, so the time
 * of the refusal is kept in the settings.
 *
 * The user may try once more, by opening the app or by asking for something in it. Signing in anew, or signing out,
 * clears the refusal.
 */
internal class SignInGate(private val core: StoreCore) {
    /**
     * What `ask` gives. Work that runs without the user ends with `PaizoError.SignInRejected` at once, without
     * asking Paizo, while the kept account is one Paizo refused. An answer shows that Paizo takes the account.
     */
    suspend fun <Answer> asking(by: AskedBy, ask: suspend () -> Answer): Answer {
        if (by == AskedBy.Background && core.settings.signInRefused != null) throw PaizoError.SignInRejected()
        val answer = try {
            ask()
        } catch (refusal: PaizoError.SignInRejected) {
            core.changeSettings { it.copy(signInRefused = core.environment.now()) }
            throw refusal
        }
        clear()
        return answer
    }

    /** Forgets the refusal: the account was accepted, has changed or is gone. */
    fun clear() {
        if (core.settings.signInRefused != null) core.changeSettings { it.copy(signInRefused = null) }
    }
}
