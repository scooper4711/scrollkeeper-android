package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.Fixtures
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaceholderNamesTest {
    private val codex = "PZO13007E"
    private val test = Fixtures.entitlement("Test", sku = codex, file = "a.pdf", productName = "Some Book PDF")
    private val named = Fixtures.entitlement(
        "Some Book PDF - Single File", sku = codex, file = "b.pdf", productName = "Some Book PDF"
    )

    @Test
    fun recognizesPlaceholderNames() {
        val placeholders = listOf(
            "Test", " test ", "\u00A0TBD", "Accidental duplicate package - disregard", "Do not use", "Placeholder"
        )
        val names = listOf(
            "Starfinder Player Core PDF - File per Chapter", "Pathfinder Test of Ages", "Testament of Fire",
            "Test\u00E9"
        )
        for (name in placeholders) assertTrue(PlaceholderNames.isPlaceholder(name), name)
        for (name in names) assertFalse(PlaceholderNames.isPlaceholder(name), name)
    }

    /** The name is the file's path, so an update from Paizo must not change it. */
    @Test
    fun anUpdateKeepsTheRenamedEditionsName() {
        val updated = test.copy(dateUpdated = Instant.ofEpochSecond(2_000_000_000))
        val names = listOf(test, updated).map { PlaceholderNames.repairing(listOf(it, named)).first().displayName }
        assertEquals(List(2) { "Some Book PDF - Single File (pkg-Test)" }, names)
    }

    @Test
    fun aPlaceholderWithoutAProductNameIsLeftAlone() {
        val unnamed = listOf(test.copy(productName = ""))
        assertEquals(unnamed, PlaceholderNames.repairing(unnamed))
    }

    /** Only the two products where Stephen met such names are repaired: no other book is renamed by a guess. */
    @Test
    fun placeholdersOfOtherProductsAreLeftAlone() {
        val other = listOf(test.copy(providedBySKU = "PZO9999E"))
        assertEquals(other, PlaceholderNames.repairing(other))
    }
}
