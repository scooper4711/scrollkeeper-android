package io.github.scooper4711.scrollkeeper.library.stored

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Writes a file so that a crash never leaves half of it: the bytes go to a temporary file in the same folder, which is
 * then moved over the target in one step. This is the Swift's `Data.write(to:options: .atomic)`.
 */
internal object AtomicFile {
    /** Creates the folder if it is missing, then writes `bytes` as `file`; the temporary file is gone either way. */
    @Throws(IOException::class)
    fun write(file: File, bytes: ByteArray) {
        val folder = checkNotNull(file.absoluteFile.parentFile) { "A file to write has a folder" }
        Files.createDirectories(folder.toPath())
        val temporary = Files.createTempFile(folder.toPath(), "." + file.name, ".tmp")
        try {
            FileOutputStream(temporary.toFile()).use { stream ->
                stream.write(bytes)
                stream.fd.sync()
            }
            Files.move(
                temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING
            )
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
