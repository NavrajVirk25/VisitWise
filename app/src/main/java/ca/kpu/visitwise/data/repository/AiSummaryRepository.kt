package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.ai.VisitSummary
import ca.kpu.visitwise.ai.summaryRequest
import ca.kpu.visitwise.data.remote.OllamaApi
import ca.kpu.visitwise.data.remote.isSameModel
import ca.kpu.visitwise.data.remote.parseChatReply
import ca.kpu.visitwise.data.remote.parseInstalledModels
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownServiceException

/** Why the local AI could not write a summary, in terms the patient (or developer) can act on. */
enum class AiProblem {
    /** Ollama is not running on the computer, or the phone cannot reach it. */
    NOT_RUNNING,

    /** Ollama is running, but the configured model has not been downloaded. */
    MODEL_MISSING,

    /** The model took too long, for example on a slow computer or a very long transcript. */
    TIMEOUT,

    /** The model answered, but not with a usable summary. */
    BAD_ANSWER,

    /** Anything else, such as Android refusing the connection. */
    OTHER,
}

/** The outcome of asking for a summary. */
sealed interface AiSummaryResult {
    data class Success(val summary: VisitSummary) : AiSummaryResult

    data class Failed(val problem: AiProblem) : AiSummaryResult
}

/** Whether the local AI is ready, for the AI tab's status line. */
sealed interface AiServerStatus {
    data object Ready : AiServerStatus

    data object ModelMissing : AiServerStatus

    data class NotReachable(val problem: AiProblem) : AiServerStatus
}

/**
 * The one place ViewModels go for AI visit summaries, written by [model] through Ollama on the
 * user's own computer.
 *
 * The transcript or notes must be scrubbed of names, contact details and ID numbers
 * (ca.kpu.visitwise.ai.scrubForAi) before they are passed in; doses and readings are kept. This
 * class sends them as given.
 *
 * @param api The Ollama server.
 * @param model The model to use, for example "qwen2.5:7b".
 */
class AiSummaryRepository(
    private val api: OllamaApi,
    val model: String,
) {

    /**
     * Asks the model for a summary of [scrubbedText]: a visit's transcript, or the patient's notes
     * when [fromNotes] is true. Can take up to a few minutes.
     */
    suspend fun summarize(scrubbedText: String, fromNotes: Boolean = false): AiSummaryResult =
        try {
            val body = summaryRequest(model, scrubbedText, fromNotes).toRequestBody(JSON)
            val reply = parseChatReply(api.chat(body).string())
            val summary = reply?.let(VisitSummary::fromJson)
            if (summary == null) AiSummaryResult.Failed(AiProblem.BAD_ANSWER) else AiSummaryResult.Success(summary)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The exception's text is not shown or logged: it could contain the transcript.
            AiSummaryResult.Failed(problemFor(e))
        }

    /** Checks that Ollama answers and has [model] downloaded. */
    suspend fun checkServer(): AiServerStatus =
        try {
            val installed = parseInstalledModels(api.installedModels().string())
            if (installed.any { isSameModel(it, model) }) AiServerStatus.Ready else AiServerStatus.ModelMissing
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AiServerStatus.NotReachable(problemFor(e))
        }

    private companion object {
        val JSON = "application/json".toMediaType()

        /** Ollama answers 404 when the requested model is not downloaded. */
        const val NOT_FOUND = 404

        /**
         * Sorts a failure. Android's refusal of plain HTTP (UnknownServiceException) and a timeout
         * are both IOExceptions, so they are checked before the general "cannot reach" case.
         */
        fun problemFor(error: Exception): AiProblem = when (error) {
            is SocketTimeoutException -> AiProblem.TIMEOUT
            is UnknownServiceException -> AiProblem.OTHER
            is IOException -> AiProblem.NOT_RUNNING
            is HttpException -> if (error.code() == NOT_FOUND) AiProblem.MODEL_MISSING else AiProblem.OTHER
            is IllegalArgumentException -> AiProblem.BAD_ANSWER
            else -> AiProblem.OTHER
        }
    }
}
