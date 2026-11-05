package ca.kpu.visitwise.medications

import android.view.View
import androidx.annotation.StringRes
import ca.kpu.visitwise.R
import ca.kpu.visitwise.data.repository.DoseChange
import ca.kpu.visitwise.data.repository.DoseChangeType
import com.google.android.material.snackbar.Snackbar

/**
 * Confirms [change] in a Snackbar with an Undo button that calls [onUndo]. Shared by Home and
 * the medication list so both word the confirmation the same way.
 *
 * @param parent A view in the screen; Snackbar finds the CoordinatorLayout above it.
 * @param anchor A view the Snackbar should sit above, such as a floating button, or null.
 */
fun showDoseChangeSnackbar(
    parent: View,
    change: DoseChange,
    anchor: View?,
    onUndo: (DoseChange) -> Unit,
) {
    val message = parent.context.getString(messageFor(change.type), change.medicationName)
    Snackbar.make(parent, message, Snackbar.LENGTH_LONG)
        .setAction(R.string.action_undo) { onUndo(change) }
        .setAnchorView(anchor)
        .show()
}

@StringRes
private fun messageFor(type: DoseChangeType): Int = when (type) {
    DoseChangeType.MARKED_TAKEN -> R.string.dose_change_taken
    DoseChangeType.MARKED_SKIPPED -> R.string.dose_change_skipped
    DoseChangeType.CLEARED -> R.string.dose_change_cleared
}
