package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.models.Classification
import io.github.scooper4711.scrollkeeper.library.models.ProductLine
import io.github.scooper4711.scrollkeeper.library.models.ProductMetadata
import kotlin.test.Test
import kotlin.test.assertEquals

/** One title of each kind with a series, and where levels come from; the table of rule cases has the rest. */
class ClassifierTest {
    private fun classify(title: String, metadata: ProductMetadata = ProductMetadata.empty): Classification =
        Classifier.classify(ClassificationInput(title, metadata.sku, metadata))

    @Test
    fun aVolumeHasItsCampaignAndPart() {
        val volume = classify("Pathfinder Adventure Path #81: Shifting Sands (Mummy\u2019s Mask 3 of 6)")
        assertEquals(Triple("Mummy's Mask", 81, "3 of 6"), Triple(volume.series, volume.number, volume.part))
        val guide = classify("Pathfinder Adventure Path: War for the Crown Player\u2019s Guide")
        assertEquals("War for the Crown" to null, guide.series to guide.number)
    }

    @Test
    fun aScenarioHasItsSeasonOrYear() {
        val scenario = classify("Starfinder Society Scenario 1-12: Take the Bait")
        assertEquals(Triple("Season 1", 1, 12), Triple(scenario.series, scenario.season, scenario.number))
        assertEquals("Year 4", classify("Pathfinder Society Scenario #4-13 Second Edition").series)
        assertEquals("", classify("Pathfinder Society Intro: Year of Boundless Wonder").series)
    }

    @Test
    fun aPrintablesPackTakesItsSeasonFromTheStoresName() {
        val metadata = ProductMetadata(
            sku = "PZO14503E", name = "Pathfinder Printables Sample (Season 2) Adventure Pack 3"
        )
        val pack = classify("Sample Printables", metadata)
        assertEquals(ProductLine.Printables, pack.productLine)
        assertEquals(Triple("Sample", 2, 3), Triple(pack.series, pack.season, pack.number))
        assertEquals("", classify("Sample Printables").series)
    }

    @Test
    fun theTitleComesBeforeTheSummaryAndTheSummaryBeforeTheStartingLevel() {
        val metadata = ProductMetadata(sku = "", summary = "for 1st-level characters", startingLevel = "10-14")
        assertEquals(1..1, classify("Sample", metadata).levelRange)
        assertEquals(5..8, classify("Sample for Levels 5\u20138", metadata).levelRange)
        val noLevels = metadata.copy(summary = "levels 30-40")
        assertEquals(10..14, classify("Sample", noLevels).levelRange)
        assertEquals(null, classify("Sample", noLevels.copy(startingLevel = "9-3")).levelRange)
    }

    @Test
    fun aRangeCountsUnlessItIsAWholeCampaigns() {
        val single = "Part one is for four not-too-tidy 1st-level characters."
        val levels = mapOf(
            "For 1st to 9th level characters. $single" to 1..9,
            "For 1st to 10th level characters. $single" to 1..1,
            "For 1st to 10th level characters." to 1..10,
            "An adventure for 1st- to 20th-level characters." to 1..20,
            "An adventure for 1st - 12th level characters." to 1..12,
            "An adventure for 1 to 12 level characters." to 1..12,
            "An adventure for 4 5th-level characters." to 5..5,
            "For 1st to 12th level heroes and 3rd-level characters." to 1..12,
            "For four characters, starting at 10th level and growing until they reach 20th level." to 10..20,
            "A tower with 3 or 4 levels and a cave of 2 to 3 levels." to null
        )
        assertEquals(levels, levels.mapValues { (text, _) -> LevelRangeParser.parse(text) })
    }
}
