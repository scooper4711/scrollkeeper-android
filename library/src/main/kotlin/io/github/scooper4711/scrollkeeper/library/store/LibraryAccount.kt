package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.checks.UpdateCheckLog
import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.rules.CatalogSnapshot
import io.github.scooper4711.scrollkeeper.library.stored.LibraryOwner
import io.github.scooper4711.tabletopkit.accounts.Credentials
import java.io.IOException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

/** What goes with the library when the user removes it from this device, each only when chosen. */
data class AlsoRemoved(
    /** The tags, and the types and games chosen for titles. */
    val userData: Boolean = false,
    /** Every downloaded file. */
    val books: Boolean = false
)

/** The account the library is read with: taking the kept one up at launch, signing in and signing out. */
internal class LibraryAccount(
    private val core: StoreCore,
    private val gate: SignInGate,
    private val work: AccountWork
) {
    private val environment = core.environment

    /** One coming or going of an account at a time. */
    private val turn = Mutex()

    /** Takes the stored account as signed in; it is checked when it is next used. */
    fun restore() {
        val stored = environment.credentials.load()?.takeIf { it.isComplete } ?: return
        core.show { it.copy(account = AccountState.SignedIn(stored.email)) }
    }

    /**
     * Finishes a change of account that the process's end cut short: another account is signed in than the one whose
     * list is stored. True when there was something to finish. Signed out, nothing is forgotten, and a Keystore that
     * doesn't answer looks like that.
     */
    suspend fun finishSwitch(): Boolean {
        val account = core.current.account as? AccountState.SignedIn ?: return false
        val owner = LibraryOwner.of(account.email)
        val listed = onDisk { core.accounts.owners()[core.source.key] }
        if (listed == owner) return false
        // A list that nobody is named for was this account's before there were names.
        if (listed == null) noteOwner(owner) else replaceLibrary(owner)
        return listed != null
    }

    /**
     * Checks the account with Paizo in a session of its own, keeps it and signs the working session in with it. The
     * account the stored list is of goes on with it. Any other one replaces it: that list goes, and what was
     * downloaded for it is noted. Then the library is listed in full, unless it was signed in and known already.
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
            return AccountOutcome.Refused(StoreWords.text(error, StoreWords.SIGN_IN))
        }
        currentCoroutineContext().ensureActive()
        return withContext(NonCancellable) { turn.withLock { keep(account) } }
    }

    /**
     * Removes the kept account and stops everything that asks Paizo for it. All that was fetched stays, and is shown,
     * until another account signs in: the list, the covers and the books, so signing out and in again costs nothing.
     *
     * When the kept password can't be removed, the answer says why and the account stays as it is.
     */
    suspend fun signOut(): AccountOutcome = withContext(NonCancellable) { turn.withLock { leave() } }

    /**
     * Removes the account, its list and its covers from this device, and what else the user chose by name. When some
     * of it can't be removed the answer says so, and the user can ask again: signed out, it is still there to ask.
     */
    suspend fun removeLibrary(also: AlsoRemoved): AccountOutcome =
        withContext(NonCancellable) { turn.withLock { leaveNothing(also) } }

    private suspend fun leaveNothing(also: AlsoRemoved): AccountOutcome {
        val left = leave()
        if (left is AccountOutcome.Refused) return left
        return try {
            onDisk { PartialSweep(environment, environment.devices.fetcher).sweepAll() }
            if (also.books) onDisk { environment.shelf.deleteAll() }
            forgetList()
            if (also.userData) core.removeUserData()
            onDisk { core.accounts.removeAll() }
            core.isListAnothers = false
            AccountOutcome.Done
        } catch (_: IOException) {
            core.refreshShelf()
            AccountOutcome.Refused(StoreWords.NOT_REMOVED)
        }
    }

    private suspend fun leave(): AccountOutcome {
        try {
            environment.credentials.delete()
        } catch (error: Exception) {
            return AccountOutcome.Refused(StoreWords.text(error, StoreWords.SIGN_OUT))
        }
        core.show { it.copy(account = AccountState.SignedOut) }
        gate.clear()
        work.stop()
        environment.provider.forgetLibrary()
        core.show { it.copy(sync = SyncProgress()) }
        return AccountOutcome.Done
    }

    private suspend fun keep(account: Credentials): AccountOutcome {
        val owner = LibraryOwner.of(account.email)
        val wasSignedIn = core.current.isSignedIn
        val replaces: Boolean
        try {
            replaces = preparesSwitch(owner)
            environment.credentials.save(account)
        } catch (error: Exception) {
            val otherwise = if (error is IOException) StoreWords.NOT_KEPT else StoreWords.SIGN_IN
            return AccountOutcome.Refused(StoreWords.text(error, otherwise))
        }
        core.show { it.copy(account = AccountState.SignedIn(account.email)) }
        gate.clear()
        if (replaces) {
            work.stop()
            replaceLibrary(owner)
        }
        signWorkingSessionIn(account)
        if (!wasSignedIn || !core.isKnownToTheEnd) work.listLibrary()
        return AccountOutcome.Done
    }

    /**
     * True when the stored list isn't `owner`'s. Then it is on the disk, before the new account is, whose list it is
     * and what was downloaded for it: a start after the process ended in between can finish the job. A list that
     * nobody is named for, with nobody signed in, is taken for nobody's rather than for the new account's.
     */
    private suspend fun preparesSwitch(owner: String): Boolean {
        val kept = environment.credentials.load()?.takeIf { it.isComplete }
        val listed = core.snapshot.entitlements
        return onDisk {
            val named = core.accounts.owners()[core.source.key]
            val present = named ?: kept?.let { LibraryOwner.of(it.email) } ?: LibraryOwner.NOBODY
            if (present == owner) return@onDisk false
            noteDownloads(present, listed)
            if (named == null) core.accounts.setOwner(core.source, present)
            true
        }
    }

    /** Not the files of another store's titles, nor of the free ones, which are in every library. */
    private fun noteDownloads(owner: String, titles: List<Entitlement>) {
        val (own, foreign) = titles.partition { it.source == core.source }
        val left = (foreign + environment.builtInTitles.map { it.entitlement }).map { it.packageID }.toSet()
        val listed = own.map { it.packageID }.toSet()
        val records = core.repository.loadDownloads()
        val books = environment.booksDirectory
        core.accounts.noteFormerDownloads(
            core.source, owner, records.filesBelow(books) { it in listed },
            others = records.filesBelow(books) { it !in listed && it !in left }
        )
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

    /**
     * Forgets what the old account listed, and what Paizo's session keeps of it. The list is nobody's until nothing
     * of it is on the disk, and then the new `owner`'s. When something can't be removed, the next start tries again,
     * and meanwhile no account can take the list for its own. While the old mark can't be changed, nothing is listed:
     * the new account's titles would be stored under the old one's name.
     */
    private suspend fun replaceLibrary(owner: String) {
        val isNobodys = noteOwner(LibraryOwner.NOBODY)
        core.isListAnothers = !isNobodys
        try {
            forgetList()
        } catch (_: IOException) {
            return
        }
        if (noteOwner(owner)) core.isListAnothers = false
    }

    /** Throws when the list can't be removed from the disk; it is forgotten all the same. */
    private suspend fun forgetList() {
        environment.provider.forgetLibrary()
        core.snapshot = CatalogSnapshot(tags = core.snapshot.tags, choices = core.snapshot.choices)
        core.checkLog = UpdateCheckLog()
        core.isLibraryUnknown = false
        work.forget()
        core.show { it.copy(sync = SyncProgress(), lastUpdateCheck = null) }
        core.covers.removeAll()
        core.rebuildTitles()
        // Only now: a sync that ran to its end while being stopped has marked itself complete.
        core.markKnownToTheEnd(false)
        core.saveSettings()
        core.removeAccountData()
    }

    /** False when it can't be written: the mark that is there stays, and the next start sees to it. */
    private suspend fun noteOwner(owner: String): Boolean = try {
        onDisk { core.accounts.setOwner(core.source, owner) }
        true
    } catch (_: IOException) {
        false
    }

    private suspend fun <Result> onDisk(work: () -> Result): Result = withContext(environment.dispatcher) { work() }

    private companion object {
        const val INCOMPLETE = "Enter both the email address and the password of your Paizo Library account."
    }
}
