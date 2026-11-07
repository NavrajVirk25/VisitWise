package ca.kpu.visitwise.data.remote

import ca.kpu.visitwise.data.repository.TranscribeResult
import ca.kpu.visitwise.data.repository.TranscriptionRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks reading Whisper's answer and how failures are reported. */
class WhisperParsingTest {

    @Test
    fun text_isTrimmed() {
        val answer = """{"text":" Take one tablet every morning.\n"}"""

        assertEquals("Take one tablet every morning.", parseWhisperText(answer))
    }

    @Test
    fun nonSpeechTags_areRemoved() {
        assertEquals("", parseWhisperText("""{"text":" [BLANK_AUDIO]\n"}"""))
        val answer = """{"text":"Okay. (coughing) Any side effects? [ Silence ]"}"""
        assertEquals("Okay. Any side effects?", parseWhisperText(answer))
        val withSound = """{"text":" *throwing* Hi, what brings you in today?"}"""
        assertEquals("Hi, what brings you in today?", parseWhisperText(withSound))
    }

    @Test
    fun phrasesWhisperHearsInSilence_areDropped_butRealSpeechIsKept() {
        assertEquals("", parseWhisperText("""{"text":" you"}"""))
        assertEquals("", parseWhisperText("""{"text":" Thanks for watching!"}"""))
        assertEquals("Thank you, doctor.", parseWhisperText("""{"text":" Thank you, doctor."}"""))
        assertEquals("Can you check it?", parseWhisperText("""{"text":" Can you check it?"}"""))
    }

    @Test
    fun repository_availableOnlyWhenTheServerAnswers() = runTest {
        assertTrue(TranscriptionRepository(FakeWhisperApi()).isAvailable())
        assertFalse(TranscriptionRepository(FakeWhisperApi(isDown = true)).isAvailable())
    }

    @Test
    fun repository_transcribesOrFails() = runTest {
        val api = FakeWhisperApi().apply { replies += "Hello." }

        assertEquals(TranscribeResult.Success("Hello."), TranscriptionRepository(api).transcribe(ByteArray(10)))
        api.isDown = true
        assertEquals(TranscribeResult.Failed, TranscriptionRepository(api).transcribe(ByteArray(10)))
    }
}
