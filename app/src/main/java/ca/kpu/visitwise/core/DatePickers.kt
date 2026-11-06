package ca.kpu.visitwise.core

import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Which days a date picker lets the user choose. */
enum class AllowedDays {
    ANY,

    /** Today and earlier, for something that has already happened. */
    UP_TO_TODAY,

    /** Today and later, for something still to come. */
    FROM_TODAY,
}

/**
 * Opens a Material date picker showing [selection] and calls [onPicked] with the day the user
 * confirms. Days outside [allowedDays] (relative to [today]) are greyed out.
 *
 * [tag] names the picker so a fast double tap cannot open a second one, and so
 * [reattachDatePicker] can find it again after rotation.
 */
fun AppCompatActivity.showDatePicker(
    tag: String,
    @StringRes titleRes: Int,
    selection: LocalDate,
    today: LocalDate,
    allowedDays: AllowedDays,
    onPicked: (LocalDate) -> Unit,
) {
    if (supportFragmentManager.findFragmentByTag(tag) != null) return
    val builder = MaterialDatePicker.Builder.datePicker()
        .setTitleText(titleRes)
        .setSelection(toPickerMillis(selection))
    constraintsFor(allowedDays, today)?.let(builder::setCalendarConstraints)
    val picker = builder.build()
    picker.addOnPositiveButtonClickListener { millis -> onPicked(fromPickerMillis(millis)) }
    picker.show(supportFragmentManager, tag)
}

/**
 * After rotation Android re-creates an open picker by itself, but not the click listener the
 * old Activity added to it. Call this from onCreate to add [onPicked] again to the picker
 * shown under [tag], if one is open.
 */
fun AppCompatActivity.reattachDatePicker(tag: String, onPicked: (LocalDate) -> Unit) {
    // The cast cannot be checked at run time (generics are erased), but showDatePicker only
    // ever shows a MaterialDatePicker<Long>.
    @Suppress("UNCHECKED_CAST")
    val picker = supportFragmentManager.findFragmentByTag(tag) as? MaterialDatePicker<Long>
    picker?.addOnPositiveButtonClickListener { millis -> onPicked(fromPickerMillis(millis)) }
}

/** Limits the calendar to the months and days [allowedDays] permits, or null for no limit. */
private fun constraintsFor(allowedDays: AllowedDays, today: LocalDate): CalendarConstraints? {
    val todayMillis = toPickerMillis(today)
    return when (allowedDays) {
        AllowedDays.ANY -> null
        AllowedDays.UP_TO_TODAY -> CalendarConstraints.Builder()
            .setEnd(todayMillis)
            .setValidator(DateValidatorPointBackward.before(todayMillis))
            .build()
        AllowedDays.FROM_TODAY -> CalendarConstraints.Builder()
            .setStart(todayMillis)
            .setValidator(DateValidatorPointForward.from(todayMillis))
            .build()
    }
}

// MaterialDatePicker represents a day as midnight UTC in milliseconds, so the conversions use
// UTC; using the phone's time zone could shift the date by one day.

private fun toPickerMillis(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun fromPickerMillis(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
