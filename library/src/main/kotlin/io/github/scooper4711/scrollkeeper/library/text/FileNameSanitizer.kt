package io.github.scooper4711.scrollkeeper.library.text

import java.text.BreakIterator
import java.util.Locale

/** Turns titles into names that are safe to use as file or folder names. */
object FileNameSanitizer {
    const val MAXIMUM_LENGTH = 120

    private const val FORBIDDEN = "/\\:?%*|\"<>"

    fun sanitize(name: String, maximumLength: Int = MAXIMUM_LENGTH): String {
        val cleaned = buildString {
            name.codePoints().forEach { appendCodePoint(if (isForbidden(it)) '-'.code else it) }
        }
        val collapsed = cleaned.split(' ').filter { it.isNotEmpty() }.joinToString(" ")
        val trimmed = collapsed.trim(' ', '.')
        return if (trimmed.isEmpty()) "Untitled" else cut(trimmed, maximumLength)
    }

    /** The control characters are Foundation's: the invisible formatting ones, such as a soft hyphen, too. */
    private fun isForbidden(codePoint: Int): Boolean = when (Character.getType(codePoint)) {
        Character.CONTROL.toInt(), Character.FORMAT.toInt() -> true
        else -> codePoint < Char.MAX_VALUE.code && codePoint.toChar() in FORBIDDEN
    }

    /** The first `length` characters as people count them, so that no letter loses its accent. */
    private fun cut(text: String, length: Int): String {
        val characters = BreakIterator.getCharacterInstance(Locale.ROOT)
        characters.setText(text)
        val end = characters.next(length)
        return if (end == BreakIterator.DONE) text else text.substring(0, end)
    }
}
