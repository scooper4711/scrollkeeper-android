package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.Fixtures
import io.github.scooper4711.scrollkeeper.library.models.ClassificationChoice
import io.github.scooper4711.scrollkeeper.library.models.Entitlement
import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.LibraryTitle
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

/** What the table of rule cases doesn't show: metadata, tags, the user's choices, and titles used again. */
class EntitlementGrouperTest {
    private val sku = "PZOPFB0007E"
    private val bounty = Fixtures.entitlement("Pathfinder Bounty #7: Cleanup Duty", sku = sku)
    private val snapshot = CatalogSnapshot(
        entitlements = listOf(bounty, Fixtures.entitlement("Sample Book PDF", sku = "PZO1E")),
        metadata = mapOf(sku to Fixtures.metadata(sku, summary = "For 1st-level characters.")),
        tags = mapOf(sku to listOf("Played"))
    )

    private fun CatalogSnapshot.titles(previous: List<LibraryTitle> = emptyList()): List<LibraryTitle> =
        EntitlementGrouper.makeTitles(this, previous)

    /** The one title these entitlements make. */
    private fun titleOf(vararg entitlements: Entitlement): LibraryTitle =
        CatalogSnapshot(entitlements.toList()).titles().single()

    @Test
    fun attachesMetadataTagsAndSearchText() {
        val title = snapshot.titles().first()

        assertEquals(listOf("Played"), title.tags)
        assertTrue(title.metadata.coverURL.endsWith("$sku.jpg"))
        assertEquals(1..1, title.classification.levelRange)
        assertEquals(7, title.classification.number)
        assertEquals(GameSystem.pathfinder2, title.classification.gameSystem)
        for (word in listOf("cleanup duty", "played", "bounties")) assertTrue(word in title.searchText, word)
    }

    @Test
    fun titlesCanBeFoundByAuthor() {
        val metadata = Fixtures.metadata(sku).copy(author = "Tim Hitchcock")
        val title = snapshot.copy(metadata = mapOf(sku to metadata)).titles().first()
        assertTrue("tim hitchcock" in title.searchText)
    }

    @Test
    fun aChoiceWinsOverTheClassifierAndKeepsTheAutomaticValues() {
        val automatic = snapshot.titles()
        val choice = ClassificationChoice(GameSystem.other, ProductLine.Maps)
        val title = snapshot.copy(choices = mapOf(sku to choice)).titles(automatic).first()

        assertEquals(GameSystem.other, title.classification.gameSystem)
        assertEquals(ProductLine.Maps, title.classification.productLine)
        assertEquals(7, title.classification.number)
        assertEquals(automatic.first().classification, title.automaticClassification)
        assertEquals(choice, title.choice)
        assertTrue("maps" in title.searchText)
    }

    @Test
    fun aChoiceOfOnlyTheTypeKeepsTheAutomaticGame() {
        val choice = ClassificationChoice().choosing(ProductLine.Other)
        val title = snapshot.copy(choices = mapOf(sku to choice)).titles().first()

        assertEquals(ProductLine.Other, title.classification.productLine)
        assertEquals(title.automaticClassification.gameSystem, title.classification.gameSystem)
    }

    @Test
    fun aLaterVersionsTypeStaysWithItsTitle() {
        val choice = Json.decodeFromString<ClassificationChoice>("""{"productLine":"hologram"}""")
        val title = snapshot.copy(choices = mapOf(sku to choice)).titles().first()

        assertEquals(ProductLine.Bounty, title.classification.productLine)
        assertEquals("""{"productLine":"hologram"}""", Json.encodeToString(title.choice))
    }

    @Test
    fun unchangedTitlesAreUsedAgainWhateverTheOrderOfTheirPackages() {
        val twoEditions = snapshot.copy(
            entitlements = snapshot.entitlements + Fixtures.entitlement("Cleanup Duty - Maps", sku = sku)
        )
        val previous = twoEditions.titles()
        val rebuilt = twoEditions.copy(entitlements = twoEditions.entitlements.reversed()).titles(previous)

        assertSame(previous[0], rebuilt.single { it.id == sku })
        assertSame(previous[1], rebuilt.single { it.id == "PZO1E" })
    }

    @Test
    fun aChangedTitleIsMadeAnewAndTheOthersStay() {
        val previous = snapshot.titles()
        val updated = bounty.copy(dateUpdated = Instant.EPOCH)
        val changes = listOf(
            snapshot.copy(tags = mapOf(sku to listOf("Played", "Favorite"))),
            snapshot.copy(metadata = emptyMap()),
            snapshot.copy(choices = mapOf(sku to ClassificationChoice().choosing(GameSystem.other))),
            snapshot.copy(entitlements = listOf(updated) + snapshot.entitlements.drop(1)),
            snapshot.copy(entitlements = snapshot.entitlements + bounty.copy(packageID = "another"))
        )
        for (change in changes) {
            val rebuilt = change.titles(previous)
            assertNotSame(previous[0], rebuilt[0])
            assertEquals(change.titles(), rebuilt)
            assertSame(previous[1], rebuilt[1])
        }
    }

    /** A book that leaves the library and comes back has its tags and its chosen type again. */
    @Test
    fun tagsAndChoicesOfAMissingTitleWaitForIt() {
        val choice = ClassificationChoice().choosing(ProductLine.Maps)
        val full = snapshot.copy(choices = mapOf(sku to choice))
        val without = full.copy(entitlements = full.entitlements.drop(1))
        val remaining = without.titles(full.titles())

        assertEquals(listOf("PZO1E"), remaining.map { it.id })
        assertEquals(full.tags to full.choices, without.tags to without.choices)
        val returned = without.copy(entitlements = full.entitlements).titles(remaining).first()
        assertEquals(listOf("Played") to choice, returned.tags to returned.choice)
    }

    /** Swift compares text by what it shows, however its accents are written. */
    @Test
    fun aTitleMatchesItsEditionWithAccentsWrittenAnotherWay() {
        val title = titleOf(
            Fixtures.entitlement("Caf\u00E9 Maps PDF", sku = "PZO1E", productName = "Cafe\u0301 PDF")
        )
        assertEquals("Cafe\u0301", title.title)
        // One mark too many is counted off, as in the Apple app.
        assertEquals("aps", title.editions.single().label)
    }

    @Test
    fun anEditionThatNamesItsKindIsNotLabeledTwice() {
        val title = titleOf(
            Fixtures.entitlement("Sample Book Single File (updated)", sku = "PZO1E", productName = "Sample Book")
        )
        assertEquals("Single File (updated)", title.editions.single().label)
    }

    @Test
    fun theShortestNameIsTheTitleWhenPaizoGivesNone() {
        val title = titleOf(
            Fixtures.entitlement("Sample Book Maps", sku = "PZO1E"),
            // Longer in code units, shorter to a reader.
            Fixtures.entitlement("Sample Boo\u0301\u0302\u0303\u0304\u0305k", sku = "PZO1E")
        )
        assertEquals("Sample Boo\u0301\u0302\u0303\u0304\u0305k", title.title)
    }
}
