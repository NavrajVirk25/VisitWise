package ca.kpu.visitwise.core

import android.text.format.DateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Short month and day, for example "Nov 22". */
private const val SKELETON_MONTH_DAY = "MMMd"

/** Short month, day and year, for example "Nov 22, 2027". */
private const val SKELETON_MONTH_DAY_YEAR = "yMMMd"

/**
 * A short date such as "Nov 22", adding the year only when it is not the current year.
 * The order and punctuation follow the device's language.
 */
fun shortDateText(date: LocalDate): String {
    val locale = Locale.getDefault()
    val skeleton = if (date.year == LocalDate.now().year) SKELETON_MONTH_DAY else SKELETON_MONTH_DAY_YEAR
    return date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
}

/** A date with the year, such as "Nov 22, 2026", for form fields. */
fun mediumDateText(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))

/** A date written out in full, such as "Sunday, November 22, 2026", for a screen's heading. */
fun fullDateText(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault()))
