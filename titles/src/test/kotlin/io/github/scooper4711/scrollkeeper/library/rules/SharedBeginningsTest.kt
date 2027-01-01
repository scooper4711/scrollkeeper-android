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
    fun aScenarioNumberEndsTheBeginningWithoutANumberSign() {
        val numbered = (1..4).map { "Atlas Guild 1-$it: Part" }
        val rests = listOf("0-1: Sea", "10-00: City", "2B-1 - Feast", "4-P1: Market", "3-P: Tide", "0-0A: Sky", "2-3")
        for (rest in rests) {
            val title = "Atlas Guild $rest"
            assertEquals(TitleParts("Atlas Guild", rest), SharedBeginnings(numbered + title).parts(title))
        }
    }

    @Test
    fun anotherNumberStaysInTheBeginning() {
        for (number in listOf("2-Pack", "5-Room", "3-in-1", "2 - Two", "12", "3-d", "2b-1")) {
            val titles = (1..5).map { "Atlas $number Maps: Part $it" }
            assertEquals(TitleParts("Atlas $number Maps", "Part 1"), SharedBeginnings(titles).parts(titles[0]))
        }
    }

    @Test
    fun aTitleWithoutTwoSidesOrFromElsewhereStaysWhole() {
        val beginnings = SharedBeginnings(maps + listOf("Atlas Flip-Mat: ", ": Quarry", "Atlas"))
        for (title in maps + listOf("Atlas Flip-Mat: ", ": Quarry", "Atlas", "Unknown: Title")) {
            assertEquals(TitleParts("", title), beginnings.parts(title))
        }
    }
}
