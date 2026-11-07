package ca.kpu.visitwise.data.remote

import ca.kpu.visitwise.data.drugs.DrugIngredientInfo
import ca.kpu.visitwise.data.drugs.formatStrength
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Health Canada's Drug Product Database API. Used only for products missing from the bundled
 * copy, such as ones approved after this version of the app was built.
 *
 * Its certificate chain ends at a root that older Android versions do not trust; see
 * res/xml/network_security_config.xml.
 */
interface HealthCanadaApi {

    /** Products with this DIN (normally one). */
    @GET("drugproduct/")
    suspend fun productsByDin(
        @Query("din") din: String,
        @Query("lang") language: String = LANGUAGE,
        @Query("type") type: String = TYPE,
    ): ResponseBody

    /** Products whose brand name contains [brandName]. */
    @GET("drugproduct/")
    suspend fun productsByBrandName(
        @Query("brandname") brandName: String,
        @Query("lang") language: String = LANGUAGE,
        @Query("type") type: String = TYPE,
    ): ResponseBody

    /** Active ingredients of the product with Health Canada's internal [drugCode]. */
    @GET("activeingredient/")
    suspend fun activeIngredients(
        @Query("id") drugCode: Int,
        @Query("lang") language: String = LANGUAGE,
        @Query("type") type: String = TYPE,
    ): ResponseBody

    companion object {
        const val BASE_URL = "https://health-products.canada.ca/api/drug/"
        private const val LANGUAGE = "en"
        private const val TYPE = "json"
    }
}

/**
 * A product as the live service describes it.
 *
 * @property drugCode Health Canada's internal number, needed to ask for the ingredients.
 * @property className "Human", "Veterinary" and so on.
 */
data class LiveDrugProduct(
    val drugCode: Int,
    val din: String,
    val brandName: String,
    val company: String?,
    val className: String?,
)

/**
 * Reads a product answer. The service sends a list, but it has also been seen sending a single
 * object when exactly one product matches, which its documentation does not mention, so both
 * are accepted. Entries without a drug code, DIN or brand name are skipped.
 */
fun parseLiveProducts(json: String): List<LiveDrugProduct> =
    Json.parseToJsonElement(json).asObjects().mapNotNull { item ->
        LiveDrugProduct(
            drugCode = (item["drug_code"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null,
            din = item.text("drug_identification_number") ?: return@mapNotNull null,
            brandName = item.text("brand_name") ?: return@mapNotNull null,
            company = item.text("company_name"),
            className = item.text("class_name"),
        )
    }

/** Reads an active-ingredient answer, accepting a list or a single object like [parseLiveProducts]. */
fun parseLiveIngredients(json: String): List<DrugIngredientInfo> =
    Json.parseToJsonElement(json).asObjects().mapNotNull { item ->
        DrugIngredientInfo(
            name = item.text("ingredient_name") ?: return@mapNotNull null,
            strength = formatStrength(
                item.text("strength"),
                item.text("strength_unit"),
                item.text("dosage_value"),
                item.text("dosage_unit"),
            ),
        )
    }

/** The objects in a list, or the object itself when the service sent just one. */
private fun JsonElement.asObjects(): List<JsonObject> = when (this) {
    is JsonArray -> filterIsInstance<JsonObject>()
    is JsonObject -> listOf(this)
    else -> emptyList()
}

/** The trimmed text of [key], or null when it is missing, null or empty. */
private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }
