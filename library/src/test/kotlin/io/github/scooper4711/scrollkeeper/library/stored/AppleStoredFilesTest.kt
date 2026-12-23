package io.github.scooper4711.scrollkeeper.library.stored

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.LibrarySource
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import java.io.File
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.jupiter.api.io.TempDir

/** The files as the Apple app's own encoder writes them (`stored/`): read, checked, and written back equal. */
class AppleStoredFilesTest {
    @TempDir
    lateinit var folder: File

    private val repository by lazy { LibraryRepository(folder) }
    private val granted: Instant = Instant.ofEpochSecond(START_OF_2001 + 752_751_921)

    private fun original(name: String): String =
        checkNotNull(javaClass.getResource("/stored/$name")) { "No stored file $name" }.readText()

    private fun place(vararg names: String) = names.forEach { File(folder, it).writeText(original(it)) }

    private fun assertWrittenBack(name: String) = assertSameJson(original(name), File(folder, name).readText())

    @Test
    fun `the catalog`() {
        place("catalog.json")
        val (rules, map) = repository.load().entitlements

        assertEquals("Sample Rules PDF \u2013 Single File", rules.displayName)
        assertEquals(listOf("PZO1E", "PZO1"), rules.productSKUs)
        assertEquals("https://bucket.example/rules.pdf", rules.filePath)
        assertEquals("0123456789abcdef", rules.checksum)
        assertEquals(granted, rules.dateGranted)
        assertEquals(granted.plusMillis(250), rules.dateUpdated)
        assertEquals(LibrarySource.Paizo, rules.source)
        assertEquals("pkg-2", map.packageID)
        assertEquals(LibrarySource.DriveThruRPG, map.source)
        assertNull(map.dateGranted)

        repository.saveEntitlements(listOf(rules, map))
        assertWrittenBack("catalog.json")
    }

    @Test
    fun `the metadata`() {
        place("metadata.json")
        val metadata = repository.load().metadata

        val rules = assertNotNull(metadata["PZO1E"])
        assertEquals("Rules for \"heroes\".\nWritten by A. Player.", rules.summary)
        assertEquals(320, rules.pageCount)
        assertEquals(Instant.ofEpochSecond(START_OF_2001 + 741_096_000), rules.releaseDate)
        assertEquals(true, metadata["PZO3E"]?.isEmpty)

        repository.saveMetadata(metadata)
        assertWrittenBack("metadata.json")
    }

    @Test
    fun `the tags and choices, also of a title the catalog doesn't have`() {
        place("userdata.json", "choices.json")
        val snapshot = repository.load()

        assertEquals(listOf("Gespielt", "F\u00FCr sp\u00E4ter"), snapshot.tags["PZO1E"])
        assertEquals(listOf("Kept"), snapshot.tags["PZO9E"])
        assertEquals("\u00C9t\u00E9 Noir", snapshot.choices["PZO1E"]?.gameSystem?.label)
        assertEquals(ProductLine.Maps, snapshot.choices["PZO1E"]?.productLine)
        assertEquals(ProductLine.Fiction, snapshot.choices["PZO2E"]?.productLine)
        assertEquals(GameSystem.starfinder2, snapshot.choices["PZO9E"]?.gameSystem)

        repository.saveTags(snapshot.tags)
        repository.saveChoices(snapshot.choices)
        assertWrittenBack("userdata.json")
        assertWrittenBack("choices.json")
    }

    @Test
    fun `the update checks`() {
        place("updatechecks.json")
        val log = repository.loadUpdateChecks()

        assertEquals(mapOf("pkg-1" to granted.plusMillis(250), "pkg-2" to granted), log.lastChecked)
        assertEquals(granted, log.lastListing)

        repository.saveUpdateChecks(log)
        assertWrittenBack("updatechecks.json")
    }

    private companion object {
        const val START_OF_2001 = 978_307_200L
    }
}
