package io.github.scooper4711.scrollkeeper.library.paizo

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the table of rule cases doesn't show; the expected answers are the Apple app's `DateFormatter`'s. */
class PaizoDateParserTest {
    @Test
    fun takesWhatTheAppleAppTakes() {
        val dates = mapOf(
            "Thu Sep 2 2026 20:52:57 GMT+0000" to "2026-09-02T20:52:57Z",
            "Wednesday September 02 2026 20:52:57 GMT-0730" to "2026-09-03T04:22:57Z",
            "Wed  Sep 02 2026 20:52:57 GMT+02:00 " to "2026-09-02T18:52:57Z",
            "Wed Sep 02 2026 20:52:57 GMTZ" to "2026-09-02T20:52:57Z",
            "2024-1-8\u00A09:45:5" to "2024-01-08T09:45:05Z",
            "2024/11/08 09:45:21" to "2024-11-08T09:45:21Z",
            "08/05/2022 5:02" to "2022-08-05T05:02:00Z"
        )
        for ((text, expected) in dates) assertEquals(Instant.parse(expected), PaizoDateParser.parse(text), text)
    }

    @Test
    fun refusesWhatTheAppleAppRefuses() {
        val texts = listOf(
            "Wed Sep 02 2026 20:52:57 GMT", "Wed Sept 02 2026 20:52:57 GMT+0000", "Wed Sep 31 2026 20:52:57 GMT+0000",
            "2024-11-08", "2024-11-08T09:45:21", "2024-11-08 24:00:00", "2024-11-08 09:45:21.123",
            "25/8/2022 15:22", "8/25/2022 3:22 PM", "8/25/2022 15:22:10"
        )
        for (text in texts) assertEquals(null, PaizoDateParser.parse(text), text)
    }

    @Test
    fun readsTheReleaseDayInAnySpelling() {
        val noon = Instant.parse("2024-06-26T12:00:00Z")
        for (text in listOf("6/26/2024 07:00:00 am", "6/27/2024 0:00:00\u202FAM", "06-26-2024\n")) {
            assertEquals(noon, PaizoDateParser.parseReleaseDay(text), text)
        }
        for (text in listOf("6/26/2024 13:00:00 PM", "6/26/2024 7:00:00AM", "6/26/2024 7:00", "2/29/2023")) {
            assertEquals(null, PaizoDateParser.parseReleaseDay(text), text)
        }
    }
}
