package io.github.scooper4711.scrollkeeper.library.downloads

/**
 * Where a file can be fetched from right now, without signing in. Whoever has the address has the file, so it lives
 * only as long as one try: it is never stored, logged or shown, and it is in no message and not in `toString`.
 */
class DownloadLink(
    /** For the fetcher alone. */
    val address: String,
    /** The store's name, for the words of a refusal. */
    val store: String,
    /** The file's MD5 in hexadecimal where the store gives one; empty for Paizo, which doesn't. */
    val checksum: String = ""
) {
    /** `text` without the address, in case a library put it into an error's message. */
    fun hiddenIn(text: String): String = if (address.isEmpty()) text else text.replace(address, HIDDEN)

    override fun toString(): String = "DownloadLink($store)"

    private companion object {
        const val HIDDEN = "(the download link)"
    }
}
