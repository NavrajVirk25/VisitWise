package ca.kpu.visitwise.visits

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks where recorded audio is cut into pieces for Whisper. */
class SpeechChunkerTest {

    private val chunker = SpeechChunker()

    /** One 30 ms frame at 16 kHz with a steady loudness of [level]. */
    private fun frame(level: Int) = ShortArray(480) { if (it % 2 == 0) level.toShort() else (-level).toShort() }

    /** [ms] of audio at [level], returning everything the chunker hands on. */
    private fun feed(ms: Int, level: Int): List<ChunkerOutput> =
        (0 until ms / 30).flatMap { chunker.accept(frame(level)) }

    @Test
    fun speechThenAPause_isOnePiece() {
        feed(600, level = 100)
        val duringSpeech = feed(2_000, level = 8_000)
        val afterPause = feed(900, level = 100)

        assertTrue(duringSpeech.isEmpty())
        val piece = afterPause.single() as ChunkerOutput.Speech
        assertTrue(piece.samples.size >= 16_000 * 2)
        assertEquals(0L, piece.startMs)
    }

    @Test
    fun theNextPiece_startsWhereItBegan() {
        feed(600, level = 100)
        feed(2_000, level = 8_000)
        feed(900, level = 100)

        feed(2_000, level = 8_000)
        val second = feed(900, level = 100).single() as ChunkerOutput.Speech

        // It starts right after the first piece was cut (about 3.3 s in), so it includes the
        // quiet just before the next words, and before those words start at 3.5 s.
        assertTrue(second.startMs in 3_000L..3_500L)
    }

    @Test
    fun longSilence_isReportedAndNeverSent() {
        val outputs = feed(10_500, level = 100)

        assertEquals(listOf(ChunkerOutput.Silence, ChunkerOutput.Silence), outputs)
    }

    @Test
    fun nonStopSpeech_isCutAtTheLongestPieceLength() {
        feed(600, level = 100)
        // Speech rises and falls with each syllable; it never pauses long enough to cut.
        val outputs = (0 until 100).flatMap { feed(150, level = 8_000) + feed(60, level = 1_000) }

        assertEquals(1, outputs.size)
        assertTrue(outputs.single() is ChunkerOutput.Speech)
    }

    @Test
    fun aSteadyHum_isTreatedAsBackgroundNoise() {
        // A fan or fridge: loud but unchanging. After a moment it counts as noise, not speech.
        feed(600, level = 100)
        val outputs = feed(15_000, level = 8_000)

        assertTrue(outputs.contains(ChunkerOutput.Silence))
    }

    @Test
    fun cut_endsThePieceNow_butOnlyIfItHasSpeech() {
        feed(600, level = 100)
        assertNull(chunker.cut())

        feed(600, level = 100)
        feed(1_000, level = 8_000)
        assertTrue(chunker.cut() is ChunkerOutput.Speech)
    }

    @Test
    fun quietRoomOrLoudRoom_speechStandsOutFromTheNoise() {
        // A noisy room: the hum is loud, but speech is still well above it.
        feed(2_000, level = 1_500)
        feed(2_000, level = 9_000)
        val piece = feed(900, level = 1_500)

        assertTrue(piece.single() is ChunkerOutput.Speech)
    }
}
