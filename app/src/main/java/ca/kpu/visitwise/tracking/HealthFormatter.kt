package ca.kpu.visitwise.tracking

import android.content.Context
import android.text.format.DateFormat
import ca.kpu.visitwise.R
import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Turns health log values into the text the health screens show, in the device's language and
 * with its 12- or 24-hour clock setting.
 *
 * Lives in the UI layer, not in a ViewModel, because it needs a Context to read string
 * resources and the clock setting.
 */
class HealthFormatter(private val context: Context) {

    private val locale: Locale = Locale.getDefault()

    private val is24Hour: Boolean = DateFormat.is24HourFormat(context)

    /** A reading with its unit, such as "128/82 mmHg" or "37.2 °C"; a symptom's description. */
    fun value(entry: HealthEntry): String =
        if (entry.type == HealthEntryType.SYMPTOM) {
            entry.text.orEmpty()
        } else {
            reading(entry.type, entry.value, entry.secondaryValue)
        }

    /** The entry as one line for the summary card, adding the severity for a symptom. */
    fun latest(entry: HealthEntry): String {
        val severity = entry.severity
        if (entry.type != HealthEntryType.SYMPTOM || severity == null) return value(entry)
        return context.getString(R.string.health_symptom_with_severity, entry.text.orEmpty(), severity)
    }

    /** "Severity 8 of 10". */
    fun severity(severity: Int): String = context.getString(R.string.health_severity, severity)

    /** "7-day average: 128/82 mmHg", or "7-day average severity: 5.5 of 10" for symptoms. */
    fun average(type: HealthEntryType, average: HealthAverage): String =
        if (type == HealthEntryType.SYMPTOM) {
            context.getString(R.string.health_summary_average_severity, number(average.value, textFor(type).decimals))
        } else {
            context.getString(R.string.health_summary_average, reading(type, average.value, average.secondaryValue))
        }

    /** When an entry was recorded, such as "Nov 4, 8:30 AM", adding the year when it is not this year. */
    fun dateTime(instant: Instant): String {
        val dateTime = instant.atZone(ZoneId.systemDefault())
        val dateSkeleton = if (dateTime.year == LocalDate.now().year) SKELETON_MONTH_DAY else SKELETON_MONTH_DAY_YEAR
        return dateTime.format(pattern(dateSkeleton + timeSkeleton()))
    }

    /** A full date such as "Nov 4, 2026", for the add form's date field. */
    fun date(date: LocalDate): String =
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))

    /** A time such as "8:30 AM", or "08:30" when the phone uses the 24-hour clock. */
    fun time(time: LocalTime): String = time.format(pattern(timeSkeleton()))

    /** A form limit such as "2" or "37.5", for error messages. */
    fun limit(value: Double): String = number(value, MAX_LIMIT_DECIMALS)

    /** "128/82 mmHg" for blood pressure, "72 bpm" for one number. */
    private fun reading(type: HealthEntryType, value: Double?, secondaryValue: Double?): String {
        val text = textFor(type)
        val main = number(value ?: return "", text.decimals)
        val numbers = if (secondaryValue == null) {
            main
        } else {
            context.getString(R.string.health_value_pair, main, number(secondaryValue, text.decimals))
        }
        val unit = text.unit ?: return numbers
        return context.getString(R.string.health_value_with_unit, numbers, context.getString(unit))
    }

    /** [value] in the device's number format, rounded to at most [decimals] places. */
    private fun number(value: Double, decimals: Int): String =
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = decimals }.format(value)

    private fun timeSkeleton(): String = if (is24Hour) SKELETON_24_HOUR else SKELETON_12_HOUR

    /** The language's own layout for the fields in [skeleton], for example "MMM d, h:mm a". */
    private fun pattern(skeleton: String): DateTimeFormatter =
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)

    private companion object {
        /** Hour and minute with AM/PM. */
        const val SKELETON_12_HOUR = "hm"

        /** Hour (00 to 23) and minute. */
        const val SKELETON_24_HOUR = "Hm"

        /** Short month and day, for example "Nov 4". */
        const val SKELETON_MONTH_DAY = "MMMd"

        /** Short month, day and year, for example "Nov 4, 2025". */
        const val SKELETON_MONTH_DAY_YEAR = "yMMMd"

        /** Enough for every limit in [HealthInputLimits]. */
        const val MAX_LIMIT_DECIMALS = 1
    }
}
