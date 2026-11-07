package ca.kpu.visitwise.visits

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Helpers for raw microphone audio: 16-bit samples, one channel. Used to send recorded speech to
 * Whisper, which expects a WAV file.
 */

/** The sample rate Whisper works at; recording at it avoids converting later. */
const val SPEECH_SAMPLE_RATE = 16_000

/** The loudness of [samples] as their root mean square: 0 for silence, up to 32767. */
fun rms(samples: ShortArray): Double {
    if (samples.isEmpty()) return 0.0
    var sum = 0.0
    for (sample in samples) sum += sample.toDouble() * sample
    return sqrt(sum / samples.size)
}

/**
 * [samples] made louder so the loudest one reaches 90% of full scale, boosting at most
 * [maxGain] times so quiet background noise is not blown up into a roar. Audio that is already
 * loud enough is returned unchanged.
 *
 * The emulator's microphone in particular records speech very quietly, which is a large part of
 * why speech recognition struggled with it.
 */
fun normalizeVolume(samples: ShortArray, maxGain: Double = 20.0): ShortArray {
    val peak = samples.maxOfOrNull { abs(it.toInt()) } ?: return samples
    if (peak == 0) return samples
    val gain = minOf(TARGET_PEAK / peak, maxGain)
    if (gain <= 1.0) return samples
    return ShortArray(samples.size) { i ->
        (samples[i] * gain).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
}

/** 90% of the largest 16-bit value. */
private const val TARGET_PEAK = 0.9 * Short.MAX_VALUE

/**
 * [samples] as a complete WAV file: a 44-byte header followed by the samples, little-endian,
 * which is what Whisper (and every audio tool) reads.
 */
fun wavFile(samples: ShortArray, sampleRate: Int = SPEECH_SAMPLE_RATE): ByteArray {
    val dataBytes = samples.size * BYTES_PER_SAMPLE
    val buffer = ByteBuffer.allocate(WAV_HEADER_BYTES + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
    buffer.put("RIFF".toByteArray())
    buffer.putInt(WAV_HEADER_BYTES - RIFF_PREAMBLE_BYTES + dataBytes)
    buffer.put("WAVE".toByteArray())
    buffer.put("fmt ".toByteArray())
    buffer.putInt(FMT_CHUNK_BYTES)
    buffer.putShort(PCM_FORMAT)
    buffer.putShort(MONO)
    buffer.putInt(sampleRate)
    buffer.putInt(sampleRate * BYTES_PER_SAMPLE)
    buffer.putShort(BYTES_PER_SAMPLE.toShort())
    buffer.putShort(BITS_PER_SAMPLE)
    buffer.put("data".toByteArray())
    buffer.putInt(dataBytes)
    samples.forEach(buffer::putShort)
    return buffer.array()
}

private const val WAV_HEADER_BYTES = 44
private const val RIFF_PREAMBLE_BYTES = 8
private const val FMT_CHUNK_BYTES = 16
private const val PCM_FORMAT: Short = 1
private const val MONO: Short = 1
private const val BYTES_PER_SAMPLE = 2
private const val BITS_PER_SAMPLE: Short = 16
