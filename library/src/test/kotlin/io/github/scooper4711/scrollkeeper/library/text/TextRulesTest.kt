package io.github.scooper4711.scrollkeeper.library.text

import kotlin.test.Test
import kotlin.test.assertEquals

/** File names, descriptions and edition kinds; the table of rule cases has the titles. */
class TextRulesTest {
    @Test
    fun replacesForbiddenCharacters() {
        assertEquals("Scenario #2-05- File-Corrupted-", FileNameSanitizer.sanitize("Scenario #2-05: File/Corrupted?"))
        assertEquals("a-b-c-d-e", FileNameSanitizer.sanitize("a\tb\u00ADc\u200Dd\uFEFFe"))
        assertEquals("H\u00E2rn\u00A0\uD83C\uDFB2", FileNameSanitizer.sanitize("H\u00E2rn\u00A0\uD83C\uDFB2"))
    }

    @Test
    fun collapsesSpacesAndTrimsDots() {
        assertEquals("A B", FileNameSanitizer.sanitize("  A   B ."))
        assertEquals("Untitled", FileNameSanitizer.sanitize(" . "))
    }

    @Test
    fun limitsTheLengthWithoutBreakingACharacter() {
        val limit = FileNameSanitizer.MAXIMUM_LENGTH
        assertEquals("a".repeat(limit), FileNameSanitizer.sanitize("a".repeat(300)))
        assertEquals("e\u0301".repeat(limit), FileNameSanitizer.sanitize("e\u0301".repeat(limit + 1)))
        assertEquals("e\u0301".repeat(limit), FileNameSanitizer.sanitize("e\u0301".repeat(limit)))
    }

    @Test
    fun readsPlainTextFromHTML() {
        val html = "<div>One</div>\n\n\n<div>Two &lt;3&gt; &amp;lt;</div>"
        assertEquals("One\n\nTwo <3> &lt;", HTMLText.plain(html))
        assertEquals("A \u201Cb\u201D\nc", HTMLText.plain("\u2028<p>A&nbsp;\u00A0 &ldquo;b&rdquo; <BR/>\t<i>c</i></p>"))
    }

    @Test
    fun detectsEditionKindsWhateverTheSpelling() {
        assertEquals("Lite File per Chapter", TitleNormalizer.editionKind("Book - LITE File per Chatper", "zip").label)
        assertEquals("ePub", TitleNormalizer.editionKind("Novel", "epub").label)
    }
}
