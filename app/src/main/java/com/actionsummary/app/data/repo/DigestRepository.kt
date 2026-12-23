package com.actionsummary.app.data.repo

import com.actionsummary.app.data.db.AppDatabase
import com.actionsummary.app.data.db.ChatFilterEntity
import com.actionsummary.app.data.db.DigestItemEntity
import com.actionsummary.app.data.db.DigestRunEntity
import com.actionsummary.app.data.db.RawMessageEntity
import com.actionsummary.app.data.prefs.SettingsStore
import com.actionsummary.app.llm.ExtractedDigestItem
import com.actionsummary.app.llm.GeminiClient
import com.actionsummary.app.llm.GeminiResult
import com.actionsummary.app.llm.MessagePreprocessor
import com.actionsummary.app.llm.MessageUtils
import com.actionsummary.app.ocr.ImageOcrScanner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class DigestExecutionOutcome {
    data class Success(val itemsFound: Int, val messagesScanned: Int, val messagesKept: Int) : DigestExecutionOutcome()
    data class NoMessages(val reason: String) : DigestExecutionOutcome()
    data class Failure(val error: String) : DigestExecutionOutcome()
}

sealed class PromptSaveOutcome {
    data class Compiled(val keywordCount: Int, val guardrailCount: Int) : PromptSaveOutcome()
    data class SavedWithoutCompile(val note: String) : PromptSaveOutcome()
}

