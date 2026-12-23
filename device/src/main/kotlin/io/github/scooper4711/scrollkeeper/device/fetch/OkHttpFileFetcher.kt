package io.github.scooper4711.scrollkeeper.device.fetch

import io.github.scooper4711.scrollkeeper.library.downloads.ConnectionLost
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadFailure
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadLink
import io.github.scooper4711.scrollkeeper.library.downloads.FailureWords
import io.github.scooper4711.scrollkeeper.library.downloads.FileFetcher
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import okhttp3.Call
import okhttp3.ConnectionSpec
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * What the tests change about the fetcher: plain `http` to a server on this machine, and a shorter silence. It is
 * `internal`, so the app can't make one: the app's fetcher has the defaults, which allow only `https`.
 */
internal class FetchSettings(
    val allowsCleartext: Boolean = false,
    /** How long the server may say nothing before the connection counts as lost: the Apple app's 180 seconds. */
    val silenceSeconds: Long = 180,
    val blocking: CoroutineDispatcher = Dispatchers.IO
)

/** How many bytes the device can make room for in a folder. Only Android knows, so the app passes it in. */
fun interface StorageRoom {
    fun bytesIn(folder: File): Long
}

/**
 * `FileFetcher` on OkHttp, with a client of its own: no cookies, no cache, `https` only, and every request sent with
 * the app's `userAgent`. The file is written to the partial file it is given; a try that is cut off leaves its bytes
 * there, and the next asks the server for the rest only, as long as the server's file is still the same one.
 *
 * No message of the library is passed on, since it can hold the address, and nothing is logged.
 */
