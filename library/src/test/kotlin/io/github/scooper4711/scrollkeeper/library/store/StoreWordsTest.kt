package io.github.scooper4711.scrollkeeper.library.store

import java.io.IOException
import java.nio.file.FileSystemException
import kotlin.test.Test
import kotlin.test.assertEquals

/** The words for what couldn't be deleted. */
class StoreWordsTest {
    @Test
    fun `the device's own reason is given, without the path of the file`() {
        val error = FileSystemException("/data/books/Map.pdf", null, "Read-only file system")

        assertEquals(
            UndeletedNotice(
                "Not Everything Was Removed",
                "2 downloads are still on this device. The device's reason: Read-only file system."
            ),
            StoreWords.notRemoved(2, error)
        )
    }

    @Test
    fun `without a reason only what is left is said, and no word of an error's own`() {
        assertEquals("1 download is still on this device.", StoreWords.notRemoved(1, IOException("/data/x")).text)
        assertEquals(
            "The Download Wasn't Deleted" to "\u201CA Map\u201D is still on this device.",
            StoreWords.notDeleted("A Map", IOException("/data/x")).run { title to text }
        )
    }
}
