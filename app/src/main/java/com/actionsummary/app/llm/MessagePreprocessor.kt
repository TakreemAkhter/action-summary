package com.actionsummary.app.llm

import com.actionsummary.app.data.db.RawMessageEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class MessageChunk(
    val transcript: String,
    val messageIds: List<Long>,
    val charCount: Int
)

class MessagePreprocessor(
    private val maxCharsPerChunk: Int = DEFAULT_MAX_CHARS_PER_CHUNK
) {
    companion object {
        // ~15k input tokens per call: keeps requests small, fast, and cheap even with long posts.
        const val DEFAULT_MAX_CHARS_PER_CHUNK = 60_000
    }

    fun filterSignalMessages(
        messages: List<RawMessageEntity>,
        extraKeywords: Set<String> = emptySet()
    ): List<RawMessageEntity> {
        return messages.filterNot { MessageUtils.isNoiseMessage(it.text, extraKeywords) }
    }

    fun buildChunks(messages: List<RawMessageEntity>): List<MessageChunk> {
        if (messages.isEmpty()) return emptyList()

        val timeFormat = SimpleDateFormat("MMM dd HH:mm", Locale.US)
        val grouped = messages
            .sortedWith(compareBy<RawMessageEntity> { it.chatTitle }.thenBy { it.timestamp })
            .groupBy { it.chatTitle }

        val chunks = mutableListOf<MessageChunk>()
        val builder = StringBuilder()
        val currentIds = mutableListOf<Long>()

        fun flushChunk() {
            if (builder.isNotEmpty() && currentIds.isNotEmpty()) {
                val text = builder.toString().trim()
                chunks += MessageChunk(
                    transcript = text,
                    messageIds = currentIds.toList(),
                    charCount = text.length
                )
                builder.setLength(0)
                currentIds.clear()
            }
        }

        for ((chatTitle, chatMessages) in grouped) {
            val chatHeader = "\n=== CHAT: $chatTitle ===\n"
            if (builder.isNotEmpty() && builder.length + chatHeader.length > maxCharsPerChunk) {
                flushChunk()
            }
            builder.append(chatHeader)

            for (msg in chatMessages) {
                val formattedTime = timeFormat.format(Date(msg.timestamp))
                val truncNote = if (msg.isPossiblyTruncated) " [TRUNCATED]" else ""
                val entry = "[ID:${msg.id} | $formattedTime | ${msg.sender}$truncNote]:\n${msg.text.trim()}\n\n"

                if (builder.isNotEmpty() &&
                    currentIds.isNotEmpty() &&
                    builder.length + entry.length > maxCharsPerChunk
                ) {
                    flushChunk()
                    builder.append(chatHeader)
                }

                builder.append(entry)
                currentIds += msg.id
            }
        }

        flushChunk()
        return chunks
    }
}
