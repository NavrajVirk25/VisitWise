package ca.kpu.visitwise.data.remote

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * Stand-in for Health Canada's online service. Answers with the JSON text tests set, or throws
 * [error], and records each request.
 */
class FakeHealthCanadaApi : HealthCanadaApi {

    /** JSON returned for any product request. */
    var productsJson: String = "[]"

    /** JSON returned for each drug code's ingredient request. */
    val ingredientsJson = mutableMapOf<Int, String>()

    /** Thrown by every request while set. */
    var error: Throwable? = null

    /** Each request, for example "din=00878928" or "ingredients=12938". */
    val requests = mutableListOf<String>()

    override suspend fun productsByDin(din: String, language: String, type: String): ResponseBody =
        answer("din=$din", productsJson)

    override suspend fun productsByBrandName(brandName: String, language: String, type: String): ResponseBody =
        answer("brand=$brandName", productsJson)

    override suspend fun activeIngredients(drugCode: Int, language: String, type: String): ResponseBody =
        answer("ingredients=$drugCode", ingredientsJson[drugCode] ?: "[]")

    private fun answer(request: String, json: String): ResponseBody {
        requests += request
        error?.let { throw it }
        return json.toResponseBody(JSON)
    }

    private companion object {
        val JSON = "application/json".toMediaType()
    }
}
