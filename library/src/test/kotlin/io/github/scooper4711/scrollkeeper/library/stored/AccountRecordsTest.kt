package io.github.scooper4711.scrollkeeper.library.stored

import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import java.io.File
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.jupiter.api.io.TempDir

class AccountRecordsTest {
    @TempDir
    lateinit var folder: File

    private val paizo = LibrarySource.Paizo
    private val old = FormerFile("Shared/Book.pdf", 3)
    private val new = old.copy(size = 5)
    private val map = FormerFile("Map.pdf", 7)

    private fun records() = AccountRecords(folder)

    private fun note(owner: String, listed: List<FormerFile>, others: List<FormerFile> = emptyList()) =
        records().noteFormerDownloads(paizo, owner, listed, others)

    /** The value both apps pin (scrollkeeper#185). */
    @Test
    fun `an owner is the hash of the address, whatever its case and spaces`() {
        val expected = "46b06dcd1ce7d8bdf29ce2677575bd21fd7b3879416d5b810dcc78b77e932b02"
        assertEquals(expected, LibraryOwner.of("player@example.com"))
        assertEquals(expected, LibraryOwner.of("  Player@Example.COM\n"))
    }

    @Test
    fun `the files are written as the Apple app writes them, without an address`() {
        records().setOwner(paizo, LibraryOwner.of("player@example.com"))
        note("first", listOf(map))

        val owner = "46b06dcd1ce7d8bdf29ce2677575bd21fd7b3879416d5b810dcc78b77e932b02"
        assertEquals("""{"paizo":"$owner"}""", File(folder, "libraryOwners.json").readText())
        assertEquals(
            """[{"source":"paizo","owner":"first","files":[{"path":"Map.pdf","size":7}]}]""",
            File(folder, "formerDownloads.json").readText()
        )
    }

    @Test
    fun `a later version's store keeps its owner`() {
        File(folder, "libraryOwners.json").writeText("""{"later":"someone"}""")
        records().setOwner(paizo, "first")
        assertEquals(mapOf("later" to "someone", "paizo" to "first"), records().owners())
    }

    @Test
    fun `files that can't be read count as missing`() {
        File(folder, "libraryOwners.json").writeText("{")
        File(folder, "formerDownloads.json").writeText("[1]")
        assertEquals(emptyMap(), records().owners())
        assertEquals(emptyList(), records().formerDownloads())
    }

    @Test
    fun `a file both accounts listed moves to the newer entry, with its present size`() {
        note("first", listOf(old, map))
        note("second", listOf(new), others = listOf(map.copy(size = 9)))

        val expected = listOf(
            FormerDownloads("paizo", "first", listOf(map)), FormerDownloads("paizo", "second", listOf(new))
        )
        assertEquals(expected, records().formerDownloads())
    }

    @Test
    fun `a file that nothing names joins the newest entry`() {
        note("first", listOf(map))
        note("second", emptyList(), others = listOf(map, old))
        assertEquals(listOf(listOf(map), listOf(old)), records().formerDownloads().map { it.files })
    }

    @Test
    fun `an account replaced again has one entry, and one without files has none`() {
        note("first", listOf(old))
        note("first", listOf(map))
        note("second", listOf(map))
        assertEquals(listOf(FormerDownloads("paizo", "second", listOf(map))), records().formerDownloads())
    }

    @Test
    fun `the size of an unpacked archive is that of its files, and a file that is gone isn't listed`() {
        File(folder, "Set").mkdirs()
        File(folder, "Set/One.pdf").writeText("123")
        File(folder, "Set/Two.pdf").writeText("4567")
        val records = DownloadRecords()
            .with("set", DownloadRecord("Set", Instant.EPOCH, archive = true))
            .with("gone", DownloadRecord("Gone.pdf", Instant.EPOCH, archive = false))
            .with("other", DownloadRecord("Set/One.pdf", Instant.EPOCH, archive = false))
        assertEquals(listOf(FormerFile("Set", 7)), records.filesBelow(folder) { it != "other" })
    }
}
