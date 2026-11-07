package ca.kpu.visitwise.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

/**
 * Ollama, a local AI server running on the patient's (or developer's) own computer. VisitWise
 * uses it to write plain-language visit summaries, so the transcript never goes to an online AI
 * service. Its address and model come from BuildConfig (set in local.properties).
 */
interface OllamaApi {

    /** One chat turn; the body is built by ca.kpu.visitwise.ai.summaryRequest. */
    @POST("api/chat")
    suspend fun chat(@Body request: RequestBody): ResponseBody

    /** The models downloaded on the computer, to check the configured one is there. */
    @GET("api/tags")
    suspend fun installedModels(): ResponseBody
}

/** The text of the AI's reply in a non-streamed /api/chat answer, or null if there is none. */
fun parseChatReply(json: String): String? {
    val answer = Json.parseToJsonElement(json) as? JsonObject ?: return null
    val message = answer["message"] as? JsonObject ?: return null
    return (message["content"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
}

/** The names of the downloaded models in an /api/tags answer, for example "qwen2.5:7b". */
fun parseInstalledModels(json: String): List<String> {
    val models = (Json.parseToJsonElement(json) as? JsonObject)?.get("models") as? JsonArray ?: return emptyList()
    return models.mapNotNull { ((it as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull }
}

/**
 * True when [installed] is the model [wanted]. Ollama adds ":latest" to a name given without a
 * size, so "llama3.2" matches "llama3.2:latest".
 */
fun isSameModel(installed: String, wanted: String): Boolean =
    installed == wanted || (':' !in wanted && installed == "$wanted:latest")
