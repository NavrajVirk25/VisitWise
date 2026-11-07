package ca.kpu.visitwise.data.remote

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import java.net.ConnectException

/**
 * Stand-in for whisper.cpp's server. Answers each transcription with the next of [replies]
 * (or "" when they run out), fails everything while [isDown], and counts what it received.
 */
class FakeWhisperApi(var isDown: Boolean = false) : WhisperApi {

    /** The words to answer with, in order. */
    val replies = ArrayDeque<String>()

    /** How many audio files were sent. */
    var received = 0
        private set

    override suspend fun transcribe(
        file: MultipartBody.Part,
        responseFormat: RequestBody,
        temperature: RequestBody,
    ): ResponseBody {
        if (isDown) throw ConnectException()
        received++
        val text = (replies.removeFirstOrNull() ?: "").replace("\"", "\\\"")
        return """{"text":" $text\n"}""".toResponseBody(JSON)
    }

    override suspend fun ping(): ResponseBody {
        if (isDown) throw ConnectException()
        return "".toResponseBody(JSON)
    }

    private companion object {
        val JSON = "application/json".toMediaType()
    }
}
