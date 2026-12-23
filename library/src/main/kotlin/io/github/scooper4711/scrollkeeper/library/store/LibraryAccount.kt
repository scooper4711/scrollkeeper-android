package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.checks.UpdateCheckLog
import io.github.scooper4711.scrollkeeper.library.paizo.FailureMessage
import io.github.scooper4711.scrollkeeper.library.rules.CatalogSnapshot
import io.github.scooper4711.tabletopkit.accounts.Credentials
import java.util.Locale
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** What the account's coming and going means for the store's other parts. */
internal class AccountWork(
    /** Stops everything that talks to Paizo and waits for it, so that no late page or cover lands afterwards. */
    val stop: suspend () -> Unit,
    /** Forgets what the other parts remember of the account's library. */
    val forget: () -> Unit,
    /** Starts a full sync. */
    val listLibrary: () -> Unit
)

/** The account the library is read with: taking the kept one up at launch, signing in and signing out. */
internal class LibraryAccount(
    private val core: StoreCore,
    private val gate: SignInGate,
    private val work: AccountWork
) {
    private val environment = core.environment

    /** Takes the stored account as signed in; it is checked when it is next used. */
    fun restore() {
        val stored = environment.credentials.load()?.takeIf { it.isComplete } ?: return
        core.show { it.copy(account = AccountState.SignedIn(stored.email)) }
    }

    /**
     * Checks the account with Paizo in a session of its own, keeps it, signs the working session in with it and
     * starts the first sync. An account with another email than the kept one replaces it: the old account's titles
     * go, as at signing out, and a full sync lists the new one's.
     *
     * When Paizo refuses the account, or it can't be kept, the answer says why and the account stays as it was,
     * signed in with the old password included. So it does when the caller is canceled before the account is kept;
     * from then on the rest is done whatever happens to the caller.
     */
    suspend fun signIn(account: Credentials): AccountOutcome {
        if (!account.isComplete) return AccountOutcome.Refused(INCOMPLETE)
        try {
            environment.provider.checkSignIn(account)
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            return AccountOutcome.Refused(FailureMessage.text(error))
        }
        currentCoroutineContext().ensureActive()
        return withContext(NonCancellable) { keep(account) }
    }

    /**
     * Forgets the account and what came from it: the kept password, the catalog, the metadata, the covers, the update
     * checks and the downloads asked for, so that nothing of the account stays on the device. The user's tags, chosen
     * types and games, and downloaded books are kept, so signing out and in again loses nothing the user made.
     *
     * When the kept password can't be removed, the answer says why and the account stays as it is.
     */
    suspend fun signOut(): AccountOutcome = withContext(NonCancellable) {
        try {
            environment.credentials.delete()
        } catch (error: Exception) {
            return@withContext AccountOutcome.Refused(FailureMessage.text(error))
        }
        core.show { it.copy(account = AccountState.SignedOut) }
        gate.clear()
        work.stop()
        // Signed in again while the old work stopped: a full sync replaces what the old account listed.
        if (core.current.isSignedIn) work.listLibrary() else forgetAccountData()
        AccountOutcome.Done
    }

    private suspend fun keep(account: Credentials): AccountOutcome {
        val replacesAnotherAccount = isAnotherAccount(account, environment.credentials.load())
        try {
            environment.credentials.save(account)
        } catch (error: Exception) {
            return AccountOutcome.Refused(FailureMessage.text(error))
        }
        core.show { it.copy(account = AccountState.SignedIn(account.email)) }
        gate.clear()
        if (replacesAnotherAccount) {
            work.stop()
            forgetAccountData()
        }
        signWorkingSessionIn(account)
        if (!core.isKnownToTheEnd) work.listLibrary()
        return AccountOutcome.Done
    }

    /**
     * The working session may still hold the old account's. Failing here is harmless: the sync signs in again with
     * the account just kept.
     */
    private suspend fun signWorkingSessionIn(account: Credentials) {
        try {
            environment.provider.signIn(account)
        } catch (_: Exception) {
            // The sync says what is wrong, if it still is.
        }
    }

    /** True when `new` has another email than `kept`, whatever its case and the spaces around it. */
    private fun isAnotherAccount(new: Credentials, kept: Credentials?): Boolean =
        kept != null && kept.isComplete && normalized(kept.email) != normalized(new.email)

    private fun normalized(email: String): String = email.trim().lowercase(Locale.ROOT)

    /** Forgets what the account listed, and what Paizo's session keeps of it. The next sync is a full one. */
    private suspend fun forgetAccountData() {
        environment.provider.forgetLibrary()
        forgetLibrary()
        // Only now: a sync that ran to its end while being stopped has marked itself complete.
        core.markKnownToTheEnd(false)
        core.saveSettings()
    }

    private fun forgetLibrary() {
        core.snapshot = CatalogSnapshot(tags = core.snapshot.tags, choices = core.snapshot.choices)
        core.checkLog = UpdateCheckLog()
        core.isLibraryUnknown = false
        work.forget()
        core.show { it.copy(sync = SyncProgress(), lastUpdateCheck = null) }
        core.covers.removeAll()
        core.removeAccountData()
        core.rebuildTitles()
    }

    private companion object {
        const val INCOMPLETE = "Enter both the email address and the password of your Paizo Library account."
    }
}
