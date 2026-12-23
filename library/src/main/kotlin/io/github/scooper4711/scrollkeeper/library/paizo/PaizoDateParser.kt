package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.text.TextPattern
import io.github.scooper4711.scrollkeeper.library.text.trimmedBlanks
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Parses the date formats found in library data. Read by pattern and not with a `DateTimeFormatter`, which is
 * stricter than the Apple app's: that one takes one digit for two, more spaces, and a weekday that doesn't fit.
 */
internal object PaizoDateParser {
    private const val TIME = "([0-9]{1,2}):([0-9]{1,2})"
    private val zoned = TextPattern(
        """^\s*[a-z]+\s+([a-z]+)\s+([0-9]{1,2})\s+([0-9]{1,4})\s+$TIME:([0-9]{1,2})""" +
            """\s+GMT(Z|[+-][0-9]{2}:?[0-9]{2})\s*$"""
    )
    private val yearFirst = TextPattern(
        """^\s*([0-9]{1,4})[-/]([0-9]{1,2})[-/]([0-9]{1,2})\s+$TIME:([0-9]{1,2})\s*$"""
    )
    private val monthFirst = TextPattern("""^\s*([0-9]{1,2})[-/]([0-9]{1,2})[-/]([0-9]{1,4})\s+$TIME\s*$""")
    private val releaseMoment = TextPattern(
        """^([0-9]{1,2})[-/]([0-9]{1,2})[-/]([0-9]{1,4})\s+$TIME:([0-9]{1,2})\s+(AM|PM)$"""
    )
    private val releaseDate = TextPattern("""^([0-9]{1,2})[-/]([0-9]{1,2})[-/]([0-9]{1,4})$""")

    private val months = listOf(
        "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november",
        "december"
    )
    private const val SHORT_NAME = 3
    private const val HALF_DAY = 12
    private val paizosOffices = ZoneId.of("America/Los_Angeles")

    /**
     * Parses `Wed Sep 02 2026 20:52:57 GMT+0000 (Coordinated Universal Time)`, `2024-11-08 09:45:21` and
     * `8/25/2022 15:22`; null for anything else. Dates without a zone are read as UTC.
     */
    fun parse(text: String): Instant? {
        val withoutZoneName = text.substringBefore(" (")
        return parseZoned(withoutZoneName) ?: parseYearFirst(withoutZoneName) ?: parseMonthFirst(withoutZoneName)
    }

    /**
     * Parses the storefront's "Release Date" field, `6/26/2024 7:00:00 AM` or `8/4/2011`, to the calendar day of
     * release, returned as noon UTC of that day.
     *
     * Values with a time are midnight at Paizo's offices given in UTC, so the day is read in Pacific time. Storing
     * noon UTC lets the day be shown the same in every time zone.
     */
    fun parseReleaseDay(text: String): Instant? {
        val value = text.trimmedBlanks()
        val day = parseReleaseMoment(value)?.atZone(paizosOffices)?.toLocalDate() ?: parseReleaseDate(value)
        return day?.atTime(LocalTime.NOON)?.toInstant(ZoneOffset.UTC)
    }

    private fun parseZoned(text: String): Instant? = read(zoned, text) { fields ->
        val name = fields[0].lowercase()
        val month = months.indexOfFirst { it == name || it.take(SHORT_NAME) == name } + 1
        val numbers = fields.subList(1, fields.size - 1).map(String::toInt)
        val date = LocalDate.of(numbers[1], month, numbers[0])
        date.atTime(numbers[2], numbers[3], numbers[4]).toInstant(ZoneOffset.of(fields.last().uppercase()))
    }

    private fun parseYearFirst(text: String): Instant? = read(yearFirst, text) { fields ->
        val numbers = fields.map(String::toInt)
        LocalDate.of(numbers[0], numbers[1], numbers[2]).atTime(numbers[3], numbers[4], numbers[5]).inUTC()
    }

    private fun parseMonthFirst(text: String): Instant? = read(monthFirst, text) { fields ->
        val numbers = fields.map(String::toInt)
        dayOf(numbers).atTime(numbers[3], numbers[4]).inUTC()
    }

    private fun parseReleaseMoment(text: String): Instant? = read(releaseMoment, text) { fields ->
        val numbers = fields.dropLast(1).map(String::toInt)
        if (numbers[3] > HALF_DAY) throw DateTimeException("Hour ${numbers[3]} of a half day")
        val afternoon = if (fields.last().equals("PM", ignoreCase = true)) HALF_DAY else 0
        dayOf(numbers).atTime(numbers[3] % HALF_DAY + afternoon, numbers[4], numbers[5]).inUTC()
    }

    private fun parseReleaseDate(text: String): LocalDate? =
        read(releaseDate, text) { fields -> dayOf(fields.map(String::toInt)) }

    /** The day of month, day and year, in that order. */
    private fun dayOf(numbers: List<Int>): LocalDate = LocalDate.of(numbers[2], numbers[0], numbers[1])

    private fun LocalDateTime.inUTC(): Instant = toInstant(ZoneOffset.UTC)

    /** What `make` gives for the pattern's fields; null when the text doesn't fit, or names a day that isn't one. */
    private fun <Result> read(pattern: TextPattern, text: String, make: (List<String>) -> Result): Result? {
        val captures = pattern.captures(text)
        if (captures.isEmpty()) return null
        return try {
            make(captures.drop(1))
        } catch (_: DateTimeException) {
            null
        }
    }
}
