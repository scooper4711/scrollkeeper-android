package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.store.AccountState
import io.github.scooper4711.scrollkeeper.library.store.FormerFiles
import io.github.scooper4711.scrollkeeper.library.store.LibraryState
import io.github.scooper4711.scrollkeeper.library.stored.UserDataFile
import java.util.Locale

/** The account as the Accounts page shows it (`AccountSection`, `StoreAccount`). */
data class AccountsState(
    /** "Signed in as", or that nobody is. */
    val status: String = "Not signed in",
    /** The account's email address; empty while signed out. */
    val email: String = "",
    val isSignedIn: Boolean = false,
    /**
     * True in the demo library, whose account is made up. The page then offers no sign-in: the demo takes any
     * password, and a real one typed there would look accepted.
     */
    val isDemo: Boolean = false,
    /** "3 downloads (1.2 GB)", those an earlier account left on this device; empty for none. */
    val formerFiles: String = "",
    /** False while the library is being listed: until that ends nobody can say what the account lacks. */
    val canRemoveFormerFiles: Boolean = true,
    /** The same for all downloads on this device. */
    val downloads: String = "",
    /** The words of the button that removes the downloads with the library; empty when there are none. */
    val removesDownloads: String = ""
) {
    companion object {
        internal fun of(library: LibraryState): AccountsState =
            if (library.isDemo) {
                AccountsState(status = "", isDemo = true)
            } else {
                val all = library.downloaded
                of(library.account).copy(
                    formerFiles = formerFiles(library.former),
                    canRemoveFormerFiles = !library.sync.isRunning,
                    downloads = downloads(all.count, all.bytes),
                    removesDownloads = when (all.count) {
                        0 -> ""
                        1 -> "Remove Library and 1 Download"
                        else -> "Remove Library and ${all.count} Downloads"
                    }
                )
            }

        internal fun formerFiles(former: FormerFiles): String = downloads(former.count, former.bytes)

        private fun downloads(count: Int, bytes: Long): String = when (count) {
            0 -> ""
            1 -> "1 download (${fileSize(bytes)})"
            else -> "$count downloads (${fileSize(bytes)})"
        }

        private fun of(account: AccountState): AccountsState = when (account) {
            AccountState.SignedOut -> AccountsState()
            is AccountState.SignedIn -> AccountsState("Signed in as", account.email, isSignedIn = true)
        }
    }
}

/** "850 KB", "12.3 MB": in steps of a thousand, as Android's own settings count. */
internal fun fileSize(bytes: Long): String = when {
    bytes < MEGABYTE -> "${(bytes + KILOBYTE - 1) / KILOBYTE} KB"
    bytes < GIGABYTE -> "%.1f MB".format(Locale.getDefault(), bytes.toDouble() / MEGABYTE)
    else -> "%.1f GB".format(Locale.getDefault(), bytes.toDouble() / GIGABYTE)
}

private const val KILOBYTE = 1_000L
private const val MEGABYTE = 1_000_000L
private const val GIGABYTE = 1_000_000_000L

/** What the settings page says (`SettingsView`). */
data class SettingsState(
    /** When Paizo was last asked about updated files, or "Never". */
    val lastUpdateCheck: String = "Never"
) {
    companion object {
        internal fun of(library: LibraryState, formats: DayFormats) =
            SettingsState(library.lastUpdateCheck?.let(formats::dayAndTime) ?: "Never")
    }
}

/** Says that the user's tags, or chosen types and games, can't be read, and offers to start over. */
data class UnreadableNotice(val isShown: Boolean = false, val text: String = "") {
    companion object {
        internal fun of(library: LibraryState): UnreadableNotice {
            val files = UserDataFile.entries.filter(library.unreadableFiles::contains)
            if (!library.showsUnreadableNotice || files.isEmpty()) return UnreadableNotice()
            val names = files.joinToString(" and your saved ", transform = ::name)
            return UnreadableNotice(isShown = true, text = text(names))
        }

        private fun name(file: UserDataFile): String = when (file) {
            UserDataFile.Tags -> "tags"
            UserDataFile.Choices -> "types and games"
        }

        private fun text(names: String): String =
            "This version of Scrollkeeper can't read your saved $names. Nothing has been deleted, but you can't " +
                "change them for now.\n\n" +
                "First, check for an update to Scrollkeeper. A newer version may be able to read them.\n\n" +
                "Start Over begins again without them. The earlier ones stay in a file Scrollkeeper no longer " +
                "uses, so an update won't bring them back."
    }
}
