package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.store.AccountOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the sign-in form shows. The password is in here while it is typed, so `toString` leaves it out, and the app
 * must never keep this in a saved state.
 */
data class SignInState(
    val email: String = "",
    val password: String = "",
    /** True while Paizo checks the account. */
    val isWorking: Boolean = false,
    /** Why the last try failed; empty before a try and after one that worked. */
    val problem: String = ""
) {
    val canSubmit: Boolean
        get() = email.isNotBlank() && password.isNotEmpty() && !isWorking

    override fun toString(): String = "SignInState(isWorking=$isWorking)"
}

/**
 * The sign-in form (`AccountSignInForm`). It stays open with Paizo's reason when Paizo says no, and tells
 * `onSignedIn` when it says yes. Its functions are for the main thread, and `scope` is one that runs there.
 */
class SignInForm internal constructor(
    private val actions: AccountActions,
    private val scope: CoroutineScope,
    private val onSignedIn: () -> Unit
) {
    private val mutableState = MutableStateFlow(SignInState())
    val state: StateFlow<SignInState> = mutableState.asStateFlow()
    private var attempt: Job? = null

    /** Empties the form for a new sign-in, with the kept account's email address. */
    internal fun open(email: String) {
        attempt?.cancel()
        mutableState.value = SignInState(email = email)
    }

    fun typeEmail(text: String) = mutableState.update { it.copy(email = text) }

    fun typePassword(text: String) = mutableState.update { it.copy(password = text) }

    /** Asks Paizo, unless a field is empty or Paizo is being asked. */
    fun submit() {
        val typed = state.value
        if (!typed.canSubmit) return
        mutableState.update { it.copy(isWorking = true, problem = "") }
        attempt = scope.launch { finish(actions.signIn(typed.email.trim(), typed.password)) }
    }

    /** Ends a try that is under way and forgets what was typed. */
    internal fun close() = open("")

    private fun finish(outcome: AccountOutcome) = when (outcome) {
        AccountOutcome.Done -> {
            mutableState.value = SignInState()
            onSignedIn()
        }
        is AccountOutcome.Refused -> mutableState.update { it.copy(isWorking = false, problem = outcome.message) }
    }
}
