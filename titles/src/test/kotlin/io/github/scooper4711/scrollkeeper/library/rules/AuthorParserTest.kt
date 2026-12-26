package io.github.scooper4711.scrollkeeper.library.rules

import kotlin.test.Test
import kotlin.test.assertEquals

class AuthorParserTest {
    @Test
    fun findsTheCreditedAuthors() {
        val authors = mapOf(
            "A Pathfinder Society adventure for 1st-2nd level characters.\nWritten by Kate Baker." to "Kate Baker",
            "Written by Rigby Bendele and Jacob W. Michaels\nScenario tags" to "Rigby Bendele and Jacob W. Michaels",
            "Written by Solomon St. John\nContent note" to "Solomon St. John",
            "Written by Hilary Moon Murphy. The following maps are used" to "Hilary Moon Murphy",
            "Chapter 1: \"Stolen Land\"\nby Tim Hitchcock\nThe adventure begins" to "Tim Hitchcock",
            "\u201CThe Ruined Clouds\u201D by Jason Keeley.\r\nAn archive of new creatures" to "Jason Keeley",
            "written by Luis Loza, Ron Lundeen, and Mikhail Rekun" to "Luis Loza, Ron Lundeen, and Mikhail Rekun",
            "by Vincent van Gogh and" to "Vincent van Gogh",
            "Written by Ben McFarland, Steven Helt.Cover Art by Someone" to "Ben McFarland, Steven Helt",
            "Written by \u00C9lodie \u00C5kesson of the Coast" to "\u00C9lodie \u00C5kesson",
            "Written by A. E\u0301l. The next sentence" to "A. E\u0301l. The"
        )
        for ((summary, expected) in authors) assertEquals(expected, AuthorParser.parse(summary), summary)
    }

    @Test
    fun ignoresTextThatIsNotACredit() {
        val summaries = listOf(
            "This map can be used by experienced GMs and novices alike.",
            "Created by cartographer Jason A. Engle",
            "Written by the kishalee",
            "A 224-page rulebook",
            ""
        )
        for (summary in summaries) assertEquals("", AuthorParser.parse(summary), summary)
    }
}
