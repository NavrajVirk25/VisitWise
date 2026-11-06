package ca.kpu.visitwise.visits

import android.content.Context
import androidx.annotation.StringRes
import ca.kpu.visitwise.R

/** The message to show under a text field that holds more than [maxLength] characters. */
fun tooLongMessage(context: Context, maxLength: Int): String =
    context.resources.getQuantityString(R.plurals.error_too_long, maxLength, maxLength)

/**
 * The message to show under a visit's reason field: "Enter the reason" when it is empty,
 * otherwise that it is too long. Shared by the record form and the plan form.
 */
fun reasonErrorMessage(context: Context, reason: String): String =
    if (reason.isBlank()) {
        context.getString(R.string.visit_error_reason)
    } else {
        tooLongMessage(context, VisitInputLimits.REASON_MAX_LENGTH)
    }

/**
 * The message to show under a question or follow-up field for [error], or null when there is
 * no error.
 *
 * @param blankMessageRes What to say when nothing was typed, which differs per field.
 */
fun itemTextErrorMessage(context: Context, error: ItemTextError?, @StringRes blankMessageRes: Int): String? =
    when (error) {
        null -> null
        ItemTextError.BLANK -> context.getString(blankMessageRes)
        ItemTextError.TOO_LONG -> tooLongMessage(context, VisitInputLimits.ITEM_TEXT_MAX_LENGTH)
    }
