package ca.kpu.visitwise.ai

import android.content.res.ColorStateList
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import ca.kpu.visitwise.R

/**
 * Shows [status] in this text view as words with an icon before them: a tick for a saved
 * summary, the AI sparkle when a visit is ready, a warning when there is nothing to summarise.
 * The words carry the meaning, so it never relies on colour alone. Used by the AI tab and the
 * Visits tab, so both say the same thing.
 */
fun TextView.showSummaryStatus(status: SummaryStatus) {
    val look = when (status) {
        SummaryStatus.SUMMARIZED ->
            StatusLook(R.string.ai_visit_summarized, R.drawable.ic_check_circle, R.color.teal_primary)
        SummaryStatus.READY_FROM_TRANSCRIPT ->
            StatusLook(R.string.ai_visit_ready_transcript, R.drawable.ic_auto_awesome, R.color.teal_primary)
        SummaryStatus.READY_FROM_NOTES ->
            StatusLook(R.string.ai_visit_ready_notes, R.drawable.ic_auto_awesome, R.color.teal_primary)
        SummaryStatus.NOTHING_TO_SUMMARIZE ->
            StatusLook(R.string.ai_visit_nothing, R.drawable.ic_warning, R.color.on_warning)
    }
    setText(look.textRes)
    setCompoundDrawablesRelativeWithIntrinsicBounds(look.iconRes, 0, 0, 0)
    val tint = ColorStateList.valueOf(ContextCompat.getColor(context, look.colorRes))
    TextViewCompat.setCompoundDrawableTintList(this, tint)
}

private data class StatusLook(
    @param:StringRes val textRes: Int,
    @param:DrawableRes val iconRes: Int,
    @param:ColorRes val colorRes: Int,
)
