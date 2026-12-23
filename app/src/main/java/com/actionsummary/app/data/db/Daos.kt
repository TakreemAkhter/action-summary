package com.actionsummary.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatFilterDao {

    @Query("SELECT * FROM chat_filters ORDER BY isTracked DESC, lastSeenAt DESC")
    fun observeAll(): Flow<List<ChatFilterEntity>>

    @Query("SELECT * FROM chat_filters WHERE chatKey = :chatKey LIMIT 1")
    suspend fun getByKey(chatKey: String): ChatFilterEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(entity: ChatFilterEntity): Long

    @Query("UPDATE chat_filters SET lastSeenAt = :lastSeenAt, isGroup = :isGroup, chatType = :chatType WHERE chatKey = :chatKey")
    suspend fun touch(chatKey: String, lastSeenAt: Long, isGroup: Boolean, chatType: String)

    @Query("UPDATE chat_filters SET isTracked = :tracked WHERE chatKey = :chatKey")
    suspend fun setTracked(chatKey: String, tracked: Boolean)

    @Query("UPDATE chat_filters SET isTracked = :tracked")
    suspend fun setAllTracked(tracked: Boolean)

    @Query("UPDATE chat_filters SET capturedCount = capturedCount + 1, lastSeenAt = :lastSeenAt WHERE chatKey = :chatKey")
    suspend fun incrementCaptured(chatKey: String, lastSeenAt: Long)

    @Query("DELETE FROM chat_filters WHERE chatKey = :chatKey")
    suspend fun delete(chatKey: String)

    @Query("DELETE FROM chat_filters")
    suspend fun deleteAll()
}

@Dao
interface RawMessageDao {

    @Query("SELECT * FROM raw_messages ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 500): Flow<List<RawMessageEntity>>

    @Query("SELECT COUNT(*) FROM raw_messages WHERE includedInDigestRunId IS NULL")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM raw_messages WHERE includedInDigestRunId IS NULL ORDER BY chatTitle ASC, timestamp ASC")
    suspend fun getPendingMessages(): List<RawMessageEntity>

    @Query("SELECT * FROM raw_messages WHERE id IN (:ids) ORDER BY timestamp ASC")
    suspend fun getByIds(ids: List<Long>): List<RawMessageEntity>

    @Query("SELECT * FROM raw_messages WHERE prefixHash = :prefixHash LIMIT 1")
    suspend fun findByPrefixHash(prefixHash: String): RawMessageEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: RawMessageEntity): Long

    @Query(
        """
        UPDATE raw_messages
        SET text = :newText,
            contentHash = :newContentHash,
            isPossiblyTruncated = :isTruncated
        WHERE id = :id
        """
    )
    suspend fun upgradeMessageText(
        id: Long,
        newText: String,
        newContentHash: String,
        isTruncated: Boolean
    )

    @Query("UPDATE raw_messages SET includedInDigestRunId = :runId WHERE id IN (:ids)")
    suspend fun markIncludedInRun(ids: List<Long>, runId: Long)

    @Query("DELETE FROM raw_messages WHERE timestamp < :cutoffMillis AND includedInDigestRunId IS NOT NULL")
    suspend fun deleteDigestedOlderThan(cutoffMillis: Long): Int

    @Query("DELETE FROM raw_messages WHERE timestamp < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long): Int

    @Query("DELETE FROM raw_messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM raw_messages")
    suspend fun deleteAll()
}

@Dao
interface DigestDao {

    @Query("SELECT * FROM digest_runs ORDER BY startedAt DESC LIMIT 30")
    fun observeRuns(): Flow<List<DigestRunEntity>>

    @Query("SELECT * FROM digest_runs ORDER BY startedAt DESC LIMIT 1")
    fun observeLatestRun(): Flow<DigestRunEntity?>

    @Query("SELECT * FROM digest_items ORDER BY createdAt DESC, CASE priority WHEN 'high' THEN 0 WHEN 'medium' THEN 1 ELSE 2 END")
    fun observeAllItems(): Flow<List<DigestItemEntity>>

    @Insert
    suspend fun insertRun(run: DigestRunEntity): Long

    @Insert
    suspend fun insertItems(items: List<DigestItemEntity>)

    @Query("UPDATE digest_items SET isDone = :done WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean)

    @Query("UPDATE digest_items SET isBookmarked = :bookmarked WHERE id = :id")
    suspend fun setBookmarked(id: Long, bookmarked: Boolean)

    @Query("DELETE FROM digest_items WHERE id = :id")
    suspend fun deleteItemById(id: Long)

    @Query("DELETE FROM digest_items WHERE isDone = 1")
    suspend fun deleteDoneItems(): Int

    @Query("DELETE FROM digest_runs")
    suspend fun deleteAllRuns()
}
