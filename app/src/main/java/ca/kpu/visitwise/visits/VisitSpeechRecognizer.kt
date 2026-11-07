package ca.kpu.visitwise.visits

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Keeps Android's [SpeechRecognizer] listening for a whole visit.
 *
 * The recogniser ends its session after every short pause, so this class starts a new session
 * each time one ends, until [stop] is called. [speechErrorAction] decides which errors restart
 * and which stop it. Only text is passed on; no audio is ever kept.
 *
 * It needs a Context, so the Activity owns it and passes what it hears to the ViewModel through
 * [Listener]. Every call, and every callback, happens on the main thread.
 *
 * Create it only when [SpeechRecognizer.isRecognitionAvailable] is true, and call [destroy] when
 * the Activity is destroyed.
 */
class VisitSpeechRecognizer(context: Context, private val listener: Listener) {

    /** Receives what the recogniser hears. */
    interface Listener {
        /** The words heard so far in the current stretch of speech; they may still change. */
        fun onPartialText(text: String)

        /** The final words for a stretch of speech that ended with a pause. */
        fun onFinalText(text: String)

        /**
         * A listening session ended without hearing any words (normal in a pause, but if it
         * keeps happening the microphone may not be picking anything up). Listening goes on.
         */
        fun onSilence()

        /** Listening stopped by itself because of [problem]; it is not restarted. */
        fun onStopped(problem: TranscriptionProblem)
    }

    private val recognizer: SpeechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)

    private val handler = Handler(Looper.getMainLooper())

    private val restartSession = Runnable { startSession() }

    /** Busy or client errors retried since speech was last recognised. */
    private var retriesInARow = 0

    /** True from [start] until [stop], [destroy] or an error that stops listening. */
    var isRunning: Boolean = false
        private set

    init {
        recognizer.setRecognitionListener(SessionListener())
    }

    /** Starts listening, and keeps listening across pauses. Does nothing if already running. */
    fun start() {
        if (isRunning) return
        isRunning = true
        retriesInARow = 0
        startSession()
    }

    /**
     * Stops listening straight away. Words from the current stretch of speech that have not
     * been finalised are dropped here; the ViewModel keeps the last partial text instead.
     */
    fun stop() {
        isRunning = false
        handler.removeCallbacks(restartSession)
        recognizer.cancel()
    }

    /** Stops listening and frees the recogniser. The object cannot be used afterwards. */
    fun destroy() {
        stop()
        recognizer.destroy()
    }

    private fun startSession() {
        if (!isRunning) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        recognizer.startListening(intent)
    }

    /** Starts the next session on the next pass of the main thread, not inside the callback. */
    private fun scheduleRestart(delayMillis: Long = 0) {
        handler.removeCallbacks(restartSession)
        handler.postDelayed(restartSession, delayMillis)
    }

    /** The first (best) guess in a results bundle, or null if there is none. */
    private fun Bundle?.bestText(): String? =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    private inner class SessionListener : RecognitionListener {

        override fun onPartialResults(partialResults: Bundle?) {
            // A late callback from a session that was already stopped is ignored.
            if (!isRunning) return
            val text = partialResults.bestText()
            if (!text.isNullOrBlank()) {
                retriesInARow = 0
                listener.onPartialText(text)
            }
        }

        override fun onResults(results: Bundle?) {
            if (!isRunning) return
            retriesInARow = 0
            listener.onFinalText(results.bestText().orEmpty())
            scheduleRestart()
        }

        override fun onError(error: Int) {
            if (!isRunning) return
            when (val action = speechErrorAction(error, retriesInARow)) {
                SpeechErrorAction.RestartNow -> {
                    listener.onSilence()
                    scheduleRestart()
                }
                SpeechErrorAction.RestartAfterPause -> {
                    retriesInARow++
                    scheduleRestart(RETRY_DELAY_MILLIS)
                }
                is SpeechErrorAction.Stop -> {
                    stop()
                    listener.onStopped(action.problem)
                }
            }
        }

        // The rest are not needed: the screen shows its own "Listening" state, and audio
        // buffers and levels are never used.
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private companion object {
        /** Wait before retrying after a busy or client error, so the recogniser can finish. */
        const val RETRY_DELAY_MILLIS = 500L
    }
}
