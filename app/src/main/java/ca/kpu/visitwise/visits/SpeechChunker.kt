package ca.kpu.visitwise.visits

/** What [SpeechChunker] hands on after taking in some audio. */
sealed interface ChunkerOutput {
    /**
     * A piece of audio with speech in it, ready to transcribe.
     *
     * @property startMs When the piece starts, in milliseconds from the start of the recording,
     * used to tell whose turn it was.
     */
    class Speech(val samples: ShortArray, val startMs: Long) : ChunkerOutput

    /** A stretch with no speech went by. If these keep coming, the microphone may hear nothing. */
    data object Silence : ChunkerOutput
}

/**
 * Cuts a stream of microphone audio into pieces to transcribe one at a time, so the transcript
 * fills in during the visit instead of only at the end.
 *
 * A piece ends at a natural pause (after some speech), when it reaches [maxChunkMs], or when
 * [cut] is called, for example because the patient tapped the other speaker. Audio with no
 * speech is never sent: it is dropped, and a [ChunkerOutput.Silence] is reported every
 * [silenceNoticeMs] instead.
 *
 * Speech is told apart from background noise by loudness compared with the quietest recent
 * audio (the noise floor), so it adapts to a quiet room, a noisy one, or the emulator's very
 * quiet microphone. Pure logic with no Android parts, so it is unit-tested directly.
 */
class SpeechChunker(
    private val sampleRate: Int = SPEECH_SAMPLE_RATE,
    private val pauseToCutMs: Int = 700,
    private val minChunkMs: Int = 1_500,
    private val maxChunkMs: Int = 20_000,
    private val silenceNoticeMs: Int = 5_000,
) {
    private val frames = ArrayList<ShortArray>()
    private var chunkSamples = 0
    private var chunkStartSample = 0L
    private var recordedSamples = 0L
    private var speechMs = 0
    private var trailingQuietMs = 0
    private var quietRunMs = 0
    private val recentLoudness = ArrayDeque<Double>()

    /** Takes in the next [frame] of audio (about 30 ms) and returns anything now ready. */
    fun accept(frame: ShortArray): List<ChunkerOutput> {
        val frameMs = (frame.size * MILLIS_PER_SECOND / sampleRate).toInt()
        val isSpeech = isSpeech(rms(frame))
        if (frames.isEmpty()) chunkStartSample = recordedSamples
        frames += frame
        chunkSamples += frame.size
        recordedSamples += frame.size

        if (isSpeech) {
            speechMs += frameMs
            trailingQuietMs = 0
            quietRunMs = 0
        } else {
            trailingQuietMs += frameMs
            quietRunMs += frameMs
        }

        val chunkMs = chunkSamples * MILLIS_PER_SECOND / sampleRate
        return when {
            speechMs > 0 && trailingQuietMs >= pauseToCutMs && chunkMs >= minChunkMs -> listOfNotNull(cut())
            speechMs > 0 && chunkMs >= maxChunkMs -> listOfNotNull(cut())
            speechMs == 0 && quietRunMs >= silenceNoticeMs -> {
                dropQuietAudio()
                quietRunMs = 0
                listOf(ChunkerOutput.Silence)
            }
            else -> emptyList()
        }
    }

    /**
     * Ends the current piece now. Returns it if it had speech in it, or null (and drops it) if
     * it was only quiet audio.
     */
    fun cut(): ChunkerOutput.Speech? {
        val hadSpeech = speechMs > 0
        val piece = if (hadSpeech) ChunkerOutput.Speech(joinFrames(), chunkStartSample * MILLIS_PER_SECOND / sampleRate) else null
        frames.clear()
        chunkSamples = 0
        speechMs = 0
        trailingQuietMs = 0
        return piece
    }

    /** Milliseconds of audio taken in so far, so the caller can note when the speaker changed. */
    val positionMs: Long get() = recordedSamples * MILLIS_PER_SECOND / sampleRate

    /**
     * Loud enough, compared with the quietest audio of the last couple of seconds, to be speech.
     * The fixed minimum keeps digital silence and faint hiss from counting.
     */
    private fun isSpeech(loudness: Double): Boolean {
        recentLoudness.addLast(loudness)
        if (recentLoudness.size > NOISE_WINDOW_FRAMES) recentLoudness.removeFirst()
        val noiseFloor = recentLoudness.min()
        return loudness > MIN_SPEECH_LOUDNESS && loudness > noiseFloor * SPEECH_OVER_NOISE
    }

    /**
     * Throws away quiet audio that went on too long, keeping only its last half second, so the
     * start of the next words is not clipped.
     */
    private fun dropQuietAudio() {
        val keep = sampleRate * KEEP_BEFORE_SPEECH_MS / MILLIS_PER_SECOND.toInt()
        var kept = 0
        val tail = ArrayDeque<ShortArray>()
        for (frame in frames.asReversed()) {
            if (kept >= keep) break
            tail.addFirst(frame)
            kept += frame.size
        }
        frames.clear()
        frames.addAll(tail)
        chunkSamples = kept
        chunkStartSample = recordedSamples - kept
        trailingQuietMs = 0
    }

    private fun joinFrames(): ShortArray {
        val joined = ShortArray(chunkSamples)
        var at = 0
        for (frame in frames) {
            frame.copyInto(joined, at)
            at += frame.size
        }
        return joined
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1_000L

        /** About 2 seconds of 30 ms frames. */
        const val NOISE_WINDOW_FRAMES = 66

        /** Speech must be this many times louder than the noise floor. */
        const val SPEECH_OVER_NOISE = 2.5

        /** Below this (out of 32767) it is silence or hiss, never speech. */
        const val MIN_SPEECH_LOUDNESS = 40.0

        const val KEEP_BEFORE_SPEECH_MS = 500
    }
}
