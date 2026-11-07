package ca.kpu.visitwise.visits

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** What a recording session hands on. */
sealed interface AudioEvent {
    /**
     * A piece of speech as a WAV file, ready for Whisper.
     *
     * @property startMs When it starts, in milliseconds from the start of the recording.
     */
    class Speech(val wav: ByteArray, val startMs: Long) : AudioEvent

    /** A few seconds went by with no speech. */
    data object Silence : AudioEvent

    /** The microphone could not be opened or stopped working. */
    data object MicrophoneUnavailable : AudioEvent
}

/**
 * Records the visit for Whisper, cut into pieces at pauses. One object records one session.
 * An interface so the record-visit ViewModel can be tested with recorded events instead of a
 * microphone.
 */
interface AudioChunkSource {

    /** Milliseconds recorded so far, to note when the speaker changed. */
    val positionMs: Long

    /**
     * Records until [finish] is called or the collector is cancelled, handing on each piece of
     * speech, notices of long silences, and microphone failures.
     */
    fun record(): Flow<AudioEvent>

    /** Ends the current piece now, for example because the other person started speaking. */
    fun cutNow()

    /** Stops recording after handing on whatever speech was still being collected. */
    fun finish()
}

/**
 * Records from the phone's microphone with Android's AudioRecord, at Whisper's own format
 * (16 kHz, one channel, 16-bit), and cuts the audio with a [SpeechChunker]. Each piece is made
 * louder ([normalizeVolume]) before it is packed as a WAV file.
 *
 * Reading the microphone blocks, so it runs on a background thread. The Activity checks the
 * microphone permission before listening starts.
 */
class MicrophoneChunkSource : AudioChunkSource {

    private val cutRequested = AtomicBoolean(false)
    private val finishRequested = AtomicBoolean(false)
    private val position = AtomicLong(0)

    override val positionMs: Long get() = position.get()

    override fun cutNow() = cutRequested.set(true)

    override fun finish() = finishRequested.set(true)

    // The permission is checked by RecordVisitActivity before listening can start; without it,
    // AudioRecord fails to initialise and MicrophoneUnavailable is reported instead.
    @SuppressLint("MissingPermission")
    override fun record(): Flow<AudioEvent> = flow {
        val frameSamples = SPEECH_SAMPLE_RATE * FRAME_MS / MILLIS_PER_SECOND
        val bufferBytes = maxOf(
            AudioRecord.getMinBufferSize(SPEECH_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT),
            frameSamples * BYTES_PER_SAMPLE * BUFFERED_FRAMES,
        )
        val recorder = runCatching {
            AudioRecord(
                // Tuned for speech recognition: no automatic gain or effects that distort words.
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SPEECH_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes,
            )
        }.getOrNull()
        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder?.release()
            emit(AudioEvent.MicrophoneUnavailable)
            return@flow
        }

        val chunker = SpeechChunker()
        val frame = ShortArray(frameSamples)
        try {
            recorder.startRecording()
            while (currentCoroutineContext().isActive) {
                val read = recorder.read(frame, 0, frame.size)
                if (read < 0) {
                    emit(AudioEvent.MicrophoneUnavailable)
                    break
                }
                if (read > 0) {
                    chunker.accept(frame.copyOf(read)).forEach { emit(it.toEvent()) }
                    position.set(chunker.positionMs)
                }
                if (cutRequested.getAndSet(false)) chunker.cut()?.let { emit(it.toEvent()) }
                if (finishRequested.get()) {
                    chunker.cut()?.let { emit(it.toEvent()) }
                    break
                }
            }
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
    }.flowOn(Dispatchers.IO)

    private fun ChunkerOutput.toEvent(): AudioEvent = when (this) {
        is ChunkerOutput.Speech -> AudioEvent.Speech(wavFile(normalizeVolume(samples)), startMs)
        ChunkerOutput.Silence -> AudioEvent.Silence
    }

    private companion object {
        const val FRAME_MS = 30
        const val MILLIS_PER_SECOND = 1_000
        const val BYTES_PER_SAMPLE = 2

        /** Room for this many frames in AudioRecord's buffer, so a slow moment loses nothing. */
        const val BUFFERED_FRAMES = 20
    }
}
