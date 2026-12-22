package com.actionsummary.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "chat_filters")
data class ChatFilterEntity(
    @PrimaryKey val chatKey: String,
    val packageName: String,
    val chatTitle: String,
    val isGroup: Boolean,
    val isTracked: Boolean = false,
    val lastSeenAt: Long,
    val capturedCount: Int = 0,
    val chatType: String = TYPE_CHAT
) {
    companion object {
        const val TYPE_CHAT = "chat"
        const val TYPE_GROUP = "group"
        const val TYPE_CHANNEL = "channel"
    }
}

@Entity(
    tableName = "raw_messages",
    indices = [
        Index(value = ["contentHash"], unique = true),
        Index(value = ["prefixHash"]),
        Index(value = ["chatKey"]),
        Index(value = ["timestamp"]),
        Index(value = ["includedInDigestRunId"])
    ]
)
data class RawMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val chatKey: String,
    val chatTitle: String,
    val sender: String,
    val text: String,
    val timestamp: Long,
    val contentHash: String,
    val prefixHash: String,
    val isPossiblyTruncated: Boolean = false,
    val includedInDigestRunId: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "digest_runs")
data class DigestRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateLabel: String,
    val startedAt: Long,
    val finishedAt: Long,
    val messagesScanned: Int,
    val messagesKeptAfterFilter: Int,
    val chunksSent: Int,
    val itemsFound: Int,
    val inputTokensEstimate: Int,
    val modelUsed: String,
    val status: String,
    val errorMessage: String? = null
)

@Entity(
    tableName = "digest_items",
    foreignKeys = [
        ForeignKey(
            entity = DigestRunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["runId"]),
        Index(value = ["createdAt"])
    ]
)
data class DigestItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val runId: Long,
    val category: String,
    val priority: String,
    val title: String,
    val summary: String,
    val chatTitle: String,
    val actionLinksJson: String,
    val contactsJson: String,
    val sourceMessageIdsJson: String,
    val isDone: Boolean = false,
    val isBookmarked: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)
