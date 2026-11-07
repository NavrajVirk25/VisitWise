package ca.kpu.visitwise.data.remote

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer

/**
 * Stand-in for Ollama. Replies to every chat with [replyContent] as the AI's message (or throws
 * [error]), lists [models] as downloaded, and keeps each request body for tests to inspect.
 */
class FakeOllamaApi : OllamaApi {

    /** The AI's message text, normally the summary's JSON. */
    var replyContent: String = """{"overview":"You had a check-up.","discussed":[],"prescribed":[],""" +
        """"suggested":[],"instructions":[],"followUps":[]}"""

    /** The downloaded models /api/tags reports. */
    var models: List<String> = listOf("qwen2.5:7b")

    /** Thrown by every request while set. */
    var error: Throwable? = null

    /** The JSON body of each chat request. */
    val chatRequests = mutableListOf<String>()

    override suspend fun chat(request: RequestBody): ResponseBody {
        chatRequests += Buffer().also(request::writeTo).readUtf8()
        error?.let { throw it }
        val escaped = replyContent.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
        return """{"model":"qwen2.5:7b","message":{"role":"assistant","content":"$escaped"},"done":true}"""
            .toResponseBody(JSON)
    }

    override suspend fun installedModels(): ResponseBody {
        error?.let { throw it }
        val list = models.joinToString(",") { """{"name":"$it","model":"$it"}""" }
        return """{"models":[$list]}""".toResponseBody(JSON)
    }

    private companion object {
        val JSON = "application/json".toMediaType()
    }
}
