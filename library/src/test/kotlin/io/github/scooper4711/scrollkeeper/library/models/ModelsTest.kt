package io.github.scooper4711.scrollkeeper.library.models

import io.github.scooper4711.scrollkeeper.library.Fixtures
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class GameSystemTest {
    @Test
    fun namesThatDifferInCaseOrSpacingAreOneGame() {
        val game = GameSystem.named("  Savage \u00A0 Worlds ")
        assertEquals("Savage Worlds", game.label)
        assertEquals(GameSystem.named("savage worlds"), game)
        assertEquals(GameSystem.named("savage worlds").hashCode(), game.hashCode())
        assertFalse(game.isKnown)
        assertNotEquals(GameSystem.other, game)
    }

    @Test
    fun aKnownGamesKeyOrLabelIsThatGame() {
        assertEquals(GameSystem.pathfinder2, GameSystem.named("pathfinder 2e"))
        assertEquals(GameSystem.starfinder1, GameSystem.named("starfinder1"))
        assertEquals(GameSystem.other, GameSystem.named("Other"))
        assertEquals(GameSystem.other, GameSystem.named(" "))
        assertTrue(GameSystem.known.all { it.label.isNotEmpty() && GameSystem.named(it.id) == it })
    }

    @Test
    fun knownGamesAreStoredByKeyAndOthersByName() {
        val games = listOf(GameSystem.pathfinder2, GameSystem.named("Vaesen"))
        val json = Json.encodeToString(games)
        assertEquals("""["pathfinder2","Vaesen"]""", json)
        val decoded = Json.decodeFromString<List<GameSystem>>(json)
        assertEquals(games, decoded)
        assertEquals(listOf("Pathfinder 2E", "Vaesen"), decoded.map { it.label })
    }

    @Test
    fun gamesAreListedKnownFirstThenByNameWithOtherLast() {
        val named = listOf("Vaesen", "alien RPG").map(GameSystem::named)
        val games = listOf(GameSystem.other, GameSystem.starfinder2, GameSystem.pathfinder1) + named
        assertEquals(
            listOf("Pathfinder 1E", "Starfinder 2E", "alien RPG", "Vaesen", "Other"),
            GameSystem.sorted(games + games).map { it.label }
        )
    }
}

class ClassificationChoiceTest {
    private val later = """{"gameSystem":"Vaesen","productLine":"hologram"}"""

    @Test
    fun aLaterVersionsTypeIsStoredAgainAsItWas() {
        val choice = Json.decodeFromString<ClassificationChoice>(later)
        assertNull(choice.productLine)
        assertFalse(choice.isEmpty)
        assertEquals(later, Json.encodeToString(choice))
        assertEquals(
            """{"gameSystem":"starfinder2","productLine":"hologram"}""",
            Json.encodeToString(choice.choosing(GameSystem.starfinder2))
        )
    }

    @Test
    fun choosingATypeForgetsTheLaterVersions() {
        val choice = Json.decodeFromString<ClassificationChoice>(later)
        assertEquals(ProductLine.Maps, choice.choosing(ProductLine.Maps).productLine)
        assertTrue(choice.choosing(null as ProductLine?).choosing(null as GameSystem?).isEmpty)
    }

    @Test
    fun everyTypeIsStoredByAKeyOfItsOwn() {
        for (line in ProductLine.entries) {
            val stored = Json.encodeToString(ClassificationChoice(null, line))
            assertEquals("""{"productLine":"${line.key}"}""", stored)
            assertEquals(line, Json.decodeFromString<ClassificationChoice>(stored).productLine)
        }
        assertEquals("{}", Json.encodeToString(ClassificationChoice()))
    }
}

class EntitlementTest {
    private val undated = """{"packageID":"a","displayName":"Book"}"""

    @Test
    fun anEntitlementStoredBeforeSourcesLoadsAsPaizos() {
        val loaded = Json.decodeFromString<Entitlement>(undated)
        assertEquals(LibrarySource.Paizo, loaded.source)
        assertEquals("", loaded.checksum)
    }

    @Test
    fun aSourceWrittenByANewerVersionIsReadAsPaizos() {
        val sources = Json.decodeFromString<List<LibrarySource>>("""["paizo","later"]""")
        assertEquals(List(2) { LibrarySource.Paizo }, sources)
        assertEquals("\"paizo\"", Json.encodeToString(LibrarySource.Paizo))
    }

    /** The expected extensions are Foundation's `pathExtension`. */
    @Test
    fun readsTheExtensionAsFoundationDoes() {
        val extensions = mapOf(
            "a.PDF" to "pdf", "x.tar.gz" to "gz", "a.pdf/" to "pdf", "a..pdf" to "pdf", "a.b-c" to "b-c",
            ".pdf" to "", "..pdf" to "", "/.pdf" to "", "book." to "", "Vol. 2 maps" to "", "a.pdf " to "",
            "dir.x/file" to "", "" to ""
        )
        for ((name, expected) in extensions) {
            assertEquals(expected, Fixtures.entitlement("Book", file = name).fileExtension, name)
        }
    }

    @Test
    fun anUndefinedSKUFallsBackToThePackagesProducts() {
        val entitlement = Fixtures.entitlement("Scenario", sku = "undefined")
        assertEquals("PZO160714E", entitlement.copy(productSKUs = listOf("PZO160714E")).resolvedSKU)
        assertEquals("", entitlement.resolvedSKU)
    }

