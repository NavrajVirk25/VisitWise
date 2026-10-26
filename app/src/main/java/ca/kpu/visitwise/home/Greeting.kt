package ca.kpu.visitwise.home

import androidx.annotation.StringRes
import ca.kpu.visitwise.R

/** First hour (24-hour clock) that counts as afternoon. */
private const val AFTERNOON_START_HOUR = 12

/** First hour (24-hour clock) that counts as evening. */
private const val EVENING_START_HOUR = 18

/** Number of hours in a day; valid hours are 0 until this value. */
private const val HOURS_PER_DAY = 24

/**
 * Picks the home-screen greeting for [hourOfDay] (0 to 23, 24-hour clock).
 *
 * Returns a string resource ID rather than text, so this stays plain Kotlin that a
 * unit test can check without a Context.
 *
 * @throws IllegalArgumentException if [hourOfDay] is outside 0 to 23.
 */
@StringRes
fun greetingFor(hourOfDay: Int): Int {
    require(hourOfDay in 0 until HOURS_PER_DAY) { "hourOfDay must be 0 to 23" }
    return when {
        hourOfDay < AFTERNOON_START_HOUR -> R.string.home_greeting_morning
        hourOfDay < EVENING_START_HOUR -> R.string.home_greeting_afternoon
        else -> R.string.home_greeting_evening
    }
}
