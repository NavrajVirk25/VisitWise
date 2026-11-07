package ca.kpu.visitwise.data.remote

import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import java.net.SocketTimeoutException

/**
 * Stand-in for MedlinePlus Connect. Answers each medicine name with articles titled as in
 * [entriesByName], times out for names in [failing], and records the names asked for.
 */
class FakeMedlinePlusConnect : MedlinePlusConnectApi {
    val entriesByName = mutableMapOf<String, List<String>>()
    val failing = mutableSetOf<String>()
    val asked = mutableListOf<String>()

    override suspend fun medicineInformation(
        name: String,
        codeSystem: String,
        responseType: String,
        language: String,
    ): ResponseBody {
        asked += name
        if (name in failing) throw SocketTimeoutException()
        val entries = entriesByName[name].orEmpty().joinToString(",") { title ->
            """{"title":{"_value":"$title"},"link":[{"href":"https://medlineplus.gov/$title"}],""" +
                """"summary":{"_value":"About $title"}}"""
        }
        return """{"feed":{"entry":[$entries]}}""".toResponseBody()
    }
}

/** Stand-in for MedlinePlus's health topic search; answers every word with [xml]. */
class FakeMedlinePlusTopics : MedlinePlusTopicsApi {
    var xml = "<nlmSearchResult/>"
    val asked = mutableListOf<String>()

    override suspend fun healthTopics(term: String, maxResults: Int, database: String): ResponseBody {
        asked += term
        return xml.toResponseBody()
    }
}
