package ca.kpu.visitwise.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks reading the AI's answer, storing a summary, and editing it as text. */
class VisitSummaryTest {

    private val full = VisitSummary(
        overview = "You went in because your blood pressure was high.",
        discussed = listOf("Your blood pressure was 148 over 92."),
        prescribed = listOf("Amlodipine 5 mg, one tablet every morning."),
        suggested = listOf("Acetaminophen for knee pain when you need it."),
        instructions = listOf("Check your blood pressure every morning."),
        followUps = listOf("Blood test before your next visit.", "Come back in four weeks."),
    )

    @Test
    fun json_roundTrip() {
        assertEquals(full, VisitSummary.fromJson(full.toJson()))
    }

    @Test
    fun fromJson_missingSectionsAndBlankItems_areEmpty() {
        val summary = VisitSummary.fromJson("""{"overview":" A check-up. ","followUps":["Blood test"," "]}""")

        assertEquals(VisitSummary(overview = "A check-up.", followUps = listOf("Blood test")), summary)
    }

    @Test
    fun fromJson_codeFenceAroundTheAnswer_isIgnored() {
        val summary = VisitSummary.fromJson("```json\n{\"overview\":\"A check-up.\"}\n```")

        assertEquals("A check-up.", summary?.overview)
    }

    @Test
    fun fromJson_notASummary_isNull() {
        assertNull(VisitSummary.fromJson("Sure! Here is a summary of the visit."))
        assertNull(VisitSummary.fromJson("[1, 2]"))
        assertNull(VisitSummary.fromJson("""{"overview":"","discussed":[]}"""))
    }

    @Test
    fun draft_roundTrip_oneItemPerLine() {
        assertEquals(full, full.toDraft().toSummary())
    }

    @Test
    fun draft_editedText_dropsBlankLinesAndTypedBullets() {
        val draft = SummaryDraft(
            overview = "  A check-up. ",
            followUps = "• Blood test\n\n- Come back in 4 weeks\n  ",
        )

        assertEquals(
            VisitSummary(overview = "A check-up.", followUps = listOf("Blood test", "Come back in 4 weeks")),
            draft.toSummary(),
        )
    }

    @Test
    fun draft_with_setsOneField() {
        val draft = SummaryDraft().with(SummaryField.PRESCRIBED, "Amlodipine")

        assertEquals(SummaryDraft(prescribed = "Amlodipine"), draft)
    }

    @Test
    fun request_fromNotes_saysTheyAreNotes() {
        val body = summaryRequest("qwen2.5:7b", "Rest the knee.", fromNotes = true)
        val request = Json.parseToJsonElement(body).jsonObject
        val userMessage = (request["messages"]!!.jsonArray[1] as JsonObject)["content"]!!.jsonPrimitive.content

        assertTrue(userMessage.startsWith("The patient's own notes from the visit:"))
        assertTrue(userMessage.endsWith("Rest the knee."))
    }

    @Test
    fun request_asksForJsonInTheSummaryShape_withTheTranscript() {
        val request = Json.parseToJsonElement(summaryRequest("qwen2.5:7b", "Doctor: Hello.")).jsonObject

        assertEquals("qwen2.5:7b", request["model"]!!.jsonPrimitive.content)
        assertEquals("false", request["stream"]!!.jsonPrimitive.content)
        val required = request["format"]!!.jsonObject["required"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("overview") + VisitSummary.LIST_KEYS, required)
        val messages = request["messages"]!!.jsonArray.map { it as JsonObject }
        assertEquals(listOf("system", "user"), messages.map { it["role"]!!.jsonPrimitive.content })
        assertTrue(messages[1]["content"]!!.jsonPrimitive.content.endsWith("Doctor: Hello."))
    }
}
