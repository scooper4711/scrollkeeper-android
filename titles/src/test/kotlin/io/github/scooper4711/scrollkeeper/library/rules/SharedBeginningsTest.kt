package io.github.scooper4711.scrollkeeper.library.rules

import kotlin.test.Test
import kotlin.test.assertEquals

/** The basics; the Apple app's own cases run in `library` (`RuleCaseTest`). */
class SharedBeginningsTest {
    private val maps = listOf("Cellar", "Harbor", "Mill", "Tower").map { "Atlas Flip-Mat: $it" }

    @Test
    fun fiveTitlesShareABeginningAndFourDont() {
        val bridge = "Atlas Flip-Mat: Bridge"
        assertEquals(TitleParts("", maps[0]), SharedBeginnings(maps).parts(maps[0]))
        assertEquals(TitleParts("Atlas Flip-Mat", "Cellar"), SharedBeginnings(maps + bridge).parts(maps[0]))
        assertEquals(TitleParts("Atlas Flip-Mat", "Bridge"), SharedBeginnings(maps + bridge).parts(bridge))
    }

    @Test
    fun theNumberStaysWithTheRest() {
        val path = (1..5).map { "Atlas Path #$it: Part $it" }
        assertEquals(TitleParts("Atlas Path", "#3: Part 3"), SharedBeginnings(path).parts(path[2]))
    }

    @Test
    fun aTitleWithoutTwoSidesOrFromElsewhereStaysWhole() {
        val beginnings = SharedBeginnings(maps + listOf("Atlas Flip-Mat: ", ": Quarry", "Atlas"))
        for (title in maps + listOf("Atlas Flip-Mat: ", ": Quarry", "Atlas", "Unknown: Title")) {
            assertEquals(TitleParts("", title), beginnings.parts(title))
        }
    }
}
