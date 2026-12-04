package ca.kpu.visitwise.visits

import ca.kpu.visitwise.data.local.VisitStatus
import java.time.LocalDate

/** The visit form fields that [validateVisitInput] can reject. */
enum class VisitField {
    DATE,
    REASON,
    DOCTOR_NAME,
    NOTES,
    TRANSCRIPT,
}

/** Why the text of a question or follow-up was rejected. */
enum class ItemTextError {
    /** Nothing but spaces was typed. */
    BLANK,

    /** Longer than [VisitInputLimits.ITEM_TEXT_MAX_LENGTH] characters. */
    TOO_LONG,
}

/**
 * The longest text each visit field accepts. The layouts show the same limits as character
 * counters, so the user sees them before saving.
 */
object VisitInputLimits {
    /** Reason for the visit, for example "Blood pressure check". */
    const val REASON_MAX_LENGTH = 200

    const val DOCTOR_NAME_MAX_LENGTH = 100

    /** The patient's own notes. Generous, since notes from a long visit can run to pages. */
    const val NOTES_MAX_LENGTH = 10_000

    /**
     * The visit's transcript: roughly 40 minutes of conversation. The draft, transcript
     * included, is kept in the screen's saved state, which Android limits in size, so the
     * transcript cannot be unlimited.
     */
    const val TRANSCRIPT_MAX_LENGTH = 30_000

    /** One question or follow-up. */
    const val ITEM_TEXT_MAX_LENGTH = 500
}

/**
 * Checks the details of a visit and returns the fields that are not valid. An empty set means
 * the input can be saved. Text is checked after trimming spaces from both ends.
 *
 * Rules: a date is required; a [VisitStatus.COMPLETED] visit cannot be after [today] (it has
 * already happened) and a [VisitStatus.PLANNED] visit cannot be before [today] (it is still to
 * come); a reason is required; and every text field must fit its [VisitInputLimits] length.
 */
fun validateVisitInput(
    status: VisitStatus,
    date: LocalDate?,
    reason: String,
    today: LocalDate,
    doctorName: String = "",
    notes: String = "",
    transcript: String = "",
): Set<VisitField> {
    val invalid = mutableSetOf<VisitField>()
    if (date == null || !isAllowedDate(status, date, today)) {
        invalid += VisitField.DATE
    }
    val trimmedReason = reason.trim()
    if (trimmedReason.isEmpty() || trimmedReason.length > VisitInputLimits.REASON_MAX_LENGTH) {
        invalid += VisitField.REASON
    }
    if (doctorName.trim().length > VisitInputLimits.DOCTOR_NAME_MAX_LENGTH) {
        invalid += VisitField.DOCTOR_NAME
    }
    if (notes.trim().length > VisitInputLimits.NOTES_MAX_LENGTH) {
        invalid += VisitField.NOTES
    }
    if (transcript.trim().length > VisitInputLimits.TRANSCRIPT_MAX_LENGTH) {
        invalid += VisitField.TRANSCRIPT
    }
    return invalid
}

/** Checks a question for the doctor; returns why it is not valid, or null if it can be saved. */
fun validateQuestion(text: String): ItemTextError? = validateItemText(text)

/** Checks a follow-up's text; returns why it is not valid, or null if it can be saved. */
fun validateFollowUp(text: String): ItemTextError? = validateItemText(text)

/**
 * Questions and follow-ups follow the same rule: required, and at most
 * [VisitInputLimits.ITEM_TEXT_MAX_LENGTH] characters once trimmed.
 */
private fun validateItemText(text: String): ItemTextError? {
    val trimmed = text.trim()
    return when {
        trimmed.isEmpty() -> ItemTextError.BLANK
        trimmed.length > VisitInputLimits.ITEM_TEXT_MAX_LENGTH -> ItemTextError.TOO_LONG
        else -> null
    }
}

private fun isAllowedDate(status: VisitStatus, date: LocalDate, today: LocalDate): Boolean =
    when (status) {
        VisitStatus.COMPLETED -> !date.isAfter(today)
        VisitStatus.PLANNED -> !date.isBefore(today)
    }
