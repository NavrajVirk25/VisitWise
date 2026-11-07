package ca.kpu.visitwise.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.ResponseBody
import org.w3c.dom.Element
import retrofit2.http.GET
import retrofit2.http.Query
import javax.xml.parsers.DocumentBuilderFactory

/**
 * MedlinePlus Connect (U.S. National Library of Medicine): plain-language drug information,
 * found by ingredient name.
 */
interface MedlinePlusConnectApi {

    /** Drug information pages for the medicine called [name], for example "amlodipine". */
    @GET("service")
    suspend fun medicineInformation(
        @Query("mainSearchCriteria.v.dn") name: String,
        @Query("mainSearchCriteria.v.cs") codeSystem: String = RXNORM,
        @Query("knowledgeResponseType") responseType: String = "application/json",
        @Query("informationRecipient.languageCode.c") language: String = "en",
    ): ResponseBody

    companion object {
        const val BASE_URL = "https://connect.medlineplus.gov/"

        /** Identifies RxNorm, the U.S. list of medicine names, as the kind of name being sent. */
        private const val RXNORM = "2.16.840.1.113883.6.88"
    }
}

/**
 * MedlinePlus's health topic search: plain-language explanations of conditions and terms such
 * as "hypertension". It answers in XML.
 */
interface MedlinePlusTopicsApi {

    /** The best [maxResults] health topics for [term]. */
    @GET("query")
    suspend fun healthTopics(
        @Query("term") term: String,
        @Query("retmax") maxResults: Int,
        @Query("db") database: String = "healthTopics",
    ): ResponseBody

    companion object {
        const val BASE_URL = "https://wsearch.nlm.nih.gov/ws/"
    }
}

/**
 * One MedlinePlus page, shortened to what the app shows.
 *
 * @property summaryHtml The summary, with simple HTML (paragraphs and lists) as MedlinePlus
 * writes it; the screen turns it into formatted text.
 * @property url The full page on medlineplus.gov.
 */
data class HealthArticle(
    val title: String,
    val summaryHtml: String,
    val url: String,
)

/** Reads a MedlinePlus Connect answer: one article per entry in its feed. */
fun parseConnectArticles(json: String): List<HealthArticle> {
    val entries = ((Json.parseToJsonElement(json) as? JsonObject)?.get("feed") as? JsonObject)?.get("entry")
    val list = when (entries) {
        is JsonArray -> entries.filterIsInstance<JsonObject>()
        is JsonObject -> listOf(entries)
        else -> emptyList()
    }
    return list.mapNotNull { entry ->
        val link = (entry["link"] as? JsonArray)?.firstOrNull() as? JsonObject
        HealthArticle(
            title = entry["title"].value() ?: return@mapNotNull null,
            summaryHtml = entry["summary"].value().orEmpty(),
            url = (link?.get("href") as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null,
        )
    }
}

/** The "_value" text inside one of Connect's {"_value": ...} wrappers. */
private fun JsonElement?.value(): String? =
    ((this as? JsonObject)?.get("_value") as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }

/**
 * Reads a health topic search answer: one article per <document>. The search marks matched
 * words with <span> tags inside the title, which are removed.
 */
fun parseHealthTopics(xml: String): List<HealthArticle> {
    val factory = DocumentBuilderFactory.newInstance().apply {
        isExpandEntityReferences = false
        // Refuse documents that declare their own entities. Not every parser supports this
        // switch (Android's ignores such declarations anyway), so a refusal to set it is fine.
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
    }
    val documents = factory.newDocumentBuilder()
        .parse(xml.byteInputStream())
        .getElementsByTagName("document")
    return (0 until documents.length).mapNotNull { index ->
        val document = documents.item(index) as Element
        val contents = document.getElementsByTagName("content")
        fun content(name: String): String? = (0 until contents.length)
            .map { contents.item(it) as Element }
            .firstOrNull { it.getAttribute("name") == name }
            ?.textContent?.trim()?.ifEmpty { null }
        HealthArticle(
            title = content("title")?.replace(HTML_TAG, "") ?: return@mapNotNull null,
            summaryHtml = content("FullSummary").orEmpty(),
            url = document.getAttribute("url").ifEmpty { return@mapNotNull null },
        )
    }
}

private val HTML_TAG = Regex("<[^>]+>")
