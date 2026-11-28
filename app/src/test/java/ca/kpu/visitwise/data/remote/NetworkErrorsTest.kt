package ca.kpu.visitwise.data.remote

import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

/** Checks that each kind of failure gets its own message instead of all being "no internet". */
class NetworkErrorsTest {

    @Test
    fun certificateFailure_isSecureConnection_notNoInternet() {
        // The bug from the first test app: this is an IOException, so it was shown as "No internet".
        val error = SSLHandshakeException("Trust anchor for certification path not found.")

        assertEquals(NetworkError.SECURE_CONNECTION, networkErrorFor(error))
    }

    @Test
    fun timeout_isTimeout() {
        assertEquals(NetworkError.TIMEOUT, networkErrorFor(SocketTimeoutException()))
    }

    @Test
    fun offline_isNoConnection() {
        assertEquals(NetworkError.NO_CONNECTION, networkErrorFor(UnknownHostException()))
        assertEquals(NetworkError.NO_CONNECTION, networkErrorFor(ConnectException()))
        assertEquals(NetworkError.NO_CONNECTION, networkErrorFor(IOException()))
    }

    @Test
    fun serverError_isServiceDown() {
        val error = HttpException(Response.error<Any>(503, "".toResponseBody()))

        assertEquals(NetworkError.SERVICE_DOWN, networkErrorFor(error))
    }

    @Test
    fun tooManyRequests_isServiceDown() {
        // Overpass answers 429 when it is busy; to the patient that is the same as a busy server.
        val error = HttpException(Response.error<Any>(429, "".toResponseBody()))

        assertEquals(NetworkError.SERVICE_DOWN, networkErrorFor(error))
    }

    @Test
    fun badRequestOrBadAnswer_isUnexpected() {
        val badRequest = HttpException(Response.error<Any>(400, "".toResponseBody()))

        assertEquals(NetworkError.UNEXPECTED, networkErrorFor(badRequest))
        assertEquals(NetworkError.UNEXPECTED, networkErrorFor(IllegalArgumentException("bad JSON")))
    }
}
