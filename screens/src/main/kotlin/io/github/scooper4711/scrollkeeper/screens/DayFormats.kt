package io.github.scooper4711.scrollkeeper.screens

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * How days are written, in the user's language and time zone. This module has no Android, so the app gives the device's
 * own patterns and the tests the plain ones.
 */
class DayFormats(
    private val day: DateTimeFormatter,
    private val dayAndTime: DateTimeFormatter,
    private val zone: ZoneId
) {
    /** "Sep 26, 2026". */
    fun day(moment: Instant): String = day.withZone(zone).format(moment)

    /** A day of release, which is kept as noon UTC and is the same day everywhere. */
    fun releaseDay(moment: Instant): String = day.withZone(ZoneOffset.UTC).format(moment)

    /** The day with the time. */
    fun dayAndTime(moment: Instant): String = dayAndTime.withZone(zone).format(moment)

    companion object {
        /** The formats Java knows without Android. */
        fun standard(locale: Locale = Locale.getDefault(), zone: ZoneId = ZoneId.systemDefault()) = DayFormats(
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale),
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale),
            zone
        )
    }
}
