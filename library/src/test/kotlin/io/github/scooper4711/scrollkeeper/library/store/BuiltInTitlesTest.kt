package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.scrollkeeper.library.models.Samples
import io.github.scooper4711.scrollkeeper.library.stored.CatalogSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Ported from the Swift's `BuiltInTitleTests`, as far as they are about the snapshot. */
class BuiltInTitlesTest {
    private val book = Samples.entitlement("Book PDF", sku = "PZO1E")
    private val supplement = BuiltInTitles.webSupplement

    @Test
    fun joinsTheLibraryWithItsOwnMetadata() {
        val stored = CatalogSnapshot(listOf(book), mapOf("PZO1E" to Samples.metadata("PZO1E")))
        val shown = stored.adding(BuiltInTitles.all)

        assertEquals(listOf(book) + BuiltInTitles.all.map { it.entitlement }, shown.entitlements)
        assertEquals("Product PZO1E", shown.metadata["PZO1E"]?.name)
        assertEquals("Pathfinder 2E Remaster", shown.metadata[BuiltInTitles.WEB_SUPPLEMENT_SKU]?.brand)
        assertEquals(listOf(book), shown.entitlements.filterNot { it in BuiltInTitles })
        assertEquals(shown, shown.adding(BuiltInTitles.all))
    }

    @Test
    fun metadataThatIsStoredStays() {
        val stored = Samples.metadata(BuiltInTitles.WEB_SUPPLEMENT_SKU)
        val shown = CatalogSnapshot(listOf(book), mapOf(stored.sku to stored)).adding(BuiltInTitles.all)
        assertEquals(stored, shown.metadata[stored.sku])
    }

    @Test
    fun staysOutOfALibraryNotReadYet() {
        assertEquals(CatalogSnapshot(), CatalogSnapshot().adding(BuiltInTitles.all))
    }

    @Test
    fun knowsItsOwn() {
        assertEquals("builtin-PZO13003WS", supplement.entitlement.packageID)
        assertEquals("PZO13003WS", supplement.entitlement.resolvedSKU)
        assertTrue("Divine_Mysteries" in supplement.metadata.coverURL)
        assertTrue(BuiltInTitles.containsSKU(BuiltInTitles.GODS_AND_MAGIC_SUPPLEMENT_SKU))
        assertFalse(BuiltInTitles.containsSKU("PZO1E"))
    }
}
