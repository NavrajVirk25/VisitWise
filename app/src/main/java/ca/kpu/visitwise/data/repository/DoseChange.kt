package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.local.DoseLog

/** What the patient just did to a dose. */
enum class DoseChangeType {
    MARKED_TAKEN,
    MARKED_SKIPPED,

    /** An existing taken or skipped log was removed. */
    CLEARED,
}

/**
 * One dose change, kept so the screen can confirm it in a Snackbar and offer Undo.
 *
 * @property medicationName Name shown in the confirmation message.
 * @property log For a mark, the log that was saved; for [DoseChangeType.CLEARED], the log that
 * was removed, so Undo can put it back exactly as it was.
 */
data class DoseChange(
    val type: DoseChangeType,
    val medicationName: String,
    val log: DoseLog,
)
