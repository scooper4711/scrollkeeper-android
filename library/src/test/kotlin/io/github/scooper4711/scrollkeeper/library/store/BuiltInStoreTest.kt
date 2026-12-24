package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.paizo.FakePaizo
import io.github.scooper4711.tabletopkit.http.HttpResponse
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/** The free titles that come with the app, inside the store. Ported from the Swift's `BuiltInTitleTests`. */
@OptIn(ExperimentalCoroutinesApi::class)
class BuiltInStoreTest {
    @TempDir
    lateinit var temporary: File

    private val supplement = BuiltInTitles.webSupplement
    private val picture = byteArrayOf(0xFF.toByte(), 0xD8.toByte())

    private fun TestScope.harness() = StoreHarness(this, temporary).apply { builtInTitles = BuiltInTitles.all }

    private fun StoreHarness.installCovers() = BuiltInTitles.all.forEach { title ->
        paizo.on(title.metadata.coverURL) { HttpResponse(picture, finalURL = it.url) }
    }

    @Test
    fun `joins the library with its own metadata, but is never stored or looked up`() = runTest {
        val harness = harness()
        val state = harness.makeSyncedStore().state.value

        val title = checkNotNull(state.title(BuiltInTitles.WEB_SUPPLEMENT_SKU))
        assertEquals("Pathfinder Lost Omens Divine Mysteries Web Supplement", title.title)
        assertEquals("Pathfinder 2E Remaster", title.metadata.brand)
        assertEquals(4, state.titles.size)
        assertEquals(
            "Pathfinder Lost Omens Gods & Magic Web Supplement",
            state.title(BuiltInTitles.GODS_AND_MAGIC_SUPPLEMENT_SKU)?.title
        )
        val stored = harness.stored().load()
        assertFalse(stored.entitlements.any { BuiltInTitles.containsSKU(it.providedBySKU) })
        assertFalse(BuiltInTitles.WEB_SUPPLEMENT_SKU in stored.metadata)
        assertEquals(0, harness.paizo.count(BuiltInTitles.WEB_SUPPLEMENT_SKU))
    }

    @Test
    fun `shows the cover of the book it supplements, fetched once`() = runTest {
        val harness = harness()
        harness.installCovers()
        val store = harness.makeSyncedStore()

        assertTrue(BuiltInTitles.WEB_SUPPLEMENT_SKU in store.state.value.covers)
        assertContentEquals(picture, store.coverFile(BuiltInTitles.WEB_SUPPLEMENT_SKU).readBytes())
        assertTrue("Divine_Mysteries" in supplement.metadata.coverURL)

        store.loadLibrary()
        store.awaitIdle()
        harness.makeSyncedStore()

        assertEquals(1, harness.paizo.count(supplement.metadata.coverURL))
        // Its details still come from the app, never from the storefront.
        assertFalse(harness.paizo.requests.any { BuiltInTitles.WEB_SUPPLEMENT_SKU in FakePaizo.bodyOf(it) })
    }

    @Test
    fun `a failed cover download leaves the placeholder and tries again at the next launch`() = runTest {
        val harness = harness()
        harness.paizo.on(supplement.metadata.coverURL, "", 500)
        val store = harness.makeSyncedStore()
        assertTrue(store.state.value.isLoaded)
        assertFalse(BuiltInTitles.WEB_SUPPLEMENT_SKU in store.state.value.covers)

        harness.installCovers()
        store.loadLibrary()
        store.awaitIdle()
        assertFalse(BuiltInTitles.WEB_SUPPLEMENT_SKU in store.state.value.covers, "once per launch")

        val relaunched = harness.makeSyncedStore()
        assertTrue(BuiltInTitles.WEB_SUPPLEMENT_SKU in relaunched.state.value.covers)
    }

    @Test
    fun `stays out of a library not read yet, and survives a full sync`() = runTest {
        val harness = harness()
        assertTrue(harness.makeStore().state.value.titles.isEmpty())

        val store = harness.makeSyncedStore()
        store.loadLibrary()
        store.awaitIdle()

        assertNotNull(store.state.value.title(BuiltInTitles.WEB_SUPPLEMENT_SKU))
    }
}
