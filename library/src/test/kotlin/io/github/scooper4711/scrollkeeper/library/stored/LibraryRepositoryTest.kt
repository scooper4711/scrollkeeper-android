package io.github.scooper4711.scrollkeeper.library.stored

import io.github.scooper4711.scrollkeeper.library.Fixtures
import io.github.scooper4711.scrollkeeper.library.checks.UpdateCheckLog
import io.github.scooper4711.scrollkeeper.library.models.ClassificationChoice
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.rules.CatalogSnapshot
import java.io.File
import java.time.Instant
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

/** Ported from the Swift's `LibraryRepositoryTests`, with what only this repository promises. */
class LibraryRepositoryTest {
    @TempDir
    lateinit var temporary: File

    private val folder by lazy { File(temporary, "data") }
    private val repository by lazy { LibraryRepository(folder) }
    private val book = Fixtures.entitlement("Book PDF", sku = "PZO1E")
        .copy(dateGranted = Instant.ofEpochSecond(1_700_000_000))

    @Test
    fun storesAndLoadsEveryPartOfTheCatalog() {
        repository.saveEntitlements(listOf(book))
        repository.saveMetadata(mapOf("PZO1E" to Fixtures.metadata("PZO1E")))
        repository.saveTags(mapOf("PZO1E" to listOf("Played")))

        val reloaded = LibraryRepository(folder).load()
        assertEquals(listOf(book), reloaded.entitlements)
        assertEquals("Product PZO1E", reloaded.metadata["PZO1E"]?.name)
        assertEquals(mapOf("PZO1E" to listOf("Played")), reloaded.tags)
        assertTrue(folder.list().orEmpty().none { it.endsWith(".tmp") })
    }

    @Test
    fun missingOrCorruptFilesLoadAsEmpty() {
        assertEquals(CatalogSnapshot(), repository.load())
        folder.mkdirs()
        for (text in listOf("not json", "[{\"packageID\":\"a\",\"displayName\":\"A\",\"dateGranted\":1e300}]")) {
            File(folder, "catalog.json").writeText(text)
            assertEquals(CatalogSnapshot(), LibraryRepository(folder).load())
        }
        assertEquals(UpdateCheckLog(), repository.loadUpdateChecks())
    }

    /** As after a restored backup, which holds the tags and choices only. */
    @Test
    fun `tags and choices wait for a catalog that doesn't have their titles`() {
        val tags = mapOf("PZO9E" to listOf("Kept"))
        val choices = mapOf("PZO9E" to ClassificationChoice(null, ProductLine.Maps))
        repository.saveTags(tags)
        repository.saveChoices(choices)

        val restored = LibraryRepository(folder)
        assertTrue(restored.load().entitlements.isEmpty())
        restored.saveEntitlements(listOf(book))
        restored.saveMetadata(mapOf("PZO1E" to Fixtures.metadata("PZO1E")))

        val synced = LibraryRepository(folder).load()
        assertEquals(listOf(book), synced.entitlements)
        assertEquals(tags, synced.tags)
        assertEquals(choices, synced.choices)
    }

    @Test
    fun `signing out removes what came from the account and nothing else`() {
        repository.saveEntitlements(listOf(book))
        repository.saveMetadata(emptyMap())
        repository.saveUpdateChecks(UpdateCheckLog(lastListing = Instant.ofEpochSecond(1_700_000_000)))
        repository.saveTags(mapOf("PZO1E" to listOf("Played")))
        repository.saveChoices(emptyMap())
        repository.updateSettings { it.copy(metadataVersion = 4) }

        repository.removeAccountData()
        repository.removeAccountData()

        assertEquals(setOf("userdata.json", "choices.json", "settings.json"), folder.list().orEmpty().toSet())
    }

    @Test
    fun `the keys of a file are sorted`() {
        repository.saveTags(mapOf("b" to listOf("2"), "a" to listOf("1")))
        assertEquals("{\"a\":[\"1\"],\"b\":[\"2\"]}", File(folder, "userdata.json").readText())
    }

    @Test
    fun `no change is lost when two threads make one`() {
        val threads = (0 until 4).map { number ->
            thread {
                repeat(10) { step ->
                    val record = DownloadRecord("$number/$step.pdf", Instant.EPOCH, archive = false)
                    repository.updateDownloads { it.with("$number-$step", record) }
                }
            }
        }
        threads.forEach(Thread::join)
        assertEquals(40, LibraryRepository(folder).loadDownloads().downloads.size)
    }
}
