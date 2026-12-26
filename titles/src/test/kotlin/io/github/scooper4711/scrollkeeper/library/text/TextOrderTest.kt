package io.github.scooper4711.scrollkeeper.library.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The expected answers are Foundation's: `folding` and, in English, `localizedStandardCompare`. */
class TextOrderTest {
    @Test
    fun spellingsOfOneNameFoldAlike() {
        val folded = mapOf(
            "  Savage \u00A0 WORLDS " to "savage worlds", "Caf\u00E9" to "cafe", "Cafe\u0301" to "cafe",
            "\uFF21\uFF12" to "a2", "Stra\u00DFe" to "strasse", "\uFB01n" to "fin", "\u0130zmir" to "izmir",
            "\u03A3\u03C2" to "\u03C3\u03C3", "\u0439" to "\u0438", "\u00D8" to "\u00F8", "\u30AC" to "\u30AC",
            " " to ""
        )
        for ((text, expected) in folded) assertEquals(expected, TextOrder.fold(text), text)
    }

    @Test
    fun namesStandInTheFindersOrder() {
        val names = listOf(
            "", " a", "(x)", "#1", "1", "1.5", "1.10", "a b", "a_b", "a-b", "a\u2013b", "a,b", "a;b", "a:b", "a!b",
            "a?b", "a.b", "a'b", "a\u2019b", "a\"b", "a(b", "a)b", "a[b",
            "a]b", "a{b", "a}b", "a@b", "a*b", "a/b", "a\\b",
            "a&b", "a#b", "a%b", "a`b", "a^b", "a+b", "a<b", "a=b", "a>b", "a|b", "a~b", "a\$b", "a0b", "a9b",
            "aab", "a\u00E6b", "abb", "alb", "a\u0142b", "amb", "aob", "a\u00F8b", "apb"
        )
        assertEquals(names, names.shuffled(kotlin.random.Random(1)).sortedWith(TextOrder))
    }

    @Test
    fun spellingsOfOneNameAreInOrderToo() {
        val pairs = listOf(
            "a" to "A", "Cafe" to "caf\u00E9", "caf\u00E9" to "Cafes", "A" to "a\u0301", "Fate" to "FATE",
            "FATE" to "Fate Core", "Part 2" to "Part 10", "Part 2" to "Part 02", "part 02" to "Part 2",
            "Part 02 a" to "Part 2 z", "part 2" to "Part 2b", "co-op" to "coop", "co-op" to "coops",
            "Dungeons & Dragons" to "Dungeons Crawl", "Star Wars Saga" to "Star Wars: Edge", "\u00E9a" to "eb"
        )
        for ((first, second) in pairs) {
            assertTrue(TextOrder.compare(first, second) < 0, "$first before $second")
            assertTrue(TextOrder.compare(second, first) > 0, "$second after $first")
        }
        assertEquals(0, TextOrder.compare("Vaesen", "Vaesen"))
    }
}
