package io.github.scooper4711.scrollkeeper.device.fetch

import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class PartialFileTest {
    @TempDir
    lateinit var folder: File

    @Test
    fun `bytes that can't be deleted lose their tag, so nothing goes on from them`() {
        val partial = PartialFile(File(folder, "Book.pdf"))
        partial.startOver("\"abc\"")
        assertEquals("\"abc\"", partial.tag)
        makeUndeletable(partial.file)

        assertFailsWith<IOException> { partial.clear() }

        assertTrue(partial.file.exists())
        assertEquals("", partial.tag)
    }

    @Test
    fun `clearing what isn't there is no failure`() {
        PartialFile(File(folder, "Book.pdf")).clear()
        assertTrue(folder.list().orEmpty().isEmpty())
    }

    /** A folder with something in it can't be deleted as a file, whoever runs the test. */
    private fun makeUndeletable(file: File) {
        file.mkdirs()
        File(file, "inside").writeText("x")
    }
}
