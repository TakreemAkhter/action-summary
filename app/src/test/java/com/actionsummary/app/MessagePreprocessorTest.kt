package com.actionsummary.app

import com.actionsummary.app.data.db.RawMessageEntity
import com.actionsummary.app.llm.MessagePreprocessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagePreprocessorTest {

    @Test
    fun chunksLongMessagesWithoutDroppingAnyId() {
        val preprocessor = MessagePreprocessor(maxCharsPerChunk = 500)
        val messages = (1..6).map { idx ->
            RawMessageEntity(
                id = idx.toLong(),
                chatKey = "com.whatsapp|jobs",
                chatTitle = "Placement Group",
                sender = "Admin",
                text = "Job opportunity #$idx details: " + "requirement ".repeat(20) + "https://example.com/$idx",
                timestamp = 1_700_000_000_000L + idx * 1000L,
                contentHash = "c$idx",
                prefixHash = "p$idx"
            )
        }

        val chunks = preprocessor.buildChunks(messages)
        assertTrue("Expected multiple chunks for long posts", chunks.size > 1)
        assertEquals(
            messages.map { it.id }.toSet(),
            chunks.flatMap { it.messageIds }.toSet()
        )
        assertTrue(chunks.all { it.transcript.contains("[ID:") })
    }

    @Test
    fun filtersNoiseBeforeChunking() {
        val preprocessor = MessagePreprocessor()
        val messages = listOf(
            msg(1, "ok"),
            msg(2, "cfbr"),
            msg(3, "Hiring Android Dev, apply https://acme.test/android")
        )

        val kept = preprocessor.filterSignalMessages(messages)
        assertEquals(listOf(3L), kept.map { it.id })
    }

    private fun msg(id: Long, text: String) = RawMessageEntity(
        id = id,
        chatKey = "com.whatsapp|g",
        chatTitle = "Group",
        sender = "User",
        text = text,
        timestamp = 1_700_000_000_000L + id,
        contentHash = "c$id",
        prefixHash = "p$id"
    )
}
