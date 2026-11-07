package ca.kpu.visitwise.visits

import ca.kpu.visitwise.data.local.VisitStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Checks the rules for a visit's details and for question and follow-up text. */
class VisitInputValidationTest {

    private val today = TEST_VISIT_TODAY

    @Test
    fun completedVisit_validInput_hasNoErrors() {
        val invalid = validateVisitInput(
            status = VisitStatus.COMPLETED,
            date = today,
            reason = "Blood pressure check",
            today = today,
            doctorName = "Dr. Patel",
            notes = "Keep the same dose.",
        )

        assertTrue(invalid.isEmpty())
    }

    @Test
    fun completedVisit_inFuture_isInvalidDate() {
        assertEquals(setOf(VisitField.DATE), completed(date = today.plusDays(1)))
    }

    @Test
    fun completedVisit_inPast_isValid() {
        assertTrue(completed(date = today.minusDays(30)).isEmpty())
    }

    @Test
    fun plannedVisit_inPast_isInvalidDate() {
        assertEquals(setOf(VisitField.DATE), planned(date = today.minusDays(1)))
    }

    @Test
    fun plannedVisit_today_isValid() {
        assertTrue(planned(date = today).isEmpty())
    }

    @Test
    fun missingDate_isInvalid() {
        assertEquals(setOf(VisitField.DATE), planned(date = null))
    }

    @Test
    fun blankReason_isInvalid() {
        assertEquals(setOf(VisitField.REASON), completed(reason = "   "))
    }

    @Test
    fun reasonAtLimit_isValid_andOneMoreIsNot() {
        val atLimit = "a".repeat(VisitInputLimits.REASON_MAX_LENGTH)

        assertTrue(completed(reason = atLimit).isEmpty())
        assertEquals(setOf(VisitField.REASON), completed(reason = atLimit + "a"))
    }

    @Test
    fun tooLongDoctorNameAndNotes_areInvalid() {
        val invalid = validateVisitInput(
            status = VisitStatus.COMPLETED,
            date = today,
            reason = "Check-up",
            today = today,
            doctorName = "a".repeat(VisitInputLimits.DOCTOR_NAME_MAX_LENGTH + 1),
            notes = "a".repeat(VisitInputLimits.NOTES_MAX_LENGTH + 1),
        )

        assertEquals(setOf(VisitField.DOCTOR_NAME, VisitField.NOTES), invalid)
    }

    @Test
    fun transcriptAtLimit_isValid_andOneMoreIsNot() {
        val atLimit = "a".repeat(VisitInputLimits.TRANSCRIPT_MAX_LENGTH)

        assertTrue(withTranscript(atLimit).isEmpty())
        assertEquals(setOf(VisitField.TRANSCRIPT), withTranscript(atLimit + "a"))
    }

    @Test
    fun question_blankOrSpaces_isBlank() {
        assertEquals(ItemTextError.BLANK, validateQuestion(""))
        assertEquals(ItemTextError.BLANK, validateQuestion("  \n "))
    }

    @Test
    fun question_500Characters_isValid() {
        assertNull(validateQuestion("a".repeat(500)))
    }

    @Test
    fun question_501Characters_isTooLong() {
        assertEquals(ItemTextError.TOO_LONG, validateQuestion("a".repeat(501)))
    }

    @Test
    fun question_spacesAroundText_areNotCounted() {
        assertNull(validateQuestion("  " + "a".repeat(500) + "  "))
    }

    @Test
    fun followUp_followsSameRules() {
        assertEquals(ItemTextError.BLANK, validateFollowUp(" "))
        assertNull(validateFollowUp("Book a blood test"))
        assertEquals(ItemTextError.TOO_LONG, validateFollowUp("a".repeat(501)))
    }

    private fun completed(date: LocalDate? = today, reason: String = "Check-up") =
        validateVisitInput(VisitStatus.COMPLETED, date, reason, today)

    private fun withTranscript(transcript: String) =
        validateVisitInput(VisitStatus.COMPLETED, today, "Check-up", today, transcript = transcript)

    private fun planned(date: LocalDate?, reason: String = "Check-up") =
        validateVisitInput(VisitStatus.PLANNED, date, reason, today)
}
