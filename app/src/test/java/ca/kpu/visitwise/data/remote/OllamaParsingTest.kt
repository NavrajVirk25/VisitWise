package ca.kpu.visitwise.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks reading Ollama's chat and model-list answers. */
class OllamaParsingTest {

    @Test
    fun chatReply_isTheMessageContent() {
        val answer = """{"model":"qwen2.5:7b",""" +
            """"message":{"role":"assistant","content":"{\"overview\":\"Hi\"}"},"done":true}"""

        assertEquals("""{"overview":"Hi"}""", parseChatReply(answer))
    }

    @Test
    fun chatReply_missingOrEmpty_isNull() {
        assertNull(parseChatReply("""{"error":"model not found"}"""))
        assertNull(parseChatReply("""{"message":{"role":"assistant","content":"  "}}"""))
    }

    @Test
    fun installedModels_areListedByName() {
        val answer = """{"models":[{"name":"qwen2.5:7b"},{"name":"llama3.2:latest"}]}"""

        assertEquals(listOf("qwen2.5:7b", "llama3.2:latest"), parseInstalledModels(answer))
    }

    @Test
    fun sameModel_acceptsTheImpliedLatestTag() {
        assertTrue(isSameModel("qwen2.5:7b", "qwen2.5:7b"))
        assertTrue(isSameModel("llama3.2:latest", "llama3.2"))
        assertFalse(isSameModel("qwen2.5:14b", "qwen2.5:7b"))
        assertFalse(isSameModel("qwen2.5:7b", "qwen2.5"))
    }
}
