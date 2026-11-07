package ca.kpu.visitwise.visits

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks which speech recogniser errors keep the restart loop going and which stop it. */
class SpeechErrorActionTest {

    @Test
    fun silence_restartsStraightAway_evenAfterManyPauses() {
        // A visit has many pauses; they must never use up the retries or stop listening.
        assertEquals(SpeechErrorAction.RestartNow, speechErrorAction(SpeechRecognizer.ERROR_NO_MATCH, 100))
        assertEquals(SpeechErrorAction.RestartNow, speechErrorAction(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, 100))
    }

    @Test
    fun busyOrClientError_isRetriedAfterAPause() {
        assertEquals(SpeechErrorAction.RestartAfterPause, speechErrorAction(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, 0))
        assertEquals(
            SpeechErrorAction.RestartAfterPause,
            speechErrorAction(SpeechRecognizer.ERROR_CLIENT, MAX_SPEECH_RETRIES_IN_A_ROW - 1),
        )
    }

    @Test
    fun busyOrClientError_thatKeepsRepeating_stops() {
        assertEquals(
            SpeechErrorAction.Stop(TranscriptionProblem.SERVICE_ERROR),
            speechErrorAction(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, MAX_SPEECH_RETRIES_IN_A_ROW),
        )
    }

    @Test
    fun missingPermission_stopsWithPermissionProblem() {
        assertEquals(
            SpeechErrorAction.Stop(TranscriptionProblem.PERMISSION_DENIED),
            speechErrorAction(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, 0),
        )
    }

    @Test
    fun networkAndServerErrors_stopWithNoConnection() {
        listOf(
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
        ).forEach { error ->
            assertEquals(SpeechErrorAction.Stop(TranscriptionProblem.NO_CONNECTION), speechErrorAction(error, 0))
        }
    }

    @Test
    fun audioError_stopsWithMicrophoneProblem() {
        assertEquals(
            SpeechErrorAction.Stop(TranscriptionProblem.MICROPHONE),
            speechErrorAction(SpeechRecognizer.ERROR_AUDIO, 0),
        )
    }

    @Test
    fun languageErrors_stopWithLanguageProblem() {
        assertEquals(
            SpeechErrorAction.Stop(TranscriptionProblem.LANGUAGE),
            speechErrorAction(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, 0),
        )
        assertEquals(
            SpeechErrorAction.Stop(TranscriptionProblem.LANGUAGE),
            speechErrorAction(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, 0),
        )
    }

    @Test
    fun unknownError_stops() {
        assertEquals(SpeechErrorAction.Stop(TranscriptionProblem.SERVICE_ERROR), speechErrorAction(999, 0))
    }
}
