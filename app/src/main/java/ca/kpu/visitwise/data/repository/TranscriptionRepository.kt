package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.remote.WhisperApi
import ca.kpu.visitwise.data.remote.parseWhisperText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

/** The outcome of transcribing one piece of audio. */
sealed interface TranscribeResult {
    /** The words, or an empty text when the piece had no speech after all. */
    data class Success(val text: String) : TranscribeResult

    /** Whisper could not be reached or did not answer properly. */
    data object Failed : TranscribeResult
}

/**
 * The one place the record-visit screen goes for Whisper transcription, from whisper.cpp's
 * server on the user's own computer. Audio is sent there only, never to an online service.
 */
class TranscriptionRepository(private val api: WhisperApi) {

    /** True when the Whisper server answers within a couple of seconds. */
    suspend fun isAvailable(): Boolean =
        withTimeoutOrNull(AVAILABILITY_TIMEOUT_MILLIS) {
            try {
                api.ping().close()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
        } ?: false

    /** Transcribes one WAV file of speech. */
    suspend fun transcribe(wav: ByteArray): TranscribeResult =
        try {
            val file = MultipartBody.Part.createFormData("file", "speech.wav", wav.toRequestBody(WAV))
            val answer = api.transcribe(file, "json".toRequestBody(TEXT), "0.0".toRequestBody(TEXT))
            TranscribeResult.Success(parseWhisperText(answer.string()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The exception's text is not shown or logged: it could contain the patient's words.
            TranscribeResult.Failed
        }

    private companion object {
        const val AVAILABILITY_TIMEOUT_MILLIS = 2_500L
        val WAV = "audio/wav".toMediaType()
        val TEXT = "text/plain".toMediaType()
    }
}