    @Test
    fun recognizesLegacyStorage() {
        val legacy = "https://bucket.example/com.paizo.downloads.raw/PaizoInc./A/A.pdf"
        assertTrue(Fixtures.entitlement("Old").copy(filePath = legacy).isLegacyStorage)
        assertFalse(Fixtures.entitlement("New").isLegacyStorage)
    }

    @Test
    fun aCheckKeepsWhatPaizoLeavesOut() {
        val known = Fixtures.entitlement("Book").copy(dateUpdated = Instant.EPOCH)
        assertEquals(known, known.updated(FileStatus("a", null, "new.pdf", "")))
        val updated = known.updated(FileStatus("a", Instant.MAX, "new.pdf", "https://bucket.example/new.pdf"))
        assertEquals("new.pdf" to Instant.MAX, updated.fileName to updated.dateUpdated)
        assertTrue(updated.hasFile)
        assertFalse(Fixtures.entitlement("Book", file = "").hasFile)
    }
}

class StoredDateTest {
    /** Swift's `JSONEncoder` writes 0 for the start of 2001, and fractions of a second as they are. */
    @Test
    fun datesAreSecondsSinceTheStartOf2001() {
        fun read(number: String) = Json.decodeFromString(StoredDate, number)
        assertEquals(Instant.parse("2001-01-01T00:00:00Z"), read("0"))
        assertEquals(Instant.parse("2024-11-08T09:45:21.500Z"), read("752751921.5"))
        assertEquals(Instant.parse("2000-12-31T23:59:58.750Z"), read("-1.25"))
        for (number in listOf(-1.25, 752751921.5, 752751921.123456)) {
            assertEquals(number, Json.encodeToString(StoredDate, read("$number")).toDouble())
        }
    }
}

class LibraryTitleTest {
    @Test
    fun aTitleWithoutEditionsHasEmptyValues() {
        val title = LibraryTitle(id = "i", sku = "", title = "T", editions = emptyList())
        assertEquals(Instant.MIN, title.dateAdded)
        assertEquals("", title.fallbackImageURL)
        assertEquals(emptyList(), title.sources)
        assertEquals("", title.classification.levelLabel)
    }

    @Test
    fun aTitleTakesItsNewestDateAndItsFirstPicture() {
        val first = Fixtures.entitlement("Book A", sku = "PZO1E").copy(dateGranted = Instant.EPOCH)
        val second = Fixtures.entitlement("Book B", sku = "PZO1E").copy(
            dateGranted = Instant.EPOCH.plusSeconds(1), productImageURLs = listOf("https://cdn.example/a.jpg")
        )
        val editions = listOf(first, second).map { Edition(it, EditionKind.Other, "PDF") }
        val title = LibraryTitle(id = "PZO1E", sku = "PZO1E", title = "Book #2", editions = editions)
        assertEquals(Instant.EPOCH.plusSeconds(1), title.dateAdded)
        assertEquals("https://cdn.example/a.jpg", title.fallbackImageURL)
        assertEquals(listOf(LibrarySource.Paizo), title.sources)
        assertEquals("book #000002", title.titleSortKey)
    }

    @Test
    fun aZipIsUnpackedUnlessItHoldsNothingToRead() {
        fun edition(name: String, file: String, category: String = "") = Edition(
            Fixtures.entitlement(name, file = file).copy(categoryPath = listOf(category)), EditionKind.Other, "ZIP"
        )
        val unpacked = edition("Sample Scenario", "s.zip")
        assertEquals(true to false, unpacked.isUnpackedArchive to unpacked.isSavedElsewhere)
        val pictures = listOf(
            edition("Sample Map - JPGs", "j.zip"), edition("Godsrain Audiobook", "a.zip"),
            edition("Sample Pictures", "p.zip", category = "Stock Art")
        )
        for (saved in pictures) assertEquals(false to true, saved.isUnpackedArchive to saved.isSavedElsewhere)
        val document = edition("Sample Logos", "l.pdf")
        assertEquals(false to false, document.isUnpackedArchive to document.isSavedElsewhere)
    }

    @Test
    fun levelsAreShownAsOneNumberOrARange() {
        assertEquals("5", Classification(levelRange = 5..5).levelLabel)
        assertEquals("1\u20132", Classification(levelRange = 1..2).levelLabel)
    }

    @Test
    fun everyEditionKindHasALabelOfItsOwn() {
        assertEquals(EditionKind.entries.size, EditionKind.entries.map { it.label }.toSet().size)
    }

    @Test
    fun metadataKnowsWhenItIsEmptyAndWhereItsPageIs() {
        val metadata = Json.decodeFromString<ProductMetadata>("""{"sku":"PZO1E","pageCount":64}""")
        assertTrue(metadata.isEmpty)
        assertEquals("", metadata.storeURL)
        assertNull(metadata.releaseDate)
        assertFalse(metadata.copy(summary = "A book.").isEmpty)
        assertEquals("https://store.paizo.com/a-book/", metadata.copy(storePath = "/a-book/").storeURL)
    }

    @Test
    fun nothingPrintsTheCustomerOrAFilesAddress() {
        val address = "https://bucket.example/book.pdf?signature=secret"
        val entitlement = Entitlement("pkg-1", "Sample", customerID = "123456", filePath = address)
        val status = FileStatus("pkg-1", null, "book.pdf", address)
        for (text in listOf("$entitlement", "$status", "${LibraryPage(listOf(entitlement), totalCount = 1)}")) {
            assertTrue("pkg-1" in text)
            assertFalse("123456" in text || "bucket" in text, text)
        }
    }
}
