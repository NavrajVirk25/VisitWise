package ca.kpu.visitwise.visits

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Checks loudness, the volume boost and the WAV file sent to Whisper. */
class PcmAudioTest {

    @Test
    fun rms_ofSilenceIsZero_andOfASteadyToneIsItsLevel() {
        assertEquals(0.0, rms(ShortArray(100)), 0.0)
        assertEquals(1000.0, rms(ShortArray(100) { if (it % 2 == 0) 1000 else -1000 }), 0.001)
        assertEquals(0.0, rms(ShortArray(0)), 0.0)
    }

    @Test
    fun quietAudio_isBoostedTo90PercentPeak() {
        val louder = normalizeVolume(shortArrayOf(1000, -2000, 500))

        // Peak 2000 becomes about 29490 (90% of 32767): a gain of about 14.7.
        assertEquals(-29490.0, louder[1].toDouble(), 2.0)
        assertEquals(14745.0, louder[0].toDouble(), 2.0)
    }

    @Test
    fun boost_isCapped_soFaintNoiseIsNotBlownUp() {
        val louder = normalizeVolume(shortArrayOf(10, -10), maxGain = 20.0)

        assertArrayEquals(shortArrayOf(200, -200), louder)
    }

    @Test
    fun loudOrSilentAudio_isLeftAlone() {
        val loud = shortArrayOf(30000, -31000)
        val silent = ShortArray(5)

        assertSame(loud, normalizeVolume(loud))
        assertSame(silent, normalizeVolume(silent))
    }

    @Test
    fun wavFile_hasAStandardHeaderThenTheSamples() {
        val wav = wavFile(shortArrayOf(1, -1, 256))
        val bytes = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)

        assertEquals(44 + 6, wav.size)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals(36 + 6, bytes.getInt(4))
        assertEquals("WAVEfmt ", String(wav, 8, 8))
        assertEquals(1.toShort(), bytes.getShort(20))
        assertEquals(1.toShort(), bytes.getShort(22))
        assertEquals(16_000, bytes.getInt(24))
        assertEquals(32_000, bytes.getInt(28))
        assertEquals(16.toShort(), bytes.getShort(34))
        assertEquals("data", String(wav, 36, 4))
        assertEquals(6, bytes.getInt(40))
        assertEquals(256.toShort(), bytes.getShort(48))
    }
}