class OkHttpFileFetcher internal constructor(
    private val userAgent: String,
    private val room: StorageRoom,
    private val settings: FetchSettings
) : FileFetcher {
    /** The fetcher for the app. `userAgent` names the app and the suite, never a device, an account or a person. */
    constructor(userAgent: String, room: StorageRoom) : this(userAgent, room, FetchSettings())

    /** One file on its way: where it comes from, where it goes, and who hears how far it is. */
    private class Download(
        val link: DownloadLink,
        val url: HttpUrl,
        val partial: PartialFile,
        val onFraction: (Double) -> Unit
    )

    /** `StartOver`: the server won't send the rest of what is there, so the file is asked for from its first byte. */
    private enum class Result { Whole, StartOver }

    private val client = OkHttpClient.Builder()
        .connectTimeout(settings.silenceSeconds, TimeUnit.SECONDS)
        .readTimeout(settings.silenceSeconds, TimeUnit.SECONDS)
        // A redirect is followed only within `https`: OkHttp hands one that leaves it back as the answer.
        .followSslRedirects(false)
        .connectionSpecs(listOfNotNull(ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT.takeIf { allowsHttp }))
        .build()

    private val allowsHttp: Boolean
        get() = settings.allowsCleartext

    override suspend fun fetch(link: DownloadLink, partial: File, onFraction: (Double) -> Unit) {
        val download = Download(link, secureUrl(link), PartialFile(partial), onFraction)
        if (attempt(download) == Result.StartOver) {
            onDevice { download.partial.clear() }
            // Once: with nothing there, the next answer is the whole file or a refusal.
            attempt(download)
        }
        compareChecksum(download)
    }

    override fun discard(partial: File) = try {
        PartialFile(partial).clear()
    } catch (_: IOException) {
        // Nobody waits for this file any more. What stays is overwritten when the book is asked for again.
    }

    private fun secureUrl(link: DownloadLink): HttpUrl {
        val url = link.address.toHttpUrlOrNull()
        if (url == null || !(url.isHttps || allowsHttp)) throw DownloadFailure(Answer.NOT_SECURE)
        return url
    }

    /** One request. What the library throws becomes a lost connection, without its words. */
    private suspend fun attempt(download: Download): Result = try {
        val from = onDevice { download.partial.lengthToResume() }
        val call = client.newCall(request(download, from))
        stoppingWith(call) {
            runInterruptible(settings.blocking) { call.execute().use { receive(it, download, from) } }
        }
    } catch (error: IOException) {
        // A canceled call throws too, and that is no lost connection.
        currentCoroutineContext().ensureActive()
        throw error as? DownloadFailure ?: ConnectionLost()
    }

    private fun request(download: Download, from: Long): Request {
        // No compression: the lengths and the part asked for are those of the file itself.
        val request = Request.Builder().url(download.url)
            .header("User-Agent", userAgent)
            .header("Accept-Encoding", "identity")
        if (from > 0) request.header("Range", "bytes=$from-").header("If-Range", download.partial.tag)
        return request.build()
    }

    /** A blocked read doesn't notice an interrupt, so a canceled coroutine closes the call's connection as well. */
    private suspend fun <T> stoppingWith(call: Call, block: suspend () -> T): T = coroutineScope {
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            block()
        } finally {
            watcher.cancel()
        }
    }

    private fun receive(response: Response, download: Download, from: Long): Result = when (response.code) {
        Answer.OK -> {
            // The whole file: there was nothing to go on from, or the server's file is another one now.
            onDevice { download.partial.startOver(response.header("ETag").orEmpty()) }
            write(response, download, FilePart(0, response.body.contentLength()))
        }
        Answer.PARTIAL -> receivePart(response, download, from)
        Answer.RANGE_NOT_SATISFIABLE -> when {
            Answer.saysAllIsThere(response, from) -> Result.Whole
            from > 0 -> Result.StartOver
            else -> throw DownloadFailure(Answer.status(response.code, download.link.store))
        }
        else -> throw DownloadFailure(Answer.refusal(response, download.link.store))
    }

    /** The rest of the file is only added to what is there when it starts at the byte that was asked for. */
    private fun receivePart(response: Response, download: Download, from: Long): Result {
        val part = Answer.part(response)
        return when {
            // A part in answer to a request for the whole file.
            from == 0L -> throw DownloadFailure(Answer.WRONG_PART)
            part == null || part.start != from -> Result.StartOver
            else -> write(response, download, part)
        }
    }

    private fun write(response: Response, download: Download, part: FilePart): Result {
        val file = download.partial.file
        if (part.total > 0) refuseAFullDisk(file, part.total - part.start)
        var length = part.start
        onDevice { FileOutputStream(file, part.start > 0) }.use { output ->
            val input = response.body.byteStream()
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val count = input.read(buffer).takeIf { it >= 0 } ?: break
                onDevice { output.write(buffer, 0, count) }
                length += count
                if (part.total > 0) download.onFraction(length.toDouble() / part.total)
            }
            onDevice { output.fd.sync() }
        }
        return whole(download, length, part.total)
    }

    private fun whole(download: Download, length: Long, total: Long): Result {
        if (total < 0 || length == total) return Result.Whole
        if (length < total) throw ConnectionLost()
        onDevice { download.partial.clear() }
        throw DownloadFailure(Answer.TOO_LONG)
    }

    /** Says so before the first byte, instead of filling the device to its last one. */
    private fun refuseAFullDisk(file: File, needed: Long) {
        val folder = file.absoluteFile.parentFile ?: return
        if (room.bytesIn(folder) < needed) throw DownloadFailure(FailureWords.FULL_DISK)
    }

    /** Compares the file with the store's MD5 where it gives one. A file that differs is deleted. */
    private suspend fun compareChecksum(download: Download) {
        val expected = download.link.checksum.trim()
        if (expected.isEmpty()) return
        val actual = runInterruptible(settings.blocking) { onDevice { md5(download.partial.file) } }
        if (actual.equals(expected, ignoreCase = true)) return
        onDevice { download.partial.clear() }
        throw DownloadFailure(Answer.DAMAGED)
    }

    /** MD5 is what the stores publish. It finds a damaged file; nothing here relies on it against an attacker. */
    @Suppress("kotlin:S4790")
    private fun md5(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val count = input.read(buffer).takeIf { it >= 0 } ?: break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Reading and writing on the device. What fails here is no lost connection, and is said without the path. */
    private fun <T> onDevice(work: () -> T): T = try {
        work()
    } catch (error: IOException) {
        throw DownloadFailure(if (FailureWords.isFullDisk(error)) FailureWords.FULL_DISK else FailureWords.CANNOT_WRITE)
    }

    private companion object {
        const val BUFFER_BYTES = 64 * 1024
    }
}
