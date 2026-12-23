package io.github.scooper4711.scrollkeeper.screens

import io.github.scooper4711.scrollkeeper.library.store.AccountState
import io.github.scooper4711.scrollkeeper.library.store.LibraryState
import io.github.scooper4711.scrollkeeper.library.stored.UserDataFile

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
    val isDemo: Boolean = false
) {
    companion object {
        internal fun of(library: LibraryState): AccountsState =
            if (library.isDemo) AccountsState(status = "", isDemo = true) else of(library.account)

        private fun of(account: AccountState): AccountsState = when (account) {
            AccountState.SignedOut -> AccountsState()
            is AccountState.SignedIn -> AccountsState("Signed in as", account.email, isSignedIn = true)
        }
    }
}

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
