package io.github.scooper4711.scrollkeeper.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The covers on this device. It is asked each time a title comes into view, so it keeps the recent ones ready, and it
 * reads and decodes away from the main thread.
 */
fun interface CoverSource {
    /** The whole cover of the product, decoded for about this many pixels of height; null when it can't be had. */
    suspend fun cover(sku: String, height: Int): Bitmap?
}

/** The covers in the library's folder; `fileOf` names the file of a product. */
class LibraryCovers(private val fileOf: (sku: String) -> File) : CoverSource {
    /** A cover that was fetched again is another key: it has another date. */
    private data class Key(val file: File, val modified: Long, val height: Int)

    private val recent = object : LruCache<Key, Bitmap>(MEMORY_BYTES) {
        override fun sizeOf(key: Key, value: Bitmap): Int = value.allocationByteCount
    }

    override suspend fun cover(sku: String, height: Int): Bitmap? = withContext(Dispatchers.IO) {
        val file = fileOf(sku)
        val key = Key(file, file.lastModified(), height)
        recent[key] ?: decode(file, height)?.also { recent.put(key, it) }
    }

    /** At the smallest size that still has `height` pixels or more: covers are stored larger than they are shown. */
    private fun decode(file: File, height: Int): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, size)
        val options = BitmapFactory.Options()
        // Android rounds it down to a power of two.
        options.inSampleSize = (size.outHeight / height.coerceAtLeast(1)).coerceAtLeast(1)
        return BitmapFactory.decodeFile(file.path, options)
    }

    private companion object {
        const val MEMORY_BYTES = 32 * 1024 * 1024
    }
}
