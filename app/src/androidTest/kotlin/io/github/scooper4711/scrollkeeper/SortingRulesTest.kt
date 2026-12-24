package io.github.scooper4711.scrollkeeper

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.scooper4711.scrollkeeper.library.books.ArchiveExtractor
import io.github.scooper4711.scrollkeeper.library.foreignAddresses
import io.github.scooper4711.scrollkeeper.library.paizo.PaizoEndpoints
import io.github.scooper4711.scrollkeeper.library.ruleCases
import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What Android does with code of its own, and the other tests ask of the desktop's Java: patterns, addresses, zips. */
@RunWith(AndroidJUnit4::class)
class SortingRulesTest {
    private val folder = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "sorting-rules")

    @After
    fun removeTheFolder() {
        folder.deleteRecursively()
    }

    @Test
    fun theRulesAnswerAsTheAppleAppsDo() {
        val json = checkNotNull(javaClass.getResource("/rules.json")).readText()
        val cases = ruleCases(json).filter { it.skipReason.isEmpty() }
        assertTrue("The table has ${cases.size} cases", cases.size > FEWEST_CASES)
        val wrong = cases.filter { it.expected != it.actual() }
            .map { "${it.name}: ${it.actual()} instead of ${it.expected}" }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun patternsKnowTheLettersDigitsAndSpacesOfEveryScript() {
        val cards = TextPattern("""\bCards\b""")
        val words = listOf("\u00E9Cards", "Cards\u00E9", "Cards\u0301", "Cards\u200Dx", "Cards_x", "a\u0301Cards")
        assertEquals(emptyList<String>(), words.filter(cards::matches))
        val alone = listOf("CARDS", "\u00BDCards", "(cards)", "\u201Ccards\u201D")
        assertEquals(alone, alone.filter(cards::matches))
        val spaces = listOf("\u00A0", "\u000B", "\u0085", "\u2009", " \u3000")
        assertEquals(spaces, spaces.filter { TextPattern("""a\s+b""").matches("a${it}b") })
        assertTrue(TextPattern("""#\d+""").matches("#\u0663"))
        assertTrue(TextPattern("""\bH[a\u00E2]rnWorld\b""").matches("H\u00C2RNWORLD"))
    }

    /** The customer's token goes into every address of the app's. */
    @Test
    fun anAddressOutsidePaizosIsNeverTaken() {
        val standard = PaizoEndpoints.standard
        val taken = foreignAddresses.filter { standard.applying("const appUrl = \"$it\"").app != standard.app }
        assertEquals(emptyList<String>(), taken)
        val own = "https://Library.Paizo.com/path"
        assertEquals(own, standard.applying("const appUrl = \"$own\"").app)
    }

    @Test
    fun namesOfOldZipProgramsAreRead() {
        assertEquals(setOf("\u00E9t\u00E9.pdf"), unpack(oldArchive("XtX.pdf", OLD_E)))
    }

    @Test
    fun namesInUnicodeAreRead() {
        folder.mkdirs()
        val archive = File(folder, "unicode.zip")
        ZipOutputStream(archive.outputStream()).use { it.putNextEntry(ZipEntry("\u00C9t\u00E9.pdf")) }
        assertEquals(setOf("\u00C9t\u00E9.pdf"), unpack(archive))
    }

    /** An archive with an empty file `name`, `letter` for each X in it, that doesn't say what alphabet that is. */
    private fun oldArchive(name: String, letter: Byte): File {
        folder.mkdirs()
        val archive = File(folder, "old.zip")
        ZipOutputStream(archive.outputStream()).use { it.putNextEntry(ZipEntry(name)) }
        val bytes = archive.readBytes()
        for (at in bytes.indices) if (bytes[at] == 'X'.code.toByte()) bytes[at] = letter
        val directory = String(bytes, Charsets.ISO_8859_1).indexOf("PK\u0001\u0002")
        for (flags in listOf(LOCAL_FLAGS, directory + CENTRAL_FLAGS)) {
            bytes[flags + 1] = (bytes[flags + 1].toInt() and SAYS_UNICODE.inv()).toByte()
        }
        return archive.apply { writeBytes(bytes) }
    }

    private fun unpack(archive: File): Set<String> {
        val unpacked = File(folder, "Unpacked")
        ArchiveExtractor.extract(archive, unpacked)
        return unpacked.list().orEmpty().toSet()
    }

    private companion object {
        const val FEWEST_CASES = 150

        /** An e with an acute accent, in the character set of the first zip programs. */
        const val OLD_E = 0x82.toByte()
        const val LOCAL_FLAGS = 6
        const val CENTRAL_FLAGS = 8
        const val SAYS_UNICODE = 0x08
    }
}
