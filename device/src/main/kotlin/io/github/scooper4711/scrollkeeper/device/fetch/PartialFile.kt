package io.github.scooper4711.scrollkeeper.device.fetch

import java.io.File
import java.nio.file.Files

/**
 * A download as far as it has arrived, with the server's tag for the file beside it. The tag is what lets a later try
 * ask for the rest only: the server sends the rest when its file still has that tag, and the whole file when not.
 *
 * The tag's file is hidden, so that the shelf never takes it for a book.
 */
internal class PartialFile(val file: File) {
    private val tagFile: File = file.resolveSibling(".${file.name}.etag")

    /** The tag of the bytes that are there; empty when nothing says which file they are of. */
    val tag: String
        get() = if (tagFile.isFile) tagFile.readText().trim() else ""

    /** How many bytes a try goes on from. Bytes without a tag can't be trusted, and are deleted. */
    fun lengthToResume(): Long {
        if (tag.isNotEmpty()) return file.length()
        clear()
        return 0
    }

    /** The file starts from its first byte. A tag is kept only when the server may be asked for a part with it. */
    fun startOver(tag: String) {
        clear()
        file.absoluteFile.parentFile?.mkdirs()
        if (tag.startsWith('"') && tag.length <= LONGEST_TAG) tagFile.writeText(tag)
    }

    /** Throws when one can't be deleted. The tag goes first: bytes that stay without it are never gone on from. */
    fun clear() {
        Files.deleteIfExists(tagFile.toPath())
        Files.deleteIfExists(file.toPath())
    }

    private companion object {
        /** A weak tag (`W/"..."`) doesn't start with a quote; anything this long is no tag. */
        const val LONGEST_TAG = 1024
    }
}
