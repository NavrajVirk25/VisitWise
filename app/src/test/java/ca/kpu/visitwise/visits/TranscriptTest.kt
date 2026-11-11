package ca.kpu.visitwise.visits

import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks how recognised speech is added to a transcript: one line per piece, with no names. */
class TranscriptTest {

    @Test
    fun emptyTranscript_startsWithACapital() {
        assertEquals("What brings you in today?", appendToTranscript("", "what brings you in today?"))
    }

    @Test
    fun eachPiece_startsANewLine() {
        assertEquals(
            "It's 148 over 92.\nIs that serious?",
            appendToTranscript("It's 148 over 92.", "is that serious?"),
        )
    }

    @Test
    fun aConversation_hasOneLinePerPiece_andNoSpeakerNames() {
        var transcript = ""
        transcript = appendToTranscript(transcript, "Hi Jordan, I'm Dr. Morgan. What brings you in today?")
        transcript = appendToTranscript(transcript, "My blood pressure was high.")
        transcript = appendToTranscript(transcript, "okay.")

        assertEquals(
            "Hi Jordan, I'm Dr. Morgan. What brings you in today?\nMy blood pressure was high.\nOkay.",
            transcript,
        )
    }

    @Test
    fun blankSpeech_leavesTheTranscriptUnchanged() {
        assertEquals("Okay.", appendToTranscript("Okay.", "   "))
        assertEquals("", appendToTranscript("", ""))
    }

    @Test
    fun speech_isTrimmed() {
        assertEquals("Thank you", appendToTranscript("", "  thank you  "))
    }

    @Test
    fun typedText_isKeptExactly() {
        // Pasted or typed text is never changed; new speech only goes after it.
        val typed = "notes from the waiting room: nurse said 20 min"

        assertEquals("$typed\nCome in.", appendToTranscript(typed, "come in."))
    }

    @Test
    fun afterATrailingNewLine_noEmptyLineIsAdded() {
        assertEquals("Okay.\nThanks.", appendToTranscript("Okay.\n", "thanks."))
    }

    @Test
    fun olderLabelledTranscript_continuesWithoutLabels() {
        // A draft saved before speakers were removed keeps its labels; new speech has none.
        assertEquals("Doctor: Okay.\nThanks, doctor.", appendToTranscript("Doctor: Okay.", "thanks, doctor."))
    }
}
