package ca.kpu.visitwise.visits

import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks how recognised speech is added to a transcript under each speaker's name. */
class TranscriptTest {

    @Test
    fun emptyTranscript_startsALabelledLineWithACapital() {
        assertEquals(
            "Doctor: What brings you in today?",
            appendToTranscript("", Speaker.DOCTOR, "what brings you in today?"),
        )
    }

    @Test
    fun sameSpeaker_continuesTheirLine() {
        val transcript = "Doctor: It's 148 over 92."

        assertEquals(
            "Doctor: It's 148 over 92. That's higher than we'd like.",
            appendToTranscript(transcript, Speaker.DOCTOR, "That's higher than we'd like."),
        )
    }

    @Test
    fun otherSpeaker_startsANewLine() {
        val transcript = "Doctor: It's 148 over 92."

        assertEquals(
            "Doctor: It's 148 over 92.\nPatient: Is that serious?",
            appendToTranscript(transcript, Speaker.PATIENT, "is that serious?"),
        )
    }

    @Test
    fun theWholeTestScriptOpening_buildsOneLinePerTurn() {
        var transcript = ""
        transcript = appendToTranscript(transcript, Speaker.DOCTOR, "Hi Jordan, I'm Dr. Morgan.")
        transcript = appendToTranscript(transcript, Speaker.DOCTOR, "What brings you in today?")
        transcript = appendToTranscript(transcript, Speaker.PATIENT, "My blood pressure was high.")
        transcript = appendToTranscript(transcript, Speaker.DOCTOR, "Okay.")

        assertEquals(
            "Doctor: Hi Jordan, I'm Dr. Morgan. What brings you in today?\n" +
                "Patient: My blood pressure was high.\n" +
                "Doctor: Okay.",
            transcript,
        )
    }

    @Test
    fun blankSpeech_changesNothing() {
        val transcript = "Doctor: Okay."

        assertEquals(transcript, appendToTranscript(transcript, Speaker.PATIENT, "   "))
        assertEquals("", appendToTranscript("", Speaker.DOCTOR, ""))
    }

    @Test
    fun spacesAroundSpeech_areTrimmed() {
        assertEquals("Patient: Thank you", appendToTranscript("", Speaker.PATIENT, "  thank you  "))
    }

    @Test
    fun typedTextIsKeptExactly_andSpeechGoesOnANewLine() {
        // Pasted or typed text without a speaker label is never changed.
        val typed = "notes from the receptionist  "

        assertEquals(
            "notes from the receptionist  \nDoctor: Come in.",
            appendToTranscript(typed, Speaker.DOCTOR, "come in."),
        )
    }

    @Test
    fun transcriptEndingInNewLine_doesNotGetABlankLine() {
        assertEquals(
            "Doctor: Okay.\nPatient: Thanks.",
            appendToTranscript("Doctor: Okay.\n", Speaker.PATIENT, "thanks."),
        )
    }

    @Test
    fun sameSpeakerAfterTrailingSpace_doesNotGetADoubleSpace() {
        assertEquals(
            "Doctor: Okay. Next.",
            appendToTranscript("Doctor: Okay. ", Speaker.DOCTOR, "Next."),
        )
    }

    @Test
    fun aWordStartingWithTheLabel_isNotMistakenForTheSpeaker() {
        // "Doctors" is not the "Doctor: " label, so the doctor's speech starts its own line.
        assertEquals(
            "Doctors were busy\nDoctor: Sorry for the wait.",
            appendToTranscript("Doctors were busy", Speaker.DOCTOR, "sorry for the wait."),
        )
    }
}
