package io.github.scooper4711.scrollkeeper.library.downloads

import java.io.IOException

/**
 * The store or the file's server couldn't be reached, or stopped answering. The download is interrupted, not failed:
 * its bytes stay and a later try goes on with them. It keeps no cause, whose message could hold an address.
 */
class ConnectionLost : IOException("The connection was lost.")

/** A download ended for good. The message is for the user, and holds no address. */
class DownloadFailure(message: String) : IOException(message)

/** The words for failures that Java only describes with a path or a code. */
object FailureWords {
    const val FULL_DISK = "Downloading the file failed: there is not enough space on this device. " +
        "Free some space, then try again."

    const val CANNOT_WRITE = "Downloading the file failed: the file can't be written on this device."

    const val UNKNOWN = "Downloading the file failed."

    private const val CAUSES_READ = 8
    private val fullDiskMarks = listOf("ENOSPC", "No space left", "not enough space")

    fun notInLibrary(name: String): String = "Downloading failed: $name is no longer in your library."

    /** True when `error`, or what caused it, says that the disk is full. Java has no type for it, only the words. */
    fun isFullDisk(error: Throwable): Boolean = generateSequence(error) { it.cause }.take(CAUSES_READ)
        .any { cause -> fullDiskMarks.any { cause.message.orEmpty().contains(it, ignoreCase = true) } }
}
