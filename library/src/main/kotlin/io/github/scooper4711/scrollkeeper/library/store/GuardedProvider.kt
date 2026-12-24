package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.FileStatus
import io.github.scooper4711.scrollkeeper.library.paizo.LibraryProvider
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoError
import io.github.scooper4711.scrollkeeper.library.paizo.RemoteFile
import io.github.scooper4711.scrollkeeper.library.paizo.SyncPageHandler

/**
 * The store's library, asked with the kept password only while Paizo hasn't refused it. After a refusal everything
 * that could send it ends at once with `PaizoError.KeptPasswordRefused`, without a request, whoever asks: a launch, a
 * job that Android started, or the user. A handful of launches or taps could otherwise lock the account at Paizo.
 * Only the sign-in form sends a password then, by `checkSignIn`, and what it keeps clears the refusal.
 *
 * The refusal is kept in the settings, as its time alone: the session's own memory of it ends with the process.
 */
internal class GuardedProvider(private val core: StoreCore) : LibraryProvider by core.environment.provider {
    private val provider = core.environment.provider

    /** Counts the accounts that came and went: a refusal that arrives late is the earlier one's. */
    private var accounts = 0

    override suspend fun fetchAll(pagesAtOnce: Int, onPage: SyncPageHandler) =
        guarded { provider.fetchAll(pagesAtOnce, onPage) }

    override suspend fun fetchNew(knownIDs: Set<String>, onPage: SyncPageHandler) =
        guarded { provider.fetchNew(knownIDs, onPage) }

    override suspend fun downloadURL(file: RemoteFile): String = guarded { provider.downloadURL(file) }

    override suspend fun fetchFileStatus(packageID: String): FileStatus =
        guarded { provider.fetchFileStatus(packageID) }

    /** Forgets the refusal: the account was accepted, has changed or is gone. */
    fun clearRefusal() {
        accounts += 1
        if (core.settings.signInRefused != null) core.changeSettings { it.copy(signInRefused = null) }
    }

    private suspend fun <Answer> guarded(ask: suspend () -> Answer): Answer {
        if (core.settings.signInRefused != null) throw PaizoError.KeptPasswordRefused()
        val account = accounts
        return try {
            ask()
        } catch (_: PaizoError.SignInRejected) {
            if (account == accounts) core.changeSettings { it.copy(signInRefused = core.environment.now()) }
            throw PaizoError.KeptPasswordRefused()
        }
    }
}
