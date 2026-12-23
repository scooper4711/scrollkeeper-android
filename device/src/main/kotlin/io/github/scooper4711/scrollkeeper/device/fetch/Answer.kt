package io.github.scooper4711.scrollkeeper.device.fetch

import okhttp3.Response

/** The part of a file that an answer brings: from which byte on, and how long the whole file is, or -1. */
internal data class FilePart(val start: Long, val total: Long)

/** Reads what a server's answer says about the file, and words its refusals. No message holds an address. */
internal object Answer {
    const val OK = 200
    const val PARTIAL = 206
    const val RANGE_NOT_SATISFIABLE = 416

    const val NOT_SECURE = "Downloading the file failed: the store's link is not a secure address."
    const val SENT_ON_INSECURELY = "Downloading the file failed: the store sent the download on to an address " +
        "that is not secure."
    const val WRONG_PART = "Downloading the file failed: the server sent a part of the file that wasn't asked for."
    const val TOO_LONG = "Downloading the file failed: more arrived than the file is long. Try again."
    const val DAMAGED = "Downloading the file failed: the file that arrived is damaged. Try again."

    private val contentRange = Regex("""bytes (\d+)-\d+/(\d+|\*)""")
    private val unsatisfiedRange = Regex("""bytes \*/(\d+)""")

    /** The part a 206 answer brings, or null when its header doesn't say. */
    fun part(response: Response): FilePart? {
        val match = contentRange.matchEntire(response.header("Content-Range").orEmpty().trim()) ?: return null
        val (start, total) = match.destructured
        val startByte = start.toLongOrNull() ?: return null
        return FilePart(startByte, total.toLongOrNull() ?: -1)
    }

    /** True when a 416 answer says that the file is exactly as long as what is there: nothing is missing. */
    fun saysAllIsThere(response: Response, length: Long): Boolean {
        val match = unsatisfiedRange.matchEntire(response.header("Content-Range").orEmpty().trim())
        return length > 0 && match?.groupValues?.get(1)?.toLongOrNull() == length
    }

    /** Why an answer that brings no file ends the download, in words for the user. */
    fun refusal(response: Response, store: String): String {
        val sentTo = response.header("Location")?.let { response.request.url.resolve(it) }
        val isSentOnInsecurely = response.isRedirect && response.request.isHttps && sentTo?.isHttps == false
        return if (isSentOnInsecurely) SENT_ON_INSECURELY else status(response.code, store)
    }

    /** The Apple app's words for a status that is no success. */
    fun status(code: Int, store: String): String = "Downloading the file failed: $store answered with status $code."
}
