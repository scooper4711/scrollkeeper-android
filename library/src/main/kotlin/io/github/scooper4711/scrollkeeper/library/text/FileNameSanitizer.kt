package io.github.scooper4711.scrollkeeper.library.text

/** Turns titles into names that are safe to use as file or folder names. */
internal object FileNameSanitizer {
    const val MAXIMUM_LENGTH = 120
    private const val FORBIDDEN = "/\\:?%*|\"<>"

    fun sanitize(name: String): String {
        val cleaned = name.codePointTexts().joinToString("") { if (isForbidden(it)) "-" else it }
        val collapsed = cleaned.split(' ').filter(String::isNotEmpty).joinToString(" ")
        val trimmed = collapsed.trim(' ', '.')
        return if (trimmed.isEmpty()) "Untitled" else trimmed.firstCharacters(MAXIMUM_LENGTH)
    }

    /** The invisible formatting characters count as control characters too, as in Foundation. */
    private fun isForbidden(character: String): Boolean {
        val type = Character.getType(character.codePointAt(0)).toByte()
        return character in FORBIDDEN || type == Character.CONTROL || type == Character.FORMAT
    }
}
