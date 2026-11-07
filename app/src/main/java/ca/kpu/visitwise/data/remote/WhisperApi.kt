package ca.kpu.visitwise.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

/**
 * whisper.cpp's server: Whisper speech-to-text running on the user's own computer, much more
 * accurate than the phone's built-in recogniser, especially with the emulator's quiet
 * microphone. Its address comes from BuildConfig (set in local.properties).
 */
interface WhisperApi {

    /** Transcribes one WAV [file]. */
    @Multipart
    @POST("inference")
    suspend fun transcribe(
        @Part file: MultipartBody.Part,
        @Part("response_format") responseFormat: RequestBody,
        @Part("temperature") temperature: RequestBody,
    ): ResponseBody

    /** The server's home page; any answer means it is running. */
    @GET("./")
    suspend fun ping(): ResponseBody
}

/**
 * The words in a whisper.cpp answer, tidied: Whisper marks non-speech with tags such as
 * "[BLANK_AUDIO]", "(coughing)" or "*thud*", which are removed, and spaces are collapsed. Empty
 * when nothing was said.
 */
fun parseWhisperText(json: String): String {
    val text = ((Json.parseToJsonElement(json) as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull.orEmpty()
    val words = text.replace(NON_SPEECH_TAG, " ").replace(WHITESPACE, " ").trim()
    return if (isSilencePhrase(words)) "" else words
}

/**
 * True when a whole piece of audio came back as one of the phrases Whisper is known to "hear"
 * in near-silence, such as "you" or "Thanks for watching". Only a piece that is nothing but
 * such a phrase is dropped, so a real "Thank you, doctor." is kept.
 */
private fun isSilencePhrase(words: String): Boolean =
    words.lowercase().replace(PUNCTUATION, "").trim() in SILENCE_PHRASES

private val SILENCE_PHRASES = setOf("you", "you you", "thanks for watching", "thank you for watching", "bye")

private val PUNCTUATION = Regex("[^a-z ]")

/** "[BLANK_AUDIO]", "[ Silence ]", "(coughing)", "*thud*" and the like. */
private val NON_SPEECH_TAG = Regex("\\[[^\\]]*]|\\([^)]*\\)|\\*[^*]*\\*")

private val WHITESPACE = Regex("\\s+")
