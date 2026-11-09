package ca.kpu.visitwise.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks that names, contact details and ID numbers are taken out of a transcript before the AI
 * sees it, while doses and readings are kept.
 */
class PrivacyScrubTest {

    @Test
    fun patientAndDoctorNames_areReplaced_titleIncluded() {
        val scrubbed = scrubForAi(
            "Doctor: Hi Jordan, I'm Dr. Morgan. What brings you in today?",
            patientNames = listOf("Jordan"),
            doctorNames = listOf("Dr. Morgan"),
        )

        assertEquals("Doctor: Hi [Patient], I'm [Doctor]. What brings you in today?", scrubbed)
    }

    @Test
    fun names_matchIgnoringCase_butOnlyWholeWords() {
        val scrubbed = scrubForAi("Patient: JORDAN here. Jordanian food is nice.", listOf("Jordan"), emptyList())

        assertEquals("Patient: [Patient] here. Jordanian food is nice.", scrubbed)
    }

    @Test
    fun otherDoctorsCalledByName_areReplaced() {
        val scrubbed = scrubForAi("Doctor: Please see Dr. Patel about your knee.", emptyList(), emptyList())

        assertEquals("Doctor: Please see [Doctor] about your knee.", scrubbed)
    }

    @Test
    fun speakerLabels_areKept() {
        val scrubbed = scrubForAi("Doctor: Okay.\nPatient: Thanks, doctor.", listOf("Jordan"), listOf("Dr. Morgan"))

        assertEquals("Doctor: Okay.\nPatient: Thanks, doctor.", scrubbed)
    }

    @Test
    fun contactDetailsAndLongNumbers_areReplaced() {
        val scrubbed = scrubForAi(
            "Patient: Call me at 604-555-0123 or (604) 555 0199, email jordan.lee@example.com. " +
                "I live at V3W 2M8. My health card is 9876 543 210.",
            emptyList(),
            emptyList(),
        )

        assertFalse(scrubbed.contains("555"))
        assertFalse(scrubbed.contains("example.com"))
        assertFalse(scrubbed.contains("V3W"))
        assertFalse(scrubbed.contains("9876"))
        assertTrue(scrubbed.contains("[phone]") && scrubbed.contains("[email]"))
        assertTrue(scrubbed.contains("[postal code]") && scrubbed.contains("[number]"))
    }

    @Test
    fun dosesAndReadings_areKept() {
        val text = "Doctor: It's 148 over 92. Take 5 milligrams, one tablet every morning, for 4 weeks."

        assertEquals(text, scrubForAi(text, listOf("Jordan"), listOf("Dr. Morgan")))
    }

    @Test
    fun titlesAndInitials_areNotTreatedAsNames() {
        // "Dr" alone or a one-letter initial would otherwise wipe out ordinary words.
        val text = "Doctor: A doctor will see you."

        assertEquals(text, scrubForAi(text, listOf("A"), listOf("Dr.")))
    }
}
