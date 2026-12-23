package io.github.scooper4711.scrollkeeper.library.books

import io.github.scooper4711.scrollkeeper.library.Fixtures
import io.github.scooper4711.scrollkeeper.library.models.Edition
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.Samples
import io.github.scooper4711.scrollkeeper.library.query.LibraryDownloads
import io.github.scooper4711.scrollkeeper.library.stored.LibraryRepository
import java.io.File
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

/** Ported from the Swift's `FileLocatorTests`, with a record deciding what is downloaded. */
class FileBookShelfTest {
    @TempDir
    lateinit var temporary: File

    private val root by lazy { File(temporary, "books") }
    private val repository by lazy { LibraryRepository(File(temporary, "data")) }
    private val shelf by lazy { FileBookShelf(root, repository) }
    private val now: Instant = Instant.ofEpochSecond(1_750_000_000)

    private val core = Samples.title(
        "Core: Rules",
        Fixtures.entitlement("Core: Rules PDF - Single File", "PZO1E"),
        Fixtures.entitlement("Core: Rules PDF - File per Chapter", "PZO1E", "x.zip")
    )
    private val book: Edition = core.editions[0]
    private val chapters: Edition = core.editions[1]

    private fun scenario(vararg packageIDs: String, name: String = "Scenario #2-00"): LibraryTitle {
        val entitlements = packageIDs.map { Fixtures.entitlement(name, "S").copy(packageID = it) }
        return Samples.title(name, *entitlements.toTypedArray())
    }

    private fun write(file: File) {
        file.parentFile.mkdirs()
        file.writeText("x")
    }

    private fun download(edition: Edition, title: LibraryTitle, vararg names: String): BookPlace {
        val place = shelf.placeFor(edition, title)
        if (place.isArchive) names.forEach { write(File(place.file, it)) } else write(place.file)
        shelf.keep(edition, place, now)
        return place
    }

    @Test
    fun editionsLiveInAFolderNamedAfterTheTitle() {
        val place = shelf.placeFor(book, core)
        assertEquals("Core- Rules/Core- Rules PDF - Single File.pdf", place.path)
        assertEquals(File(root, place.path), place.file)
        assertFalse(place.isArchive)
        assertEquals("Core- Rules PDF - Single File.pdf.download", place.partial.name)
        assertEquals(place.file.parentFile, place.partial.parentFile)
    }

    @Test
    fun archivesUnpackIntoAFolderNamedAfterTheirEdition() {
        val place = shelf.placeFor(chapters, core)
        assertTrue(place.isArchive)
        assertEquals("Core- Rules/Core- Rules PDF - File per Chapter", place.path)
        assertEquals("Core- Rules PDF - File per Chapter.download", place.partial.name)
        assertFalse(shelf.isDownloaded(chapters))

        download(chapters, core, "10 Appendix.pdf", "2 Classes.pdf", ".DS_Store", "half.pdf.download")

        assertEquals(listOf("2 Classes.pdf", "10 Appendix.pdf"), shelf.files(chapters).map { it.name })
        assertTrue(shelf.isDownloaded(chapters))
        assertFalse(shelf.isDownloaded(book))
    }

    @Test
    fun listsTheBookBeforeItsMapsAndPosters() {
        val names = listOf(
            "PZO13009E 4-Panel Poster.pdf", "PZO13009E Lost Omens High Seas Interactive Maps.pdf", "PZO13009E.pdf"
        )
        download(chapters, core, *names.toTypedArray())
        assertEquals(listOf(names[2], names[0], names[1]), shelf.files(chapters).map { it.name })
    }

    @Test
    fun `only whole words make a file an extra, also beside accented letters`() {
        for (extra in listOf("Map.pdf", "2 MAPS.pdf", "Handout 1.pdf", "Hero Pawns.pdf", "Token.pdf", "Posters.pdf")) {
            assertTrue(BookNames.isExtra(File(extra)), extra)
        }
        for (name in listOf("Mapmaker.pdf", "Map_1.pdf", "\u00C9map.pdf", "map\u00E9.pdf", "map\u0301.pdf", "A.map")) {
            assertFalse(BookNames.isExtra(File(name)), name)
        }
    }

