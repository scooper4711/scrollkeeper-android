package io.github.scooper4711.scrollkeeper.library.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The expected answers are NSRegularExpression's, for the same patterns on the same text. */
class TextPatternTest {
    @Test
    fun capturesGroupsOrNothing() {
        val pattern = TextPattern("""#(\d+)-(\d+)""")
        assertEquals(listOf("#3-25", "3", "25"), pattern.captures("Scenario #3-25"))
        assertTrue(pattern.captures("no numbers").isEmpty())
    }

    @Test
    fun optionalGroupThatDidNotParticipateIsEmpty() {
        assertEquals(listOf("ac", ""), TextPattern("a(b)?c").captures("ac"))
    }

    @Test
    fun aReplacementIsTakenLiterally() {
        assertEquals("a\$1\\b", TextPattern("(-)").replacingMatches("a-b", "\$1\\"))
    }

    @Test
    fun aWordEndsWhereTheLettersOfAnyScriptEnd() {
        val cards = TextPattern("""\bCards\b""")
        val words = listOf("\u00E9Cards", "Cards\u00E9", "Cards\u0301", "Cards\u200Dx", "Cards_x", "a\u0301Cards")
        for (text in words) assertFalse(cards.matches(text), text)
        val cardsAlone = listOf("CARDS", "\u00BDCards", "(cards)", "\u201Ccards\u201D")
        for (text in cardsAlone) assertTrue(cards.matches(text), text)
        assertEquals(listOf("chapt\u00E9r\u0301x"), TextPattern("""cha\w+""").captures("chapt\u00E9r\u0301x-"))
    }

    @Test
    fun spacesAndDigitsAreUnicodes() {
        val spaced = TextPattern("""a\s+b""")
        val spaces = listOf("\u00A0", "\u000B", "\u0085", "\u2009", " \u3000")
        for (space in spaces) assertTrue(spaced.matches("a${space}b"))
        for (other in listOf("\u200B", "\u180E")) assertFalse(spaced.matches("a${other}b"))
        assertTrue(TextPattern("""#\d+""").matches("#\u0663"))
        assertFalse(TextPattern("""#\d+""").matches("#\u00B2"))
    }

    @Test
    fun caseIsIgnoredInLettersWithAccentsToo() {
        val setting = TextPattern("""\bH[a\u00E2]rnWorld\b""")
        assertTrue(setting.matches("H\u00C2RNWORLD"))
        assertFalse(setting.matches("Ha\u0302rnWorld"))
    }

    /** Android always knows every letter, and may refuse the flag that asks for it. */
    @Test
    fun whereTheFlagForEveryLetterIsRefusedPatternsGoWithoutIt() {
        assertEquals(PatternFlags.ANY_CASE_AND_LETTER, PatternFlags.choose { })
        assertEquals(PatternFlags.ANY_CASE, PatternFlags.choose { flags -> require(flags == PatternFlags.ANY_CASE) })
    }
}
