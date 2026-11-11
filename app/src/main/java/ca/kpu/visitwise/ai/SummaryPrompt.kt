package ca.kpu.visitwise.ai

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The instructions the AI follows. The rules come from the project plan and from testing: the
 * AI explains and organises but never diagnoses, adds nothing that was not said, and keeps
 * prescribed and merely suggested medicines apart.
 *
 * Recording no longer asks who is speaking, so the AI works out from the content who is the
 * doctor and who is the patient; older transcripts with "Doctor:" and "Patient:" labels still
 * work. Allergies are asked for by name because, in testing, the model left them out otherwise.
 */
const val SUMMARY_INSTRUCTIONS = """You help a patient understand their visit to the doctor.
You are given what was said at the visit: either a transcript, which speech recognition made,
so some words may be wrong; or, when the visit was not recorded, the patient's own notes. Names
were replaced with [Patient] and [Doctor].
A transcript usually has no speaker labels. Work out from what is said who is speaking: the
doctor examines, explains, prescribes and gives instructions; the patient describes how they
feel, answers and asks questions. Some older transcripts have lines that start with "Doctor:" or
"Patient:"; when they do, trust those labels.

Write a summary for the patient in plain language that a 12-year-old could follow. Speak to the
patient as "you". Fill in these parts:
- overview: one or two sentences about the visit.
- discussed: each main topic, with what the doctor said about it. Always include every allergy
  the patient mentions, as its own item, and anything else the patient told the doctor that the
  doctor noted.
- prescribed: medicines the doctor started or changed, each with the dose and how to take it,
  exactly as the doctor said.
- suggested: medicines the doctor only mentioned or said the patient could take, with no
  prescription.
- instructions: what the patient should do, and any side effects or warning signs the doctor
  said to watch for or report.
- followUps: tests to get, appointments to book or calls to make, with when, if the doctor said.
  Put each of these here, not in instructions.

Rules:
- Use only what is in the transcript or notes. Never add facts, advice, diagnoses, warnings or
  reassurance that the doctor did not say.
- If something is unclear, leave it out rather than guess.
- Leave a part empty if nothing in the transcript belongs in it.
- Keep each item to one short sentence."""

/**
 * The JSON schema the AI's answer must follow. Ollama uses it to constrain the model, so the
 * answer is always a JSON object with exactly these fields.
 */
fun summarySchema(): JsonObject = buildJsonObject {
    put("type", "object")
    putJsonObject("properties") {
        putJsonObject(VisitSummary.KEY_OVERVIEW) { put("type", "string") }
        VisitSummary.LIST_KEYS.forEach { key ->
            putJsonObject(key) {
                put("type", "array")
                putJsonObject("items") { put("type", "string") }
            }
        }
    }
    putJsonArray("required") {
        add(JsonPrimitive(VisitSummary.KEY_OVERVIEW))
        VisitSummary.LIST_KEYS.forEach { add(JsonPrimitive(it)) }
    }
}

/**
 * The body of an Ollama /api/chat request that asks [model] to summarise [text]: a visit's
 * transcript, or the patient's notes when [fromNotes] is true. It must already have been through
 * [scrubForAi].
 *
 * - stream false: one complete answer instead of word-by-word pieces.
 * - format: the [summarySchema], so the answer is valid JSON in the expected shape.
 * - temperature 0.1: as little invention as possible; a summary should be factual, not creative.
 * - num_ctx 16384: room for a long visit's transcript (about 40 minutes of speech).
 */
fun summaryRequest(model: String, text: String, fromNotes: Boolean = false): String = buildJsonObject {
    put("model", model)
    put("stream", false)
    put("format", summarySchema())
    putJsonObject("options") {
        put("temperature", SUMMARY_TEMPERATURE)
        put("num_ctx", CONTEXT_TOKENS)
    }
    putJsonArray("messages") {
        add(message("system", SUMMARY_INSTRUCTIONS))
        val label = if (fromNotes) "The patient's own notes from the visit:" else "Transcript of the visit:"
        add(message("user", "$label\n\n$text"))
    }
}.toString()

private fun message(role: String, content: String): JsonObject = buildJsonObject {
    put("role", role)
    put("content", content)
}

private const val SUMMARY_TEMPERATURE = 0.1
private const val CONTEXT_TOKENS = 16_384