class DigestRepository(
    private val database: AppDatabase,
    private val settingsStore: SettingsStore,
    private val geminiClient: GeminiClient = GeminiClient(),
    private val preprocessor: MessagePreprocessor = MessagePreprocessor(),
    private val imageOcrScanner: ImageOcrScanner? = null
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val runMutex = Mutex()

    fun observeChatFilters(): Flow<List<ChatFilterEntity>> = database.chatFilterDao().observeAll()
    fun observeRecentMessages(limit: Int = 500): Flow<List<RawMessageEntity>> = database.rawMessageDao().observeRecent(limit)
    fun observePendingCount(): Flow<Int> = database.rawMessageDao().observePendingCount()
    fun observeRuns(): Flow<List<DigestRunEntity>> = database.digestDao().observeRuns()
    fun observeDigestItems(): Flow<List<DigestItemEntity>> = database.digestDao().observeAllItems()

    suspend fun getMessagesByIds(ids: List<Long>): List<RawMessageEntity> {
        if (ids.isEmpty()) return emptyList()
        return database.rawMessageDao().getByIds(ids)
    }

    suspend fun setChatTracked(chatKey: String, tracked: Boolean) {
        database.chatFilterDao().setTracked(chatKey, tracked)
    }

    suspend fun setTrackAllChats(enabled: Boolean) {
        settingsStore.setTrackAllChats(enabled)
        if (enabled) {
            database.chatFilterDao().setAllTracked(true)
        }
    }

    suspend fun disableAllChats() {
        settingsStore.setTrackAllChats(false)
        database.chatFilterDao().setAllTracked(false)
    }

    suspend fun setItemDone(itemId: Long, done: Boolean) {
        database.digestDao().setDone(itemId, done)
    }

    suspend fun setItemBookmarked(itemId: Long, bookmarked: Boolean) {
        database.digestDao().setBookmarked(itemId, bookmarked)
    }

    suspend fun deleteDigestItem(itemId: Long) {
        database.digestDao().deleteItemById(itemId)
    }

    suspend fun clearDoneItems(): Int {
        return database.digestDao().deleteDoneItems()
    }

    suspend fun deleteRawMessage(id: Long) {
        database.rawMessageDao().deleteById(id)
    }

    suspend fun clearAllMessages() {
        database.rawMessageDao().deleteAll()
    }

    suspend fun clearAllDigests() {
        database.digestDao().deleteAllRuns()
    }

    suspend fun testApiKey(apiKey: String, model: String): GeminiResult<String> {
        return geminiClient.testConnection(apiKey, model)
    }

    suspend fun saveAndCompilePrompt(criteria: String): PromptSaveOutcome {
        settingsStore.setPromptCriteria(criteria)
        val settings = settingsStore.current()
        if (settings.apiKey.isBlank()) {
            return PromptSaveOutcome.SavedWithoutCompile(
                "Prompt saved. Add an API key to auto-generate smart filter keywords & guardrails."
            )
        }
        return when (val result = geminiClient.compilePromptConfig(settings.apiKey, settings.modelName, settings.promptCriteria)) {
            is GeminiResult.Success -> {
                settingsStore.setCompiledPromptConfig(result.data.signalKeywords, result.data.antiPatterns)
                PromptSaveOutcome.Compiled(
                    keywordCount = result.data.signalKeywords.size,
                    guardrailCount = result.data.antiPatterns.size
                )
            }
            is GeminiResult.Error -> {
                // Keep existing keywords if offline/quota hit; never lose the user's saved prompt.
                PromptSaveOutcome.SavedWithoutCompile(
                    "Prompt saved (smart keywords not refreshed: ${result.message})."
                )
            }
        }
    }

    suspend fun cleanupOldMessages() {
        val settings = settingsStore.current()
        val cutoff = System.currentTimeMillis() - settings.retentionDays * 24L * 60L * 60L * 1000L
        database.rawMessageDao().deleteDigestedOlderThan(cutoff)
    }

    suspend fun runDigest(): DigestExecutionOutcome {
        if (!runMutex.tryLock()) {
            return DigestExecutionOutcome.NoMessages("A digest run is already in progress.")
        }
        return try {
            runDigestInternal()
        } finally {
            runMutex.unlock()
        }
    }

    private suspend fun runDigestInternal(): DigestExecutionOutcome {
        val startedAt = System.currentTimeMillis()
        val dateLabel = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(startedAt))
        val settings = settingsStore.current()

        if (settings.apiKey.isBlank()) {
            val msg = "API key not configured. Add your Google AI Studio key in Settings."
            recordErrorRun(dateLabel, startedAt, 0, 0, 0, settings.modelName, msg)
            return DigestExecutionOutcome.Failure(msg)
        }

        // Run offline on-device OCR for images correlated with tracked-group photo alerts.
        val scanner = imageOcrScanner
        if (settings.imageOcrEnabled && scanner != null) {
            val scanResult = try {
                scanner.scanCorrelatedImages { entity ->
                    database.rawMessageDao().insertIgnore(entity) != -1L
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (err: Exception) {
                com.actionsummary.app.ocr.ImageScanResult(
                    0,
                    0,
                    "OCR scan failed: ${err.message?.take(80) ?: err::class.simpleName}"
                )
            }
            scanResult.note?.let { settingsStore.setLastOcrStatus(it) }
        }

        val pending = database.rawMessageDao().getPendingMessages()
        if (pending.isEmpty()) {
            val msg = "No new messages from tracked groups."
            database.digestDao().insertRun(
                DigestRunEntity(
                    dateLabel = dateLabel,
                    startedAt = startedAt,
                    finishedAt = System.currentTimeMillis(),
                    messagesScanned = 0,
                    messagesKeptAfterFilter = 0,
                    chunksSent = 0,
                    itemsFound = 0,
                    inputTokensEstimate = 0,
                    modelUsed = settings.modelName,
                    status = "NO_MESSAGES",
                    errorMessage = null
                )
            )
            settingsStore.recordRunStatus(msg)
            return DigestExecutionOutcome.NoMessages(msg)
        }

        val dynamicKeywords = settings.signalKeywords.map { it.lowercase() }.toSet()
        val signalMessages = preprocessor.filterSignalMessages(pending, dynamicKeywords)
        if (signalMessages.isEmpty()) {
            val runId = database.digestDao().insertRun(
                DigestRunEntity(
                    dateLabel = dateLabel,
                    startedAt = startedAt,
                    finishedAt = System.currentTimeMillis(),
                    messagesScanned = pending.size,
                    messagesKeptAfterFilter = 0,
                    chunksSent = 0,
                    itemsFound = 0,
                    inputTokensEstimate = 0,
                    modelUsed = settings.modelName,
                    status = "NO_MESSAGES",
                    errorMessage = null
                )
            )
            database.rawMessageDao().markIncludedInRun(pending.map { it.id }, runId)
            val msg = "Scanned ${pending.size} messages (all casual chatter skipped)."
            settingsStore.recordRunStatus(msg)
            cleanupOldMessages()
            return DigestExecutionOutcome.NoMessages(msg)
        }

        val chunks = preprocessor.buildChunks(signalMessages)
        val totalChars = chunks.sumOf { it.charCount }
        val tokenEstimate = MessageUtils.estimateTokens(totalChars)
        val rawById = signalMessages.associateBy { it.id }

        val extractedItems = mutableListOf<ExtractedDigestItem>()
        for (chunk in chunks) {
            when (
                val result = geminiClient.extractDigestItems(
                    apiKey = settings.apiKey,
                    model = settings.modelName,
                    criteria = settings.promptCriteria,
                    transcript = chunk.transcript,
                    antiPatterns = settings.antiPatterns
                )
            ) {
                is GeminiResult.Error -> {
                    recordErrorRun(
                        dateLabel = dateLabel,
                        startedAt = startedAt,
                        scanned = pending.size,
                        kept = signalMessages.size,
                        chunks = chunks.size,
                        model = settings.modelName,
                        error = result.message
                    )
                    return DigestExecutionOutcome.Failure(result.message)
                }
                is GeminiResult.Success -> {
                    extractedItems += result.data
                }
            }
        }

        val rawMatchedIds = extractedItems
            .flatMap { it.sourceMessageIds }
            .filter { it in rawById }
            .toSet()

        // Identify truncated opportunity posts Gemini skipped so DigestRunEntity.itemsFound is exact.
        val probableMessages = signalMessages.filter { msg ->
            msg.isPossiblyTruncated &&
                msg.id !in rawMatchedIds &&
                MessageUtils.looksLikeProbableOpportunity(msg.text, dynamicKeywords)
        }

        val finishedAt = System.currentTimeMillis()
        val runId = database.digestDao().insertRun(
            DigestRunEntity(
                dateLabel = dateLabel,
                startedAt = startedAt,
                finishedAt = finishedAt,
                messagesScanned = pending.size,
                messagesKeptAfterFilter = signalMessages.size,
                chunksSent = chunks.size,
                itemsFound = extractedItems.size + probableMessages.size,
                inputTokensEstimate = tokenEstimate,
                modelUsed = settings.modelName,
                status = "SUCCESS",
                errorMessage = null
            )
        )

        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())

        val itemEntities = extractedItems.map { item ->
            val matchedSourceIds = item.sourceMessageIds.filter { it in rawById }
            val matchedMessages = matchedSourceIds.mapNotNull { rawById[it] }
            val sourceText = matchedMessages.joinToString("\n") { it.text }
            val resolvedChatTitle = item.chatTitle.ifBlank {
                matchedMessages.firstOrNull()?.chatTitle.orEmpty()
            }

            // Ground links & contacts strictly against matched raw messages to block
            // prompt-injected or hallucinated phishing URLs/numbers.
            val verifiedLinks = if (sourceText.isNotBlank()) {
                val modelLinks = item.actionLinks.filter { link ->
                    val normalized = link.trim()
                    normalized.isNotEmpty() && sourceText.contains(normalized, ignoreCase = true)
                }
                val regexLinks = MessageUtils.extractUrls(sourceText)
                (modelLinks + regexLinks).distinct()
            } else {
                emptyList()
            }

            val verifiedContacts = if (sourceText.isNotBlank()) {
                val modelContacts = item.contacts.filter { contact ->
                    val normalized = contact.trim()
                    normalized.isNotEmpty() && sourceText.contains(normalized, ignoreCase = true)
                }
                val regexContacts = MessageUtils.extractEmails(sourceText) +
                    MessageUtils.extractPhones(sourceText)
                (modelContacts + regexContacts).distinct()
            } else {
                emptyList()
            }

            val truncatedSource = matchedMessages.firstOrNull { it.isPossiblyTruncated }
            val finalSummary = if (truncatedSource != null &&
                !item.summary.contains("cut off", ignoreCase = true) &&
                !item.summary.contains("truncated", ignoreCase = true)
            ) {
                val msgTime = timeFmt.format(Date(truncatedSource.timestamp))
                "${item.summary.trim()}\n⚠ Cut off by WhatsApp — check message from ${truncatedSource.sender} around $msgTime for any missing link or contact."
            } else {
                item.summary.trim()
            }

            DigestItemEntity(
                runId = runId,
                category = item.category.lowercase(),
                priority = item.priority.lowercase(),
                title = item.title.trim(),
                summary = finalSummary,
                chatTitle = resolvedChatTitle,
                actionLinksJson = json.encodeToString(verifiedLinks),
                contactsJson = json.encodeToString(verifiedContacts),
                sourceMessageIdsJson = json.encodeToString(matchedSourceIds),
                createdAt = finishedAt
            )
        }.toMutableList()

        // Safety net: surface any truncated message that looks like a real opportunity
        // even if Gemini skipped it because the apply link/contact was cut off.
        val probableFallbacks = probableMessages.map { msg ->
            val msgTime = timeFmt.format(Date(msg.timestamp))
            val headline = MessageUtils.extractHeadline(msg.text)
            val partialLinks = MessageUtils.extractUrls(msg.text)
            val partialContacts = (MessageUtils.extractEmails(msg.text) + MessageUtils.extractPhones(msg.text)).distinct()
            DigestItemEntity(
                runId = runId,
                category = "possible",
                priority = "low",
                title = if (headline.isNotBlank()) "Possible: $headline" else "Possible cut-off post",
                summary = "Cut off by WhatsApp (${msg.text.length} chars captured) — a link or contact may be at the end.\nSent by ${msg.sender} at $msgTime.",
                chatTitle = msg.chatTitle,
                actionLinksJson = json.encodeToString(partialLinks),
                contactsJson = json.encodeToString(partialContacts),
                sourceMessageIdsJson = json.encodeToString(listOf(msg.id)),
                createdAt = finishedAt
            )
        }
        itemEntities += probableFallbacks

        if (itemEntities.isNotEmpty()) {
            database.digestDao().insertItems(itemEntities)
        }

        // Mark ALL pending messages as processed (including skipped filler) so they don't re-run tomorrow.
        database.rawMessageDao().markIncludedInRun(pending.map { it.id }, runId)
        cleanupOldMessages()

        val possibleNote = if (probableFallbacks.isNotEmpty()) {
            " (incl. ${probableFallbacks.size} possible cut-off)"
        } else {
            ""
        }
        val summaryText = "Found ${itemEntities.size} item(s)$possibleNote from ${signalMessages.size}/${pending.size} messages (~$tokenEstimate input tokens)."
        settingsStore.recordRunStatus(summaryText)
        return DigestExecutionOutcome.Success(
            itemsFound = itemEntities.size,
            messagesScanned = pending.size,
            messagesKept = signalMessages.size
        )
    }

    private suspend fun recordErrorRun(
        dateLabel: String,
        startedAt: Long,
        scanned: Int,
        kept: Int,
        chunks: Int,
        model: String,
        error: String
    ) {
        database.digestDao().insertRun(
            DigestRunEntity(
                dateLabel = dateLabel,
                startedAt = startedAt,
                finishedAt = System.currentTimeMillis(),
                messagesScanned = scanned,
                messagesKeptAfterFilter = kept,
                chunksSent = chunks,
                itemsFound = 0,
                inputTokensEstimate = 0,
                modelUsed = model,
                status = "ERROR",
                errorMessage = error
            )
        )
        settingsStore.recordRunStatus("Failed", error)
    }
}
