package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.Fixtures
import io.github.scooper4711.scrollkeeper.library.checks.UpdateCheckPolicy
import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.scrollkeeper.library.paizo.now
import io.github.scooper4711.scrollkeeper.library.stored.DownloadRecord
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** Ported from the Swift's `StoreUpdateCheckTests`. */
@OptIn(ExperimentalCoroutinesApi::class)
class UpdateCheckStoreTest {
    @TempDir
    lateinit var temporary: File

    private val lookup = "/api/library/entitlement/customer/"

    /** Later than any file these tests create. */
    private val updated = "Wed Sep 02 2099 20:52:57 GMT+0000 (Coordinated Universal Time)"

    /** A synced store with the single-file edition of the adventure on this device. */
    private suspend fun TestScope.storeWithDownload(harness: StoreHarness): LibraryStore {
        harness.makeSyncedStore()
        File(harness.books, "Adventure.pdf").apply { parentFile.mkdirs() }.writeText("%PDF")
        harness.stored().updateDownloads { it.with("ap-single", DownloadRecord("Adventure.pdf", now, false)) }
        return harness.makeSyncedStore()
    }

    private fun LibraryStore.outdated(): Set<String> = state.value.books.filterValues { it.isOutdated }.keys

    private suspend fun LibraryStore.check(titleID: String) {
        checkForUpdates(titleID)
        awaitIdle()
    }

    @Test
    fun `opening a title finds that its download was updated`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.paizo.installFileStatus(mapOf("ap-single" to updated, "ap-chapters" to updated))
        val store = storeWithDownload(harness)
        assertEquals(emptySet(), store.outdated())

        delay(2.days)
        store.check("PZO1E")

        assertEquals(setOf("ap-single"), store.outdated())
        val edition = store.state.value.title("PZO1E")?.editions?.first { it.id == "ap-single" }
        assertEquals("book-v2.pdf", edition?.entitlement?.fileName)
        assertEquals(now, store.state.value.lastUpdateCheck)
        // Only the downloaded edition was asked about.
        assertEquals(1, harness.paizo.count(lookup))
        assertEquals(1, harness.paizo.count(lookup + "ap-single"))
    }

    @Test
    fun `a title is not checked twice in a day`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.paizo.installFileStatus(mapOf("ap-single" to ""))
        val store = storeWithDownload(harness)

        // The sync that has just finished counts as a check.
        store.check("PZO1E")
        assertEquals(0, harness.paizo.count(lookup))

        delay(1.days)
        store.checkForUpdates("PZO1E")
        store.check("PZO1E")
        assertEquals(1, harness.paizo.count(lookup))

        delay(1.days)
        store.check("PZO1E")
        store.check("unknown")
        assertEquals(2, harness.paizo.count(lookup))
    }

    @Test
    fun `downloads are checked when the user opens the app, and the check is remembered`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.paizo.installFileStatus(mapOf("ap-single" to updated))
        storeWithDownload(harness)
        delay(2.days)

        val background = harness.makeStore().also { it.start(AskedBy.Background) }
        background.awaitIdle()
        assertEquals(0, harness.paizo.count(lookup), "work without the user checks nothing")

        val relaunched = harness.makeSyncedStore()
        assertEquals(1, harness.paizo.count(lookup))
        assertEquals(setOf("ap-single"), relaunched.outdated())

        val again = harness.makeSyncedStore()
        assertEquals(1, harness.paizo.count(lookup))
        assertEquals(now, again.state.value.lastUpdateCheck)
        assertEquals(setOf("ap-single"), again.outdated())
    }

    @Test
    fun `downloads are checked after a refresh`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.paizo.installFileStatus(mapOf("ap-single" to updated))
        val store = storeWithDownload(harness)
        delay(2.days)

        store.checkForNewTitles()
        store.awaitIdle()

        assertEquals(1, harness.paizo.count(lookup))
        assertEquals(setOf("ap-single"), store.outdated())
    }

    @Test
    fun `a failed check says nothing and is tried again`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.paizo.on(FakePaizo.FILE_STATUS, "", 500)
        val store = storeWithDownload(harness)
        val listed = store.state.value.lastUpdateCheck
        delay(2.days)

        store.check("PZO1E")
        assertEquals("", store.state.value.sync.failure)
        assertEquals(listed, store.state.value.lastUpdateCheck)
        // One request and one retry with a renewed token.
        assertEquals(2, harness.paizo.count(lookup))

        harness.paizo.installFileStatus(mapOf("ap-single" to updated))
        store.check("PZO1E")
        assertEquals(setOf("ap-single"), store.outdated())
    }

    @Test
    fun `nothing is checked without an account`() = runTest {
        val harness = StoreHarness(this, temporary, account = null)
        harness.stored().saveEntitlements(listOf(Fixtures.entitlement("Book PDF")))
        val store = harness.makeSyncedStore()
        val asked = harness.paizo.requests.size

        store.check(store.state.value.titles.single().id)

        assertEquals(asked, harness.paizo.requests.size)
        assertNull(store.state.value.lastUpdateCheck)
    }

    @Test
    fun `a library downloaded in full is listed again instead of looked up`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.updateCheckPolicy = UpdateCheckPolicy(listingThreshold = 0)
        harness.paizo.installFileStatus(mapOf("ap-single" to updated))
        storeWithDownload(harness)
        val pages = harness.paizo.count("customer-library")

        // Within the month nothing happens.
        delay(10.days)
        harness.makeSyncedStore()
        assertEquals(pages, harness.paizo.count("customer-library"))

        // After it the library is listed once, and no edition is looked up singly.
        delay(21.days)
        val relaunched = harness.makeSyncedStore()
        assertEquals(pages + 2, harness.paizo.count("customer-library"))
        assertEquals(now, relaunched.state.value.lastUpdateCheck)
        harness.makeSyncedStore()
        assertEquals(pages + 2, harness.paizo.count("customer-library"))
        assertEquals(0, harness.paizo.count(lookup))
    }

    @Test
    fun `a built-in title is never asked about`() = runTest {
        val harness = StoreHarness(this, temporary)
        harness.builtInTitles = BuiltInTitles.all
        harness.paizo.installFileStatus(emptyMap())
        harness.makeSyncedStore()
        val supplement = BuiltInTitles.webSupplement.entitlement
        File(harness.books, "Supplement.pdf").apply { parentFile.mkdirs() }.writeText("%PDF")
        harness.stored().updateDownloads { it.with(supplement.packageID, DownloadRecord("Supplement.pdf", now, false)) }
        delay(40.days)

        val store = harness.makeSyncedStore()
        store.check(BuiltInTitles.WEB_SUPPLEMENT_SKU)

        assertEquals(setOf(supplement.packageID), store.state.value.books.keys)
        assertEquals(0, harness.paizo.count(lookup))
    }
}
