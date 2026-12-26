package io.github.scooper4711.scrollkeeper.library.text

/** Plain text from a product description written in HTML: tags dropped, entities read, blank space tidied. */
internal object HTMLText {
    private val lineBreak = TextPattern("""<br\s*/?>|</p>|</div>|</li>|</h\d>""")
    private val tag = TextPattern("<[^>]*>")
    private val spaces = TextPattern("""[ \t\u00A0]+""")
    private val blankLines = TextPattern("""\n{3,}""")

    /** `&amp;` last, so that `&amp;lt;` becomes `&lt;` and not `<`. */
    private val entities = listOf(
        "&nbsp;" to " ", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&#39;" to "'", "&rsquo;" to "\u2019",
        "&lsquo;" to "\u2018", "&ldquo;" to "\u201C", "&rdquo;" to "\u201D", "&ndash;" to "\u2013",
        "&mdash;" to "\u2014", "&hellip;" to "\u2026", "&amp;" to "&"
    )

    fun plain(html: String): String {
        val untagged = tag.removingMatches(lineBreak.replacingMatches(html, "\n"))
        val decoded = entities.fold(untagged) { text, (entity, character) -> text.replace(entity, character) }
        val lines = decoded.split("\n").map { spaces.replacingMatches(it, " ").trimmedSpaces() }
        return blankLines.replacingMatches(lines.joinToString("\n"), "\n\n").trimmedBlanks()
    }
}
