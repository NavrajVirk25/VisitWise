package ca.kpu.visitwise.medications

import android.content.res.ColorStateList
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import ca.kpu.visitwise.R
import com.google.android.material.R as MaterialR
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors

/**
 * Shows [dose] on this chip: [timeText], an icon and colours for the dose's state, and a
 * description that tells screen-reader users the state and what a tap does.
 *
 * Taken, skipped and missed each have their own icon (check, skip, warning), so the state never
 * depends on colour alone. Upcoming and due doses look the same (clock); the description
 * still tells screen-reader users which one it is.
 *
 * Every colour is set each time because a recycled chip may still have another state's colours.
 */
fun Chip.showDose(dose: TodayDose, timeText: String) {
    text = timeText
    setChipIconResource(iconFor(dose.state))
    val contentColor = ColorStateList.valueOf(contentColorFor(dose.state))
    chipIconTint = contentColor
    setTextColor(contentColor)
    chipBackgroundColor = ColorStateList.valueOf(backgroundColorFor(dose.state))
    contentDescription = context.getString(descriptionFor(dose.state), timeText)
}

@DrawableRes
private fun iconFor(state: DoseState): Int = when (state) {
    DoseState.UPCOMING, DoseState.DUE -> R.drawable.ic_schedule
    DoseState.TAKEN -> R.drawable.ic_check
    DoseState.SKIPPED -> R.drawable.ic_skip_next
    DoseState.MISSED -> R.drawable.ic_warning
}

@StringRes
private fun descriptionFor(state: DoseState): Int = when (state) {
    DoseState.UPCOMING -> R.string.medication_dose_upcoming_description
    DoseState.DUE -> R.string.medication_dose_due_description
    DoseState.TAKEN -> R.string.medication_dose_taken_description
    DoseState.SKIPPED -> R.string.medication_dose_skipped_description
    DoseState.MISSED -> R.string.medication_dose_missed_description
}

@ColorInt
private fun Chip.backgroundColorFor(state: DoseState): Int = when (state) {
    DoseState.UPCOMING, DoseState.DUE -> themeColor(MaterialR.attr.colorSurface)
    DoseState.TAKEN -> themeColor(MaterialR.attr.colorPrimaryContainer)
    DoseState.SKIPPED -> themeColor(MaterialR.attr.colorSurfaceContainer)
    DoseState.MISSED -> resourceColor(R.color.warning_container)
}

@ColorInt
private fun Chip.contentColorFor(state: DoseState): Int = when (state) {
    DoseState.UPCOMING, DoseState.DUE -> themeColor(MaterialR.attr.colorOnSurface)
    DoseState.TAKEN -> themeColor(MaterialR.attr.colorOnPrimaryContainer)
    DoseState.SKIPPED -> themeColor(MaterialR.attr.colorOnSurfaceVariant)
    DoseState.MISSED -> resourceColor(R.color.on_warning)
}

@ColorInt
private fun Chip.themeColor(@AttrRes attr: Int): Int = MaterialColors.getColor(this, attr)

@ColorInt
private fun Chip.resourceColor(@ColorRes color: Int): Int = ContextCompat.getColor(context, color)
