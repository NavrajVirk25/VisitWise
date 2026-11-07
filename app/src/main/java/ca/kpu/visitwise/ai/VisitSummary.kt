package ca.kpu.visitwise.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.Serializable

/**
 * A plain-language summary of one visit, written by the local AI from the transcript and then
 * checked (and possibly corrected) by the patient. Stored as JSON in Visit.summaryJson.
 *
 * Prescribed and suggested medicines are kept apart on purpose: in testing, an AI listed
 * acetaminophen as a new medicine when the doctor had only said the patient could take it.
 *
 * @property overview One or two sentences about the visit.
 * @property discussed The main topics and what the doctor said about each.
 * @property prescribed Medicines the doctor started or changed, with how to take them.
 * @property suggested Medicines the doctor only mentioned or suggested.
 * @property instructions What the patient should do or watch for.
 * @property followUps Tests, appointments or calls to arrange.
 */
data class VisitSummary(
    val overview: String,
    val discussed: List<String> = emptyList(),
    val prescribed: List<String> = emptyList(),
    val suggested: List<String> = emptyList(),
    val instructions: List<String> = emptyList(),
    val followUps: List<String> = emptyList(),
) {
    /** True when there is nothing in any section. */
    val isEmpty: Boolean
        get() = overview.isBlank() &&
            listOf(discussed, prescribed, suggested, instructions, followUps).all { it.isEmpty() }

    /** This summary as the JSON text stored in Visit.summaryJson. */
    fun toJson(): String = buildJsonObject {
        put(KEY_OVERVIEW, overview)
        putList(KEY_DISCUSSED, discussed)
        putList(KEY_PRESCRIBED, prescribed)
        putList(KEY_SUGGESTED, suggested)
        putList(KEY_INSTRUCTIONS, instructions)
        putList(KEY_FOLLOW_UPS, followUps)
    }.toString()

    /** This summary as editable text, one list item per line. */
    fun toDraft(): SummaryDraft = SummaryDraft(
        overview = overview,
        discussed = discussed.joinToString("\n"),
        prescribed = prescribed.joinToString("\n"),
        suggested = suggested.joinToString("\n"),
        instructions = instructions.joinToString("\n"),
        followUps = followUps.joinToString("\n"),
    )

    companion object {
        // The same keys are used in the JSON schema the AI must follow, so they are defined once.
        const val KEY_OVERVIEW = "overview"
        const val KEY_DISCUSSED = "discussed"
        const val KEY_PRESCRIBED = "prescribed"
        const val KEY_SUGGESTED = "suggested"
        const val KEY_INSTRUCTIONS = "instructions"
        const val KEY_FOLLOW_UPS = "followUps"

        /** Every list section's key, in the order they are shown. */
        val LIST_KEYS = listOf(KEY_DISCUSSED, KEY_PRESCRIBED, KEY_SUGGESTED, KEY_INSTRUCTIONS, KEY_FOLLOW_UPS)

        /**
         * Reads a summary from JSON: the AI's answer or a stored summary. Lenient on purpose, since
         * a small model's answer is not always perfect: a missing section becomes empty, blank
         * items are dropped, and a stray ```json fence around the answer is ignored. Returns null
         * when the text is not a JSON object or holds nothing at all.
         */
        fun fromJson(text: String): VisitSummary? {
            val json = runCatching {
                Json.parseToJsonElement(text.trim().removeSurrounding("```json", "```").trim()) as? JsonObject
            }.getOrNull() ?: return null
            return VisitSummary(
                overview = (json[KEY_OVERVIEW] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty(),
                discussed = json.list(KEY_DISCUSSED),
                prescribed = json.list(KEY_PRESCRIBED),
                suggested = json.list(KEY_SUGGESTED),
                instructions = json.list(KEY_INSTRUCTIONS),
                followUps = json.list(KEY_FOLLOW_UPS),
            ).takeUnless { it.isEmpty }
        }

        private fun JsonObject.list(key: String): List<String> =
            (this[key] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                .filter { it.isNotEmpty() }

        private fun JsonObjectBuilder.putList(key: String, items: List<String>) {
            putJsonArray(key) { items.forEach { add(JsonPrimitive(it)) } }
        }
    }
}

/**
 * A summary being checked by the patient, kept as the text in each field (one list item per
 * line), so half-finished edits are not lost.
 *
 * Serializable so it can be stored in a SavedStateHandle and survive rotation and the system
 * closing the app in the background.
 */
data class SummaryDraft(
    val overview: String = "",
    val discussed: String = "",
    val prescribed: String = "",
    val suggested: String = "",
    val instructions: String = "",
    val followUps: String = "",
) : Serializable {

    /** The checked summary: one list item per non-blank line. */
    fun toSummary(): VisitSummary = VisitSummary(
        overview = overview.trim(),
        discussed = discussed.lines(),
        prescribed = prescribed.lines(),
        suggested = suggested.lines(),
        instructions = instructions.lines(),
        followUps = followUps.lines(),
    )

    /** One item per line, without blank lines or the bullets a patient might type. */
    private fun String.lines(): List<String> =
        split('\n').map { it.trim().removePrefix("•").removePrefix("-").trim() }.filter { it.isNotEmpty() }

    private companion object {
        /** Version of this class's saved form; raise it if fields change incompatibly. */
        const val serialVersionUID = 1L
    }
}

/** The editable fields of a [SummaryDraft]. */
enum class SummaryField {
    OVERVIEW,
    DISCUSSED,
    PRESCRIBED,
    SUGGESTED,
    INSTRUCTIONS,
    FOLLOW_UPS,
}

/** [draft] with [field] set to [text]. */
fun SummaryDraft.with(field: SummaryField, text: String): SummaryDraft = when (field) {
    SummaryField.OVERVIEW -> copy(overview = text)
    SummaryField.DISCUSSED -> copy(discussed = text)
    SummaryField.PRESCRIBED -> copy(prescribed = text)
    SummaryField.SUGGESTED -> copy(suggested = text)
    SummaryField.INSTRUCTIONS -> copy(instructions = text)
    SummaryField.FOLLOW_UPS -> copy(followUps = text)
}
