package io.github.scooper4711.scrollkeeper.library.text

import kotlin.test.Test
import kotlin.test.assertEquals

/** Ported from the Swift's `FileNameSanitizerTests`. */
class FileNameSanitizerTest {
    @Test
    fun replacesForbiddenCharacters() {
        assertEquals(
            "Scenario #2-05- File-Corrupted-", FileNameSanitizer.sanitize("Scenario #2-05: File/Corrupted?")
        )
        assertEquals("a-b-c-d-e-f-g-h-i-j", FileNameSanitizer.sanitize("a/b\\c:d?e%f*g|h\"i<j"))
    }

    @Test
    fun collapsesWhitespaceAndTrimsDots() {
        assertEquals("A B", FileNameSanitizer.sanitize("  A   B ."))
    }

    @Test
    fun neverReturnsAnEmptyName() {
        assertEquals("Untitled", FileNameSanitizer.sanitize(" . "))
        assertEquals("Untitled", FileNameSanitizer.sanitize(".."))
    }

    @Test
    fun limitsLength() {
        val long = "a".repeat(300)
        assertEquals(FileNameSanitizer.MAXIMUM_LENGTH, FileNameSanitizer.sanitize(long).length)
        assertEquals("a".repeat(120), FileNameSanitizer.sanitize("a".repeat(120)))
    }

    @Test
    fun `control and invisible characters are replaced, other letters stay`() {
        assertEquals("a-b-c-d", FileNameSanitizer.sanitize("a\nb\u00ADc\u200Bd"))
        assertEquals("\u00C9t\u00E9 \uD83D\uDC09", FileNameSanitizer.sanitize("\u00C9t\u00E9 \uD83D\uDC09"))
    }

    @Test
    fun `a character is never cut in two`() {
        val dragons = "\uD83D\uDC09".repeat(130)
        assertEquals("\uD83D\uDC09".repeat(120), FileNameSanitizer.sanitize(dragons))
        val accents = "e\u0301".repeat(130)
        assertEquals("e\u0301".repeat(120), FileNameSanitizer.sanitize(accents))
    }
}