    @Test
    fun otherZipsKeepTheirName() {
        val title = Samples.title(
            "Community Use Package: Runes", Fixtures.entitlement("Community Use Package: Runes", "C", "runes.zip")
        )
        val edition = title.editions[0]
        assertTrue(edition.isSavedElsewhere)
        assertEquals("Community Use Package- Runes.zip", BookNames.suggestedFileName(edition, title))
        assertFalse(shelf.placeFor(edition, title).isArchive)
    }

    @Test
    fun editionsSharingANameGetDistinctFiles() {
        val title = scenario("aaaaaaaa-1111", "bbbbbbbb-2222")
        val names = title.editions.map { shelf.placeFor(it, title).file.name }
        assertEquals(listOf("Scenario #2-00 (aaaaaaaa).pdf", "Scenario #2-00 (bbbbbbbb).pdf"), names)
    }

    @Test
    fun `namesakes with a long name still get distinct files`() {
        val title = scenario("aaaaaaaa-1111", "bbbbbbbb-2222", name = "Long ".repeat(40))
        val names = title.editions.map { shelf.placeFor(it, title).file.nameWithoutExtension }
        assertTrue(names[0].endsWith(" (aaaaaaaa)") && names[1].endsWith(" (bbbbbbbb)"))
        assertTrue(names.all { it.length <= 120 })
    }

    /** Android's file systems take 255 bytes, and a Japanese character is three. */
    @Test
    fun `a long Japanese name fits the file system and keeps its extension and what tells editions apart`() {
        val name = "\u5192\u967A\u306E\u66F8".repeat(30)
        val title = scenario("aaaaaaaa-1111", "bbbbbbbb-2222", name = name)
        val places = title.editions.map { shelf.placeFor(it, title) }
        assertTrue(places[0].file.name.endsWith(" (aaaaaaaa).pdf") && places[1].file.name.endsWith(" (bbbbbbbb).pdf"))
        for (file in places.flatMap { listOf(it.file, it.file.parentFile) }) {
            assertTrue(file.name.toByteArray().size in 190..200, file.name)
            assertTrue(name.startsWith(file.name.substringBefore(" (")))
        }
        write(places[0].partial)
        assertTrue(places[0].partial.isFile)
    }

    @Test
    fun `books that differ only at the end of a long name get distinct files`() {
        for (start in listOf("\u66F8".repeat(100), "Long ".repeat(40))) {
            val titles = listOf("1", "2").map { end ->
                Samples.title(start + end, Fixtures.entitlement(start + end, "S").copy(packageID = "$end-$start"))
            }
            val editions = Samples.title(
                "Both", *listOf("A", "B").map { end ->
                    Fixtures.entitlement(start + end, "S").copy(packageID = "$end-$start")
                }.toTypedArray()
            )
            val paths = titles.map { shelf.placeFor(it.editions[0], it) } +
                editions.editions.map { shelf.placeFor(it, editions) }
            assertEquals(4, paths.map { it.path }.toSet().size)
            assertTrue(paths.all { it.file.name.toByteArray().size <= 200 && it.path.endsWith(".pdf") })
        }
    }

    /** The Swift's length, 120 without the extension, wherever that fits. */
    @Test
    fun `a long name in plain letters is as long as in the Apple app`() {
        val title = scenario("a", name = "x".repeat(130))
        assertEquals("x".repeat(120) + ".pdf", shelf.placeFor(title.editions[0], title).file.name)
    }

    @Test
    fun `a copy from another store carries its store's name`() {
        val paizo = Fixtures.entitlement("Player Core", "S")
        val other = paizo.copy(packageID = "dtrpg-10000001", source = LibrarySource.DriveThruRPG)
        val both = Samples.title("Player Core", paizo, other)
        assertEquals("Player Core/Player Core.pdf", shelf.placeFor(both.editions[0], both).path)
        assertEquals("Player Core/Player Core (DriveThruRPG).pdf", shelf.placeFor(both.editions[1], both).path)

        val twice = Samples.title("Twice", other.copy(packageID = "a-10000002"), other.copy(packageID = "b-10000003"))
        assertEquals("Player Core (DriveThruRPG 10000002).pdf", shelf.placeFor(twice.editions[0], twice).file.name)
    }

    @Test
    fun fileWithoutExtensionHasNoDot() {
        val title = Samples.title("Odd", Fixtures.entitlement("Odd Package", "S", "README"))
        assertEquals("Odd Package", shelf.placeFor(title.editions[0], title).file.name)
    }

