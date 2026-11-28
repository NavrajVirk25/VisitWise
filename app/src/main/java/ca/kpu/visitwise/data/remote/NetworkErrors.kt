package ca.kpu.visitwise.data.remote

import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/**
 * Why an online lookup failed, in terms the patient can act on.
 *
 * Kept apart on purpose: the first test version reported every failure as "No internet",
 * which hid a certificate problem and a server that was down.
 */
enum class NetworkError {
    /** The phone is offline or the server's address could not be found. */
    NO_CONNECTION,

    /** The server took too long to answer. */
    TIMEOUT,

    /** The server's identity could not be checked, so nothing was sent or read. */
    SECURE_CONNECTION,

    /** The server answered with an error, for example because it is down. */
    SERVICE_DOWN,

    /** The answer was not in the expected form, or something else went wrong. */
    UNEXPECTED,
}

/**
 * Sorts [error], thrown by a network call, into a [NetworkError].
 *
 * The order matters: a certificate failure and a timeout are both kinds of IOException, so they
 * are checked before the general "no connection" case.
 */
fun networkErrorFor(error: Throwable): NetworkError = when (error) {
    is SSLException -> NetworkError.SECURE_CONNECTION
    is SocketTimeoutException -> NetworkError.TIMEOUT
    is UnknownHostException, is ConnectException -> NetworkError.NO_CONNECTION
    // 429 means the server is too busy for this app right now (Overpass sends it when many
    // people use it at once), which the patient can treat like a server that is down.
    is HttpException ->
        if (error.code() >= SERVER_ERROR || error.code() == TOO_MANY_REQUESTS) {
            NetworkError.SERVICE_DOWN
        } else {
            NetworkError.UNEXPECTED
        }
    is IOException -> NetworkError.NO_CONNECTION
    else -> NetworkError.UNEXPECTED
}

/** HTTP status codes from 500 up mean the server itself failed. */
private const val SERVER_ERROR = 500

/** HTTP status code for "too many requests". */
private const val TOO_MANY_REQUESTS = 429

/**
 * The single HTTP client every online lookup shares, so they share one connection pool.
 * Lookups give up after 15 seconds instead of leaving the patient waiting.
 *
 * Health Canada's certificate is trusted through res/xml/network_security_config.xml; nothing
 * here weakens certificate checks.
 */
fun createHttpClient(): OkHttpClient =
    OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

/**
 * A Retrofit instance for [baseUrl] on the shared [client]. The APIs return the raw response
 * body, which the parsing functions read, so no converter is added.
 */
fun createRetrofit(client: OkHttpClient, baseUrl: String): Retrofit =
    Retrofit.Builder()
        .client(client)
        .baseUrl(baseUrl)
        .build()

private const val TIMEOUT_SECONDS = 15L
