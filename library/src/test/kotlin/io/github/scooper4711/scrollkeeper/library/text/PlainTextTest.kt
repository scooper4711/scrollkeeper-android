package io.github.scooper4711.scrollkeeper.library.text

import kotlin.test.Test
import kotlin.test.assertEquals

/** The expected answers are Foundation's, for the same text. */
class PlainTextTest {
    @Test
    fun trimsSpacesOfAllKindsAndLineBreaksOnlyWhenAsked() {
        assertEquals("\na", "\u00A0\u200B\t\na\u2009 ".trimmedSpaces())
        assertEquals("a", "\u00A0\u200B\t\n\u000B\u0085\u2028\u2029a\r\n".trimmedBlanks())
    }

    @Test
    fun countsWhatAReaderSees() {
        assertEquals(4, "cafe\u0301".characterCount())
        assertEquals(1, "\r\n".characterCount())
        assertEquals("cafe\u0301", "cafe\u0301s".firstCharacters(4))
    }

    @Test
    fun readsNumbersInAsciiDigitsOnly() {
        assertEquals(listOf(7, 5, null, null), listOf("007", "+5", "\u0663", "").map(String::wholeNumber))
    }

    @Test
    fun lowercasesLetterByLetter() {
        assertEquals("\u03BF\u03B4\u03BF\u03C3 i\u0307", "\u039F\u0394\u039F\u03A3 \u0130".lowercased())
    }

    @Test
    fun marksAndNumbersOfAllKindsAreAlphanumeric() {
        val alphanumeric = "aZ\u0301\u0663\u00BD\u00B2\u2160_\u24B6-".filter { isLetterOrNumber(it.code) }
        assertEquals("aZ\u0301\u0663\u00BD\u00B2\u2160", alphanumeric)
    }
}
