package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.models.GameSystem
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import kotlin.test.Test
import kotlin.test.assertEquals

/** The game of a title only DriveThruRPG sells, which names its rule systems in the brand. */
class RuleSystemGameTest {
    private fun game(brand: String, title: String = "Some Book", sku: String = "dtrpg-1"): GameSystem =
        Classifier.classify(ClassificationInput(title, sku, ProductMetadata(sku = sku, brand = brand))).gameSystem

    @Test
    fun aDriveThruRPGTitleTakesItsFirstRuleSystem() {
        assertEquals("Savage Worlds", game("Savage Worlds").label)
        assertEquals("Year Zero Engine", game("Year Zero Engine / Vaesen").label)
        assertEquals(GameSystem.other, game(""))
    }

    @Test
    fun anotherGamesEditionIsNotPathfinders() {
        assertEquals("RuneQuest 2E", game("RuneQuest 2E").label)
        assertEquals(GameSystem.pathfinder2, game("Pathfinder 2E Core"))
        assertEquals(GameSystem.starfinder1, game("Starfinder 1E / Traveller 2E"))
        assertEquals(GameSystem.starfinder1, game("Traveller 2E / Starfinder 1E"))
        assertEquals(GameSystem.pathfinder2, game("D&D 5E / Pathfinder 2E"))
        assertEquals(GameSystem.pathfinder2, game("Pathfinder 2E / D&D 5E"))
    }

    @Test
    fun theRuleSystemBeatsTheTitleUnlessItIsPaizos() {
        for (brand in listOf("Savage Worlds", "Pathfinder / Savage Worlds", "Savage Worlds / Pathfinder")) {
            assertEquals("Savage Worlds", game(brand, "Pathfinder for Savage Worlds").label)
        }
        assertEquals(GameSystem.pathfinder2, game("Pathfinder", "Second Edition Monsters"))
        assertEquals(GameSystem.pathfinder1, game("Pathfinder", "Some Monsters"))
        assertEquals(GameSystem.starfinder1, game("Starfinder", "Some Ships"))
        assertEquals(GameSystem.starfinder1, game("", "Starfinder Ships"))
    }

    @Test
    fun aPaizoTitlesBrandIsNeverAGame() {
        assertEquals(GameSystem.other, game("Paizo Merchandise", sku = "PZO9999"))
    }

    /** Swift's `Int` reads no other script's digits, though the pattern matches them. */
    @Test
    fun aVolumeInOtherDigitsIsNoNumber() {
        val title = "Pathfinder Adventure Path #\u0661\u0664\u0665: Sample (Campaign 1 of 6)"
        val result = Classifier.classify(ClassificationInput(title, ""))
        assertEquals(null, result.number)
        assertEquals("Campaign", result.series)
        assertEquals(GameSystem.pathfinder1, result.gameSystem)
    }
}