    @Test
    fun `a namesake that joins later moves nothing, before or after the download ends`() {
        val alone = scenario("aaaaaaaa-1111")
        val place = shelf.placeFor(alone.editions[0], alone)
        val both = scenario("aaaaaaaa-1111", "bbbbbbbb-2222")
        assertEquals(place, shelf.placeFor(both.editions[0], both))

        download(alone.editions[0], alone)

        assertTrue(shelf.isDownloaded(both.editions[0]))
        assertFalse(shelf.isDownloaded(both.editions[1]))
        assertEquals(place, FileBookShelf(root, repository).placeFor(both.editions[0], both))
        assertEquals("Scenario #2-00 (bbbbbbbb).pdf", shelf.placeFor(both.editions[1], both).file.name)
    }

    /** Titles that differ only in what a file name can't have share a folder: the second would replace the first. */
    @Test
    fun `two titles never share a file`() {
        fun title(name: String, id: String) =
            Samples.title(name, Fixtures.entitlement(name, id).copy(packageID = id))
        val (first, second) = title("Is it: A", "cccccccc-1") to title("Is it? A", "cccccccc-2")
        val third = title("Is it* A", "cccccccc-3")
        download(first.editions[0], first)
        assertEquals("Is it- A (cccccccc).pdf", shelf.placeFor(second.editions[0], second).file.name)
        assertEquals("Is it- A (cccccccc-3).pdf", shelf.placeFor(third.editions[0], third).file.name)
    }

    @Test
    fun aRecordOrAFileAloneIsNotADownload() {
        val place = shelf.placeFor(book, core)
        write(place.file)
        assertFalse(shelf.isDownloaded(book))
        assertEquals(LibraryDownloads(), shelf.downloads(listOf(core)))

        shelf.keep(book, place, now)
        assertEquals(listOf(place.file), shelf.files(book))
        assertEquals(LibraryDownloads(downloaded = setOf("PZO1E")), shelf.downloads(listOf(core, scenario("a"))))

        place.file.delete()
        assertFalse(shelf.isDownloaded(book))
        assertEquals(LibraryDownloads(), shelf.downloads(listOf(core)))
    }

    @Test
    fun downloadIsOutOfDateWhenPaizoUpdatedTheFileLater() {
        fun updated(date: Instant?): LibraryTitle =
            Samples.title("Rules", Fixtures.entitlement("Rules PDF", "PZO1E").copy(dateUpdated = date))
        val later = updated(now.plusSeconds(1))
        assertFalse(shelf.isOutdated(later.editions[0]))
        val place = download(later.editions[0], later)

        assertTrue(shelf.isOutdated(later.editions[0]))
        assertEquals(LibraryDownloads(setOf("PZO1E"), setOf("PZO1E")), shelf.downloads(listOf(later)))
        for (date in listOf(now, now.minusSeconds(1), null)) {
            assertFalse(shelf.isOutdated(updated(date).editions[0]))
        }
        assertEquals(LibraryDownloads(setOf("PZO1E")), shelf.downloads(listOf(updated(now))))

        place.file.delete()
        assertFalse(shelf.isOutdated(later.editions[0]))
    }

    @Test
    fun `a PDF that has become a zip goes to a new place and the PDF goes`() {
        val pdf = scenario("aaaaaaaa-1111")
        val old = download(pdf.editions[0], pdf)
        val zipped = Samples.title(
            "Scenario #2-00", pdf.editions[0].entitlement.copy(fileName = "scenario.zip")
        )
        val new = download(zipped.editions[0], zipped, "Scenario.pdf")

        assertNotEquals(old.path, new.path)
        assertFalse(old.file.exists())
        assertEquals(listOf("Scenario.pdf"), shelf.files(zipped.editions[0]).map { it.name })
    }

    @Test
    fun `deleting removes the files and the record, and the title's folder with its last book`() {
        val place = download(book, core)
        download(chapters, core, "Part 1/1.pdf", "2.pdf")

        shelf.delete(chapters)
        assertFalse(shelf.isDownloaded(chapters))
        assertTrue(shelf.isDownloaded(book))

        shelf.delete(book)
        shelf.delete(book)
        assertFalse(place.file.parentFile.exists())
        assertTrue(root.exists())
        assertTrue(repository.loadDownloads().downloads.isEmpty())
    }
}
