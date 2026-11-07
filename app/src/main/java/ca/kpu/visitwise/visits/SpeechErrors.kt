package ca.kpu.visitwise.visits

import android.annotation.SuppressLint
import android.speech.SpeechRecognizer

/** Why live transcription stopped by itself, shown to the patient on the record screen. */
enum class TranscriptionProblem {
    /** The patient has not allowed the app to use the microphone. */
    PERMISSION_DENIED,

    /** The speech service needed the internet and could not reach it. */
    NO_CONNECTION,

    /** The microphone could not be used, for example because another app holds it. */
    MICROPHONE,

    /** The speech service does not support the phone's language. */
    LANGUAGE,

    /** Any other failure of the speech service, including one that kept repeating. */
    SERVICE_ERROR,

    /** The transcript reached [VisitInputLimits.TRANSCRIPT_MAX_LENGTH] characters. */
    TRANSCRIPT_FULL,

    /** The patient left the screen (or turned the screen off), so listening was stopped. */
    LEFT_SCREEN,

    /** Whisper on the computer stopped answering in the middle of the visit. */
    WHISPER_UNREACHABLE,
}

/** What the restart loop does after the speech recogniser reports an error. */
sealed interface SpeechErrorAction {
    /** Start a new listening session straight away. Used for silence, which is normal in a visit. */
    data object RestartNow : SpeechErrorAction

    /** Wait a moment, then start a new session. Used when the recogniser was still busy. */
    data object RestartAfterPause : SpeechErrorAction

    /** Stop listening and tell the patient why. */
    data class Stop(val problem: TranscriptionProblem) : SpeechErrorAction
}

/**
 * How many busy or client errors in a row are retried before transcription gives up. They
 * usually clear on the next try; if they keep coming, something is wrong and retrying for ever
 * would only beep at the patient.
 */
const val MAX_SPEECH_RETRIES_IN_A_ROW = 3

/**
 * Decides what to do with [errorCode], an error from Android's SpeechRecognizer.
 *
 * Android's recogniser is built for short commands: it ends its session after a pause of a
 * second or two, reporting "no match" or "speech timeout" when nothing was said. A visit has
 * many such pauses, so those errors restart listening and are never counted. Busy and client
 * errors are retried after a pause, but only [MAX_SPEECH_RETRIES_IN_A_ROW] times in a row.
 * Everything else stops transcription with a reason.
 *
 * @param retriesInARow Busy or client errors retried since speech was last recognised.
 */
// The error codes added after API 26 are compile-time numbers copied into this app, so checking
// for them is safe on older phones: those phones simply never report them.
@SuppressLint("InlinedApi")
fun speechErrorAction(errorCode: Int, retriesInARow: Int): SpeechErrorAction = when (errorCode) {
    SpeechRecognizer.ERROR_NO_MATCH,
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
    -> SpeechErrorAction.RestartNow

    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
    SpeechRecognizer.ERROR_CLIENT,
    -> if (retriesInARow < MAX_SPEECH_RETRIES_IN_A_ROW) {
        SpeechErrorAction.RestartAfterPause
    } else {
        SpeechErrorAction.Stop(TranscriptionProblem.SERVICE_ERROR)
    }

    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
        SpeechErrorAction.Stop(TranscriptionProblem.PERMISSION_DENIED)

    SpeechRecognizer.ERROR_NETWORK,
    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
    SpeechRecognizer.ERROR_SERVER,
    SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
    -> SpeechErrorAction.Stop(TranscriptionProblem.NO_CONNECTION)

    SpeechRecognizer.ERROR_AUDIO -> SpeechErrorAction.Stop(TranscriptionProblem.MICROPHONE)

    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
    -> SpeechErrorAction.Stop(TranscriptionProblem.LANGUAGE)

    else -> SpeechErrorAction.Stop(TranscriptionProblem.SERVICE_ERROR)
}
