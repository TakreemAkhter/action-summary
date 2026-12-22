package com.actionsummary.app.service

import android.app.Notification
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.actionsummary.app.ActionSummaryApp
import com.actionsummary.app.data.db.ChatFilterEntity
import com.actionsummary.app.data.db.RawMessageEntity
import com.actionsummary.app.llm.MessageUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WaNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        const val WHATSAPP_PACKAGE = "com.whatsapp"
        const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"

        private val ignoredTitles = setOf(
            "whatsapp",
            "whatsapp business",
            "checking for new messages",
            "backing up messages",
            "calling",
            "ongoing call",
            "incoming call"
        )
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        if (pkg != WHATSAPP_PACKAGE && pkg != WHATSAPP_BUSINESS_PACKAGE) return

        val notification = sbn.notification ?: return
        // Skip grouped parent summary banners (e.g. "12 messages from 3 chats")
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val app = applicationContext as? ActionSummaryApp ?: return
        val container = app.container

        scope.launch {
            val settings = container.settingsStore.current()
            if (pkg == WHATSAPP_BUSINESS_PACKAGE && !settings.trackWhatsAppBusiness) return@launch

            val parsed = extractNotificationPayload(notification, sbn.postTime) ?: return@launch
            val chatKey = "$pkg|${parsed.chatTitle.trim().lowercase()}"

            // Privacy-first allowlist: always register metadata with isTracked = false for new chats.
            val existingFilter = container.database.chatFilterDao().getByKey(chatKey)
            if (existingFilter == null) {
                container.database.chatFilterDao().insertIfMissing(
                    ChatFilterEntity(
                        chatKey = chatKey,
                        packageName = pkg,
                        chatTitle = parsed.chatTitle,
                        isGroup = parsed.isGroup,
                        isTracked = false,
                        lastSeenAt = sbn.postTime
                    )
                )
                // Do NOT persist message text until the user explicitly enables this chat.
                return@launch
            }

            container.database.chatFilterDao().touch(
                chatKey = chatKey,
                lastSeenAt = sbn.postTime,
                isGroup = parsed.isGroup
            )

            if (!existingFilter.isTracked) {
                return@launch
            }

            val rawDao = container.database.rawMessageDao()
            var newlySaved = 0

            for (entry in parsed.messages) {
                val cleanedText = entry.text.trim()
                if (cleanedText.isEmpty()) continue

                val contentHash = MessageUtils.contentHash(chatKey, entry.sender, cleanedText, entry.timestamp)
                val prefixHash = MessageUtils.prefixHash(chatKey, entry.sender, cleanedText, entry.timestamp)
                val isTruncated = MessageUtils.isPossiblyTruncated(cleanedText)

                // If WhatsApp previously posted a shorter preview of the same message, upgrade it.
                // Verify one text is actually a prefix of the other so two distinct posts sharing
                // an 80-char template header within 2 minutes don't collide.
                val existingByPrefix = rawDao.findByPrefixHash(prefixHash)
                if (existingByPrefix != null) {
                    val existingTrimmed = existingByPrefix.text.trimEnd('…', '.')
                    val incomingTrimmed = cleanedText.trimEnd('…', '.')
                    val sameMessageUpgraded = cleanedText.length > existingByPrefix.text.length &&
                        cleanedText.startsWith(existingTrimmed)
                    val sameMessageShorterOrEqual = existingByPrefix.text.startsWith(incomingTrimmed)
                    if (sameMessageUpgraded) {
                        rawDao.upgradeMessageText(
                            id = existingByPrefix.id,
                            newText = cleanedText,
                            newContentHash = contentHash,
                            isTruncated = isTruncated
                        )
                        continue
                    } else if (sameMessageShorterOrEqual) {
                        continue
                    }
                }

                val insertedId = rawDao.insertIgnore(
                    RawMessageEntity(
                        chatKey = chatKey,
                        chatTitle = parsed.chatTitle,
                        sender = entry.sender,
                        text = cleanedText,
                        timestamp = entry.timestamp,
                        contentHash = contentHash,
                        prefixHash = prefixHash,
                        isPossiblyTruncated = isTruncated
                    )
                )
                if (insertedId != -1L) {
                    newlySaved++
                }
            }

            if (newlySaved > 0) {
                container.database.chatFilterDao().incrementCaptured(chatKey, sbn.postTime)
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private data class ParsedEntry(
        val sender: String,
        val text: String,
        val timestamp: Long
    )

    private data class ParsedPayload(
        val chatTitle: String,
        val isGroup: Boolean,
        val messages: List<ParsedEntry>
    )

    private fun extractNotificationPayload(
        notification: Notification,
        postTime: Long
    ): ParsedPayload? {
        val extras = notification.extras ?: return null

        val rawTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            ?.toString()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)
                ?.toString()?.trim()
                ?.takeIf { it.isNotEmpty() }
            ?: return null

        val normalizedTitle = cleanChatTitle(rawTitle)
        if (normalizedTitle.lowercase() in ignoredTitles) return null
        if (Regex("""^\d+\s+new messages?$""", RegexOption.IGNORE_CASE).matches(normalizedTitle)) {
            return null
        }

        val isGroupFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)
        } else {
            false
        }
        val hasConversationTitle = !extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE).isNullOrBlank()
        val hasColonInTitle = rawTitle.contains(": ")

        // Always read EXTRA_BIG_TEXT so we can keep whichever source exposes more characters.
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()

        // 1. Best source: MessagingStyle exposes full individual message objects in order.
        val messagingStyle = NotificationCompat.MessagingStyle
            .extractMessagingStyleFromNotification(notification)
        if (messagingStyle != null && messagingStyle.messages.isNotEmpty()) {
            val chatTitle = cleanChatTitle(
                messagingStyle.conversationTitle?.toString()?.trim()
                    ?.takeIf { it.isNotEmpty() } ?: normalizedTitle
            )
            val entries = messagingStyle.messages.mapNotNull { msg ->
                val text = msg.text?.toString()?.trim().orEmpty()
                if (text.isEmpty()) return@mapNotNull null
                val sender = msg.person?.name?.toString()?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: chatTitle
                ParsedEntry(
                    sender = sender,
                    text = text,
                    timestamp = if (msg.timestamp > 0L) msg.timestamp else postTime
                )
            }.toMutableList()
            if (entries.isNotEmpty()) {
                // On some Android/WhatsApp builds, EXTRA_BIG_TEXT carries more text than MessagingStyle.
                if (!bigText.isNullOrEmpty()) {
                    val (_, bigBody) = splitSenderPrefix(rawTitle, bigText, chatTitle)
                    val bigPrefix = MessageUtils.normalizeWhitespace(bigBody).take(40).lowercase()
                    val matchIndex = entries.indexOfLast {
                        MessageUtils.normalizeWhitespace(it.text).take(40).lowercase() == bigPrefix
                    }
                    if (matchIndex >= 0 && bigBody.length > entries[matchIndex].text.length) {
                        entries[matchIndex] = entries[matchIndex].copy(text = bigBody)
                    }
                }
                val inferredGroup = isGroupFlag || messagingStyle.isGroupConversation ||
                    entries.any { it.sender != chatTitle }
                return ParsedPayload(chatTitle, inferredGroup, entries)
            }
        }

        // 2. Fallback: EXTRA_BIG_TEXT (often holds long untruncated text on single notifications).
        if (!bigText.isNullOrEmpty()) {
            val (sender, body) = splitSenderPrefix(rawTitle, bigText, normalizedTitle)
            return ParsedPayload(
                chatTitle = normalizedTitle,
                isGroup = isGroupFlag || hasConversationTitle || hasColonInTitle,
                messages = listOf(ParsedEntry(sender, body, postTime))
            )
        }

        // 3. Fallback: EXTRA_TEXT_LINES (summary lines of several messages).
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        if (!lines.isNullOrEmpty()) {
            val entries = lines.mapNotNull { line ->
                val text = line?.toString()?.trim().orEmpty()
                if (text.isEmpty()) return@mapNotNull null
                val (sender, body) = splitSenderPrefix(rawTitle, text, normalizedTitle)
                ParsedEntry(sender, body, postTime)
            }
            if (entries.isNotEmpty()) {
                return ParsedPayload(
                    chatTitle = normalizedTitle,
                    isGroup = isGroupFlag || hasConversationTitle || entries.size > 1,
                    messages = entries
                )
            }
        }

        // 4. Last fallback: EXTRA_TEXT.
        val plainText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        if (!plainText.isNullOrEmpty()) {
            val (sender, body) = splitSenderPrefix(rawTitle, plainText, normalizedTitle)
            return ParsedPayload(
                chatTitle = normalizedTitle,
                isGroup = isGroupFlag || hasConversationTitle || hasColonInTitle,
                messages = listOf(ParsedEntry(sender, body, postTime))
            )
        }

        return null
    }

    /**
     * WhatsApp formats group titles as "Group Name (12 messages)" or "Group Name: Sender".
     */
    private fun cleanChatTitle(title: String): String {
        val beforeColon = title.substringBefore(": ").trim()
        return beforeColon.replace(Regex("""\s*\(\d+\s+messages?\)$""", RegexOption.IGNORE_CASE), "").trim()
    }

    private fun splitSenderPrefix(
        rawTitle: String,
        text: String,
        cleanChatTitle: String
    ): Pair<String, String> {
        if (rawTitle.contains(": ")) {
            val sender = rawTitle.substringAfter(": ").trim().ifEmpty { cleanChatTitle }
            return sender to text
        }
        val match = Regex("""^([^:\n]{1,40}):\s+(.+)$""", RegexOption.DOT_MATCHES_ALL).matchEntire(text)
        return if (match != null && !match.groupValues[1].startsWith("http", ignoreCase = true)) {
            match.groupValues[1].trim() to match.groupValues[2].trim()
        } else {
            cleanChatTitle to text
        }
    }
}
