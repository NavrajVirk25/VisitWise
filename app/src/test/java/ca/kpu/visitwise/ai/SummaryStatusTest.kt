package ca.kpu.visitwise.ai

import ca.kpu.visitwise.visits.TEST_VISIT_TODAY
import ca.kpu.visitwise.visits.completedVisit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks what the AI summarises for a visit, and where a visit stands with its summary. */
class SummaryStatusTest {

    private val visit = completedVisit(TEST_VISIT_TODAY)

    @Test
    fun transcript_isPreferredOverNotes() {
        val source = summarySourceOf(visit.copy(transcript = "Doctor: Hi.", notes = "My notes"))

        assertEquals(SummarySource("Doctor: Hi.", isTranscript = true), source)
    }

    @Test
    fun noTranscript_usesTheNotes() {
        assertEquals(SummarySource("My notes", isTranscript = false), summarySourceOf(visit.copy(notes = "My notes")))
    }

    @Test
    fun blankTranscriptAndNotes_isNothing() {
        assertNull(summarySourceOf(visit.copy(transcript = "  ", notes = "")))
    }

    @Test
    fun status_followsWhatTheVisitHas() {
        assertEquals(SummaryStatus.NOTHING_TO_SUMMARIZE, summaryStatusOf(visit))
        assertEquals(SummaryStatus.READY_FROM_NOTES, summaryStatusOf(visit.copy(notes = "Rest")))
        assertEquals(SummaryStatus.READY_FROM_TRANSCRIPT, summaryStatusOf(visit.copy(transcript = "Doctor: Hi.")))
        assertEquals(
            SummaryStatus.SUMMARIZED,
            summaryStatusOf(visit.copy(transcript = "Doctor: Hi.", summaryJson = VisitSummary("Done.").toJson())),
        )
    }

    @Test
    fun needsSummary_onlyWhenThereIsSomethingToSummarizeAndNoSummaryYet() {
        assertTrue(needsSummary(visit.copy(transcript = "Hi.")))
        assertTrue(needsSummary(visit.copy(notes = "My notes")))
        assertFalse(needsSummary(visit))
        assertFalse(needsSummary(visit.copy(transcript = "Hi.", summaryJson = VisitSummary("Done.").toJson())))
    }
}
