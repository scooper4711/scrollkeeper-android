package io.github.scooper4711.scrollkeeper.library.paizo

/**
 * Failures talking to Paizo, beside the kit's `HttpStatusError` and `ConnectionError`. Each names the operation that
 * failed and why, in words for the user, and none holds an address, a token or anything of the account.
 */
sealed class PaizoError(message: String) : Exception(message) {
    class CredentialsMissing :
        PaizoError("Signing in failed: no Paizo account is set up. Add your account in Settings.")

    class SignInRejected : PaizoError("Signing in failed: Paizo did not accept the email and password.")

    /** The kept account was refused, now or earlier: the user has to sign in again. */
    class KeptPasswordRefused : PaizoError(
        "Signing in failed: Paizo did not accept the email and password. Update your password under Accounts."
    )

    data class UnexpectedResponse(val operation: String) :
        PaizoError("$operation failed: Paizo's answer was not in the expected form.")

    class TokenExpired :
        PaizoError("Loading the library failed: the Paizo session expired and could not be renewed.")

    data class DownloadRefused(val reason: String) : PaizoError("Requesting the download failed: $reason")

    data class FileUnavailable(val name: String) :
        PaizoError("Downloading failed: Paizo has no file attached to $name.")
}
