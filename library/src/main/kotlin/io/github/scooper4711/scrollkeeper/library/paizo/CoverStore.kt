package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.text.FileNameSanitizer
import io.github.scooper4711.tabletopkit.files.AtomicFile
import java.io.File
import java.io.IOException

/** Where the covers go, one image per SKU. */
interface CoverStore {
    fun hasCover(sku: String): Boolean

    /** Saves the image. A cover that cannot be written is simply fetched again next time. */
    fun store(image: ByteArray, sku: String)
}

/** Cover artwork cached on disk. */
class FileCoverStore(private val directory: File) : CoverStore {
    fun file(sku: String): File = File(directory, fileName(sku))

    /** The names of the covers stored, found with one listing of the folder. */
    fun storedFileNames(): Set<String> = directory.list().orEmpty().toSet()

    override fun hasCover(sku: String): Boolean = file(sku).exists()

    override fun store(image: ByteArray, sku: String) {
        try {
            AtomicFile.write(file(sku), image)
        } catch (_: IOException) {
            // Fetched again next time.
        }
    }

    /** Deletes every cached cover. */
    fun removeAll() {
        directory.listFiles().orEmpty().forEach { it.delete() }
    }

    companion object {
        /** The name of a title's cover file. */
        fun fileName(sku: String): String = FileNameSanitizer.sanitize(sku) + ".jpg"
    }
}
