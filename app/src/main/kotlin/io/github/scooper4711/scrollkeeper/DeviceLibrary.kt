package io.github.scooper4711.scrollkeeper

import android.content.Context
import io.github.scooper4711.scrollkeeper.device.fetch.OkHttpFileFetcher
import io.github.scooper4711.scrollkeeper.device.job.DownloadWork
import io.github.scooper4711.scrollkeeper.device.system.DeviceNetwork
import io.github.scooper4711.scrollkeeper.device.system.DeviceRoom
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoHttp
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoProvider
import io.github.scooper4711.scrollkeeper.library.store.BuiltInTitles
import io.github.scooper4711.scrollkeeper.library.store.DemoSetup
import io.github.scooper4711.scrollkeeper.library.store.DownloadDevices
import io.github.scooper4711.scrollkeeper.library.store.LibraryEnvironment
import io.github.scooper4711.scrollkeeper.library.store.LibrarySession
import io.github.scooper4711.tabletopkit.accounts.AccountPurpose
import io.github.scooper4711.tabletopkit.accounts.CredentialStore
import io.github.scooper4711.tabletopkit.accounts.KeptPassword
import io.github.scooper4711.tabletopkit.accounts.RefusalFile
import io.github.scooper4711.tabletopkit.accounts.android.DeviceCredentials
import io.github.scooper4711.tabletopkit.http.suiteUserAgent
import java.io.File

/** Makes the library on this device: its folders, the account, Paizo over the network and the download job. */
internal class DeviceLibrary(private val context: Context) {
    private val folders = AppFolders(context.filesDir)
    private val network = DeviceNetwork(context)
    private val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    fun session() = LibrarySession(environment(), DemoSetup(folders.demo))

    private fun environment(): LibraryEnvironment {
        val password = password()
        return LibraryEnvironment(
            http = paizo(),
            // A client of its own: forgetting the account drops all its cookies.
            provider = PaizoProvider(paizo(), password),
            password = password,
            devices = DownloadDevices(fetcher(), network, DownloadWork(context)),
            dataDirectory = folders.library,
            booksDirectory = folders.books,
            builtInTitles = BuiltInTitles.all
        )
    }

    private fun paizo() = PaizoHttp.client(version) { network.isConnected }

    private fun fetcher() = OkHttpFileFetcher(suiteUserAgent("ScrollkeeperAndroid", version), DeviceRoom(context))

    /** One for the process: it counts what is sent. The mark is an empty file, beside the account. */
    private fun password() =
        KeptPassword(account(), RefusalFile(File(context.noBackupFilesDir, "paizo-account.refused")))

    /**
     * The account, sealed in the folder that is never backed up. None of the three names may ever change: an account
     * that is kept could then not be read any more.
     */
    private fun account(): CredentialStore = DeviceCredentials.store(
        File(context.noBackupFilesDir, "paizo-account.sealed"),
        "scrollkeeper.paizo-account",
        AccountPurpose("io.github.scooper4711.scrollkeeper: Paizo Library account", "the Paizo Library password")
    )
}
