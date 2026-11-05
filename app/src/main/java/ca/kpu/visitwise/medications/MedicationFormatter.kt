package ca.kpu.visitwise.medications

import android.content.Context
import android.icu.text.ListFormatter
import android.text.format.DateFormat
import ca.kpu.visitwise.R
import ca.kpu.visitwise.data.local.Medication
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Turns medication values into the text the medication screens show, in the device's
 * language and with its 12- or 24-hour clock setting.
 *
 * Lives in the UI layer, not in a ViewModel, because it needs a Context to read string
 * resources and the clock setting.
 */
class MedicationFormatter(private val context: Context) {

    private val locale: Locale = Locale.getDefault()

    private val timeFormatter: DateTimeFormatter = run {
        val skeleton = if (DateFormat.is24HourFormat(context)) SKELETON_24_HOUR else SKELETON_12_HOUR
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
    }

    private val amountFormat: NumberFormat = NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = MAX_AMOUNT_DECIMALS
    }

    /** Joins items the way the language does, for example "A, B and C" in English. */
    private val listFormatter: ListFormatter = ListFormatter.getInstance(locale)

    /** The name, followed by the strength when there is one, for example "Metformin 500 mg". */
    fun title(medication: Medication): String {
        val strength = medication.strength ?: return medication.name
        return context.getString(R.string.medication_name_with_strength, medication.name, strength)
    }

    /** One line describing the dose, for example "2 tablets, twice a day at 8:00 AM and 8:00 PM". */
    fun doseSummary(medication: Medication): String =
        context.getString(
            R.string.medication_dose_summary,
            doseAmount(medication),
            frequency(medication.dosesPerDay),
            listFormatter.format(medication.doseTimes.map(::doseTime)),
        )

    /** A dose time such as "8:00 AM", or "08:00" when the phone uses the 24-hour clock. */
    fun doseTime(time: LocalTime): String = time.format(timeFormatter)

    /** The time of day of [instant] in the phone's time zone, formatted like [doseTime]. */
    fun doseTime(instant: Instant): String = doseTime(instant.atZone(ZoneId.systemDefault()).toLocalTime())

    /** The amount taken each time with its unit, for example "2 tablets". */
    fun doseAmount(medication: Medication): String = doseAmount(medication.doseAmount, medication.doseUnit)

    /** "Refill by Nov 24", adding the year only when the date is not in the current year. */
    fun refillBy(date: LocalDate): String = context.getString(R.string.medication_refill_by, shortDate(date))

    /** A short date such as "Nov 24", adding the year only when it is not the current year. */
    fun shortDate(date: LocalDate): String {
        val skeleton = if (date.year == LocalDate.now().year) SKELETON_MONTH_DAY else SKELETON_MONTH_DAY_YEAR
        val formatter = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
        return date.format(formatter)
    }

    /** A full date such as "Nov 4, 2026", used for the start date. */
    fun date(date: LocalDate): String =
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))

    /**
     * An amount with its unit, for example "1 tablet", "2.5 mL". A unit that is not one of
     * [DoseUnit] (such as one from an older version) is shown as saved.
     */
    private fun doseAmount(amount: Double, unitKey: String): String {
        val number = amountFormat.format(amount)
        val unit = DoseUnit.fromStorageKey(unitKey)
            ?: return context.getString(R.string.medication_amount_with_unit, number, unitKey)
        return context.resources.getQuantityString(unit.amountRes, pluralCount(amount), number)
    }

    /** "once a day", "twice a day", "3 times a day" and so on. */
    private fun frequency(dosesPerDay: Int): String =
        context.resources.getStringArray(R.array.dose_frequency_phrases).getOrNull(dosesPerDay - 1)
            ?: context.resources.getQuantityString(R.plurals.dose_frequency_fallback, dosesPerDay, dosesPerDay)

    /**
     * The count Android uses to pick a plural form. It only takes whole numbers, and English
     * uses the plural for any fraction ("0.5 tablets", "1.5 tablets"), so a fraction is passed
     * as a count that also picks the plural.
     */
    private fun pluralCount(amount: Double): Int =
        if (amount % 1.0 == 0.0) amount.toInt() else FRACTION_PLURAL_COUNT

    private companion object {
        /** Hour and minute with AM/PM, laid out for the language. */
        const val SKELETON_12_HOUR = "hm"

        /** Hour (00 to 23) and minute, laid out for the language. */
        const val SKELETON_24_HOUR = "Hm"

        /** Short month and day, for example "Nov 24". */
        const val SKELETON_MONTH_DAY = "MMMd"

        /** Short month, day and year, for example "Nov 24, 2027". */
        const val SKELETON_MONTH_DAY_YEAR = "yMMMd"

        /** Dose amounts such as 0.25 need two decimals; more would only be noise. */
        const val MAX_AMOUNT_DECIMALS = 2

        /** Any whole number above 1 selects the plural form in English. */
        const val FRACTION_PLURAL_COUNT = 2
    }
}
