package io.github.scooper4711.scrollkeeper.library.books

import java.io.File
import java.nio.charset.Charset
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

/** Ported from the Swift's `ArchiveExtractorTests`, with what `java.util.zip` leaves to its caller. */
class ArchiveExtractorTest {
    @TempDir
    lateinit var temporary: File

    private val archive by lazy { File(temporary, "chapters.zip") }
    private val folder by lazy { File(temporary, "Chapters") }

    private fun zip(vararg files: Pair<String, String>, charset: Charset = Charsets.UTF_8) =
        ZipOutputStream(archive.outputStream(), charset).use { zip ->
            for ((name, contents) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(contents.toByteArray())
            }
        }

    private fun unpacked(): Map<String, String> = folder.walkTopDown().filter { it.isFile }
        .associate { it.relativeTo(folder).invariantSeparatorsPath to it.readText() }

    private fun assertRefused(): ArchiveError {
        val error = assertFailsWith<ArchiveError> { ArchiveExtractor.extract(archive, folder) }
        assertEquals(listOf("chapters.zip"), temporary.list().orEmpty().toList())
        return error
    }

    @Test
    fun unpacksAnArchiveAndReplacesEarlierContents() {
        zip(
            "01 Intro.pdf" to "intro", "Maps/" to "", "Maps/02 Map.pdf" to "map",
            "Maps/BEB8A193-ea1d-4e13-8808-263547a7f362-03.pdf" to "third",
            "beb8a193-ea1d-4e13-8808-263547a7f362-PZO1E Maps.pdf" to "maps",
            "__MACOSX/._01 Intro.pdf" to "fork"
        )
        folder.mkdirs()
        File(folder, "stale.pdf").writeText("stale")

        ArchiveExtractor.extract(archive, folder)

        val expected = mapOf(
            "01 Intro.pdf" to "intro", "Maps/02 Map.pdf" to "map", "Maps/03.pdf" to "third", "PZO1E Maps.pdf" to "maps"
        )
        assertEquals(expected, unpacked())
        assertFalse(File(temporary, ".Chapters.unpacking").exists())
    }

    @Test
    fun `a prefix stays where the name without it is taken`() {
        val prefixed = "beb8a193-ea1d-4e13-8808-263547a7f362-A.pdf"
        zip("A.pdf" to "one", prefixed to "two")
        ArchiveExtractor.extract(archive, folder)
        assertEquals(mapOf("A.pdf" to "one", prefixed to "two"), unpacked())
    }

    @Test
    fun damagedArchiveFailsAndLeavesNothingBehind() {
        archive.writeText("this is not a zip archive")
        assertEquals("Unpacking chapters.zip failed: the archive is damaged.", assertRefused().message)
    }

    @Test
    fun `a failed update leaves the earlier contents`() {
        folder.mkdirs()
        File(folder, "old.pdf").writeText("old")
        archive.writeText("this is not a zip archive")
        assertFailsWith<ArchiveError> { ArchiveExtractor.extract(archive, folder) }
        assertEquals(mapOf("old.pdf" to "old"), unpacked())
    }

    @Test
    fun `an entry with another checksum is damage`() {
        val contents = "contents"
        ZipOutputStream(archive.outputStream()).use { zip ->
            val entry = ZipEntry("A.pdf").apply {
                method = ZipEntry.STORED
                size = contents.length.toLong()
                crc = CRC32().apply { update(contents.toByteArray()) }.value
            }
            zip.putNextEntry(entry)
            zip.write(contents.toByteArray())
        }
        val bytes = archive.readBytes()
        val start = String(bytes, Charsets.ISO_8859_1).indexOf(contents)
        archive.writeBytes(bytes.also { it[start] = 'C'.code.toByte() })
        assertEquals("the archive is damaged.", assertRefused().detail)
    }

    @Test
    fun `an entry that would leave the folder is refused`() {
        val outside = File(temporary, "outside.pdf")
        for (name in listOf("../outside.pdf", "A/../../outside.pdf", outside.path, "../Chapters2/A.pdf")) {
            zip("A.pdf" to "a", name to "out")
            assertEquals("it has a file that belongs outside its folder.", assertRefused().detail, name)
        }
    }

    @Test
    fun `accented names are read, marked as UTF-8 or from before it`() {
        val name = "\u00C9t\u00E9.pdf"
        for (charset in listOf(Charsets.UTF_8, Charset.forName("IBM437"))) {
            // The capital isn't in the old character set.
            val stored = if (charset == Charsets.UTF_8) name else name.drop(1)
            zip(stored to "a", charset = charset)
            ArchiveExtractor.extract(archive, folder)
            assertEquals(setOf(stored), unpacked().keys)
        }
    }

    /** An archive that says its names are UTF-8 is believed, whatever character set it is opened with. */
    @Test
    fun `a replacement character that is part of the name stays`() {
        zip("a\uFFFD\u00E9.pdf" to "a")
        ArchiveExtractor.extract(archive, folder)
        assertEquals(setOf("a\uFFFD\u00E9.pdf"), unpacked().keys)
    }

    /** As the Mac's own archives are: UTF-8 without saying so, in bit 11 of an entry's flags. */
    @Test
    fun `accented names are read as UTF-8 when the archive doesn't say what they are`() {
        zip("\u00E9.pdf" to "a")
        val bytes = archive.readBytes()
        val directory = String(bytes, Charsets.ISO_8859_1).indexOf("PK\u0001\u0002")
        for (flags in listOf(6, directory + 8)) bytes[flags + 1] = (bytes[flags + 1].toInt() and 0xF7).toByte()
        archive.writeBytes(bytes)
        ArchiveExtractor.extract(archive, folder)
        assertTrue(File(folder, "\u00E9.pdf").exists())
    }
}
