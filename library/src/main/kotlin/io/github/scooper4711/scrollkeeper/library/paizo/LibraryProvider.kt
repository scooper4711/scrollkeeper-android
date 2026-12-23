package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.models.FileStatus
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.tabletopkit.accounts.CredentialStore
import io.github.scooper4711.tabletopkit.accounts.Credentials
import io.github.scooper4711.tabletopkit.accounts.InMemoryCredentialStore
import io.github.scooper4711.tabletopkit.http.HttpClient

/**
 * What the app needs from one store's library: signing in, listing it and downloading from it. Adding a store means
 * adding a provider.
 */
interface LibraryProvider : FileStatusLookup {
    val source: LibrarySource

    /** At most this many of the source's downloads run at once, within the app's overall limit. */
    val maximumConcurrentDownloads: Int

    /**
     * Checks the account with the source in a session of its own, so that a session already signed in can't pass it
     * (Update Password). The working session stays as it is, whatever the answer. Throws when the source refuses the
     * account.
     */
    suspend fun checkSignIn(account: Credentials)

    /** Signs the working session in with an account `checkSignIn` accepted and the app now keeps. */
    suspend fun signIn(account: Credentials)

    /** Lists the whole library, asking for at most `pagesAtOnce` pages at a time where the source allows it. */
    suspend fun fetchAll(pagesAtOnce: Int, onPage: SyncPageHandler)

    /** Lists only what is new since `knownIDs` were fetched. */
    suspend fun fetchNew(knownIDs: Set<String>, onPage: SyncPageHandler)

    /** An address the file can be downloaded from without further authentication: never to be logged or stored. */
    suspend fun downloadURL(file: RemoteFile): String

    /** Deletes what the source keeps of the library beside the catalog, as when its account is removed. */
    suspend fun forgetLibrary()
}

/** A store was asked for something but this version can't talk to it. `store` is its name, as its label gives it. */
data class SourceUnavailableError(val operation: String, val store: String) :
    Exception("$operation failed: this version of Scrollkeeper can't reach $store.")

/** The paizo.com library: `PaizoSession`, `CatalogSynchronizer` and `LibraryCatalogClient`. */
class PaizoProvider(
    /** The provider's own: forgetting the account drops all its cookies. */
    private val http: HttpClient,
    credentials: CredentialStore,
    private val timing: SessionTiming = SessionTiming()
) : LibraryProvider {
    private val session = PaizoSession(http, credentials, timing = timing)
    private val catalog = LibraryCatalogClient(http, session)

    override val source = LibrarySource.Paizo

    override val maximumConcurrentDownloads = MAXIMUM_CONCURRENT_DOWNLOADS

    /**
     * Signs in through a session of its own, with no cookies: Paizo might take the working session's cookies for a
     * sign-in whatever password was sent.
     */
    override suspend fun checkSignIn(account: Credentials) =
        PaizoSession(http.freshSession(), InMemoryCredentialStore(), session.currentEndpoints(), timing)
            .signIn(account)

    override suspend fun signIn(account: Credentials) = session.signIn(account)

    /** Forgets the session's token and cookies, so that the next account signed in gets a library of its own. */
    override suspend fun forgetLibrary() = session.forget()

    override suspend fun fetchAll(pagesAtOnce: Int, onPage: SyncPageHandler) =
        CatalogSynchronizer(catalog, pagesAtOnce).fetchAll(onPage)

    override suspend fun fetchNew(knownIDs: Set<String>, onPage: SyncPageHandler) =
        CatalogSynchronizer(catalog).fetchNew(knownIDs, onPage)

    override suspend fun downloadURL(file: RemoteFile): String = catalog.signedDownloadURL(file)

    override suspend fun fetchFileStatus(packageID: String): FileStatus = catalog.fetchFileStatus(packageID)

    private companion object {
        const val MAXIMUM_CONCURRENT_DOWNLOADS = 5
    }
}
