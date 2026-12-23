package io.github.scooper4711.scrollkeeper.library.books

import java.io.File
import java.io.IOException
import java.nio.file.Files

/** Deletes a file, or a folder with all it holds. Unlike `deleteRecursively` it says what couldn't be deleted. */
@Throws(IOException::class)
internal fun File.deleteTree() = walkBottomUp().forEach { Files.deleteIfExists(it.toPath()) }
