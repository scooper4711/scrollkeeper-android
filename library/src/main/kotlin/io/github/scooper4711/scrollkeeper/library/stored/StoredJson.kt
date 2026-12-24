package io.github.scooper4711.scrollkeeper.library.stored

import io.github.scooper4711.tabletopkit.files.AtomicFile
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.DateTimeException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * JSON files as the Apple app writes and reads them: every field is written, also an empty one, since its reader asks
 * for most of them; a date or choice that is missing is left out, never null; a field from a later version is skipped.
 */
internal object StoredJson {
    val format = Json {
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    /** What `file` holds, or null when it is missing or can't be read. */
    fun <T : Any> read(file: File, serializer: KSerializer<T>): T? = decoding {
        format.decodeFromString(serializer, text(file))
    }

    fun <T> write(file: File, serializer: KSerializer<T>, value: T) =
        AtomicFile.write(file, format.encodeToString(serializer, value).toByteArray())

    /** Bytes that aren't UTF-8 are an error, not replacement characters that the next save would make permanent. */
    fun text(file: File): String = file.readBytes().decodeToString(throwOnInvalidSequence = true)

    /** The result of `decode`, or null when the file, its JSON or a value in it is damaged. */
    fun <T : Any> decoding(decode: () -> T): T? = try {
        decode()
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: DateTimeException) {
        null
    } catch (_: ArithmeticException) {
        null
    }

    /** Renames `file` to a free name beside it, such as `userdata-unreadable-1.json`. It is never deleted. */
    @Throws(IOException::class)
    fun setAside(file: File) {
        val free = asideNames(file).first { !it.exists() }
        Files.move(file.toPath(), free.toPath())
    }

    /** What `setAside` has made of `file` so far. */
    fun setAsideCopies(file: File): List<File> = asideNames(file).takeWhile { it.exists() }.toList()

    private fun asideNames(file: File): Sequence<File> = generateSequence(1) { it + 1 }
        .map { file.resolveSibling("${file.nameWithoutExtension}-unreadable-$it.${file.extension}") }
}
