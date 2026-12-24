package io.github.scooper4711.scrollkeeper.library.books

import java.io.File
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The order of an unpacked archive's files, and the work it takes. */
class ReadingOrderTest {
    private val folder = File("Books/Set")

    @Test
    fun `the book comes before its extras, and 2 before 10`() {
        val inOrder = listOf("Part 2/a.pdf", "Part 10/a.pdf", "Part 10/B.pdf", "Handouts.pdf", "Part 2/Maps.pdf")
        val files = inOrder.map { File(folder, it) }
        assertEquals(files, BookNames.inReadingOrder(files.reversed(), folder))
    }

    /** An archive can hold hundreds of files, and the whole shelf is read after every download. */
    @Test
    fun `each file's name is looked at a few times, however many files there are`() {
        val files = (1..FILES).map { CountingFile(File(folder, "Part $it.pdf").path) }
        val sorted = BookNames.inReadingOrder(files.shuffled(Random(1)), folder)
        assertEquals(files, sorted)
        assertTrue(files.all { it.looks <= FEW }, "At most ${files.maxOf { it.looks }} looks")
    }

    private class CountingFile(path: String) : File(path) {
        var looks = 0
            private set

        override fun getName(): String = super.getName().also { looks++ }
        override fun getPath(): String = super.getPath().also { looks++ }
    }

    private companion object {
        const val FILES = 300
        const val FEW = 4
    }
}
