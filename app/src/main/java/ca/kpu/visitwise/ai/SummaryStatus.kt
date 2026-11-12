package ca.kpu.visitwise.ai

import ca.kpu.visitwise.data.local.Visit

/** Where a visit stands with its AI summary. The AI tab and the Visits tab both show it. */
enum class SummaryStatus {
    /** A checked summary is saved with the visit. */
    SUMMARIZED,

    /** Not summarised yet; the transcript can be. */
    READY_FROM_TRANSCRIPT,

    /** Not summarised yet; there is no transcript, but the patient's notes can be. */
    READY_FROM_NOTES,

    /** No summary, and neither a transcript nor notes were saved, so there is nothing to summarise. */
    NOTHING_TO_SUMMARIZE,
}

/** What the AI is given for a visit: its transcript, or the patient's notes when there is none. */
data class SummarySource(val text: String, val isTranscript: Boolean)

/** The [SummarySource] for [visit]: the transcript if there is one, else the notes, else null. */
fun summarySourceOf(visit: Visit): SummarySource? {
    visit.transcript?.takeIf { it.isNotBlank() }?.let { return SummarySource(it, isTranscript = true) }
    visit.notes?.takeIf { it.isNotBlank() }?.let { return SummarySource(it, isTranscript = false) }
    return null
}

/** Where [visit] stands with its AI summary. */
fun summaryStatusOf(visit: Visit): SummaryStatus {
    if (visit.summaryJson != null) return SummaryStatus.SUMMARIZED
    val source = summarySourceOf(visit) ?: return SummaryStatus.NOTHING_TO_SUMMARIZE
    return if (source.isTranscript) SummaryStatus.READY_FROM_TRANSCRIPT else SummaryStatus.READY_FROM_NOTES
}

/**
 * True when [visit] has a transcript or notes but no saved summary yet, so it can be summarised.
 * The AI tab lists only these.
 */
fun needsSummary(visit: Visit): Boolean = when (summaryStatusOf(visit)) {
    SummaryStatus.READY_FROM_TRANSCRIPT, SummaryStatus.READY_FROM_NOTES -> true
    SummaryStatus.SUMMARIZED, SummaryStatus.NOTHING_TO_SUMMARIZE -> false
}
