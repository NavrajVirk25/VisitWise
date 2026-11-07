package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.remote.FakeOllamaApi
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownServiceException

/** Checks asking the local AI for a summary and reporting what went wrong. */
class AiSummaryRepositoryTest {

    private val api = FakeOllamaApi()
    private val repository = AiSummaryRepository(api, "qwen2.5:7b")

    @Test
    fun summary_isReadFromTheReply() = runTest {
        api.replyContent = """{"overview":"You had a check-up.","prescribed":["Amlodipine 5 mg"]}"""

        val result = repository.summarize("Doctor: Hello.") as AiSummaryResult.Success

        assertEquals(listOf("Amlodipine 5 mg"), result.summary.prescribed)
        assertTrue(api.chatRequests.single().contains("Doctor: Hello."))
    }

    @Test
    fun unreadableReply_isBadAnswer() = runTest {
        api.replyContent = "Sorry, I can't help with that."

        assertEquals(AiSummaryResult.Failed(AiProblem.BAD_ANSWER), repository.summarize("Doctor: Hello."))
    }

    @Test
    fun ollamaNotRunning_isNotRunning() = runTest {
        api.error = ConnectException("Connection refused")

        assertEquals(AiSummaryResult.Failed(AiProblem.NOT_RUNNING), repository.summarize("Doctor: Hello."))
    }

    @Test
    fun modelNotDownloaded_isModelMissing() = runTest {
        api.error = HttpException(Response.error<Any>(404, """{"error":"model not found"}""".toResponseBody()))

        assertEquals(AiSummaryResult.Failed(AiProblem.MODEL_MISSING), repository.summarize("Doctor: Hello."))
    }

    @Test
    fun slowModel_isTimeout() = runTest {
        api.error = SocketTimeoutException()

        assertEquals(AiSummaryResult.Failed(AiProblem.TIMEOUT), repository.summarize("Doctor: Hello."))
    }

    @Test
    fun plainHttpRefused_isOther_notNotRunning() = runTest {
        // What Android throws when the network security config does not allow the address.
        api.error = UnknownServiceException("CLEARTEXT communication not permitted")

        assertEquals(AiSummaryResult.Failed(AiProblem.OTHER), repository.summarize("Doctor: Hello."))
    }

    @Test
    fun serverCheck_reportsReadyMissingOrUnreachable() = runTest {
        assertEquals(AiServerStatus.Ready, repository.checkServer())

        api.models = listOf("llama3.2:3b")
        assertEquals(AiServerStatus.ModelMissing, repository.checkServer())

        api.error = ConnectException()
        assertEquals(AiServerStatus.NotReachable(AiProblem.NOT_RUNNING), repository.checkServer())
    }
}
