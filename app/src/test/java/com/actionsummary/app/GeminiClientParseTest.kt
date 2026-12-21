package com.actionsummary.app

import com.actionsummary.app.llm.GeminiClient
import com.actionsummary.app.llm.GeminiResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiClientParseTest {

    private val client = GeminiClient()

    @Test
    fun parsesStrictJsonAndStripsMarkdownFences() {
        val wrapped = """
            ```json
            {
              "items": [
                {
                  "category": "job",
                  "priority": "high",
                  "title": "Junior Kotlin Developer at Acme",
                  "summary": "Full-time remote role for 2025/2026 grads. Deadline Friday.",
                  "chatTitle": "Tech Jobs",
                  "actionLinks": ["https://acme.test/apply"],
                  "contacts": ["hr@acme.test"],
                  "sourceMessageIds": [42, 43]
                }
              ]
            }
            ```
        """.trimIndent()

        val result = client.parseExtractedItems(wrapped)
        assertTrue(result is GeminiResult.Success)
        val items = (result as GeminiResult.Success).data
        assertEquals(1, items.size)
        assertEquals("job", items[0].category)
        assertEquals("high", items[0].priority)
        assertEquals(listOf(42L, 43L), items[0].sourceMessageIds)
    }

    @Test
    fun returnsErrorOnInvalidJson() {
        val result = client.parseExtractedItems("not json at all")
        assertTrue(result is GeminiResult.Error)
    }
}
