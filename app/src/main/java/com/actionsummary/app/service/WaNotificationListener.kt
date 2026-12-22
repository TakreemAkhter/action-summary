package com.actionsummary.app.service

import android.app.Notification
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.actionsummary.app.ActionSummaryApp
import com.actionsummary.app.AppContainer
import com.actionsummary.app.data.db.ChatFilterEntity
import com.actionsummary.app.data.db.RawMessageEntity
import com.actionsummary.app.data.prefs.AppSettings
import com.actionsummary.app.data.repo.WebDiagnosticEvent
import com.actionsummary.app.llm.MessageUtils
import com.actionsummary.app.ocr.PhotoMatcher
import com.actionsummary.app.ocr.PhotoNotificationEvent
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
        val isNativeWhatsApp = pkg == WHATSAPP_PACKAGE || pkg == WHATSAPP_BUSINESS_PACKAGE
        val isSupportedBrowser = WebNotificationParser.isSupportedBrowser(pkg)
        if (!isNativeWhatsApp && !isSupportedBrowser) return

        val notification = sbn.notification ?: return
        // Skip grouped parent summary banners (e.g. "12 messages from 3 chats")
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val app = applicationContext as? ActionSummaryApp ?: return
        val container = app.container

        scope.launch {
            val settings = container.settingsStore.current()

            if (isSupportedBrowser) {
                handleBrowserNotification(container, settings, pkg, sbn, notification)
                return@launch
            }

            if (pkg == WHATSAPP_BUSINESS_PACKAGE && !settings.trackWhatsAppBusiness) return@launch

            val parsed = extractNotificationPayload(sbn, notification, sbn.postTime) ?: return@launch
            val chatKey = "$pkg|${parsed.chatTitle.trim().lowercase()}"
            saveCapturedMessages(container, settings, pkg, chatKey, parsed, sbn.postTime)
        }
    }

    private suspend fun handleBrowserNotification(
        container: AppContainer,
        settings: AppSettings,
        pkg: String,
        sbn: StatusBarNotification,
        notification: Notification
    ) {
        val browserActive = settings.webCaptureEnabled && pkg in settings.enabledBrowserPackages
        val liveTestActive = container.webDiagnosticsStore.isLiveTestRunning()
        if (!browserActive && !liveTestActive) return

        val extras = notification.extras ?: return
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        val channelId = notification.channelId.orEmpty()
        val hasBigText = !extras.getCharSequence(Notification.EXTRA_BIG_TEXT).isNullOrBlank()
        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val rawBody = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

        // First verify origin strictly BEFORE persisting anything or recording titles/bodies.
        val originCheck = WebNotificationParser.verifyOrigin(sbn.tag, subText, channelId)
        if (originCheck == null) {
            container.webDiagnosticsStore.recordEvent(
                WebDiagnosticEvent(
                    timestamp = sbn.postTime,
                    browserPackage = pkg,
                    browserLabel = WebNotificationParser.browserLabel(pkg),
                    matched = false,
                    originInfo = WebNotificationParser.redactTag(sbn.tag),
                    channelId = channelId.ifBlank { "(none)" },
                    hasSubText = !subText.isNullOrBlank(),
                    hasBigText = hasBigText,
                    reason = "Rejected — not from ${WebNotificationParser.WHATSAPP_WEB_HOST}"
                )
            )
            return
        }

        when (val outcome = WebNotificationParser.parseBrowserNotification(sbn.tag, subText, channelId, rawTitle, rawBody)) {
            is WebParseOutcome.Rejected -> {
                container.webDiagnosticsStore.recordEvent(
                    WebDiagnosticEvent(
                        timestamp = sbn.postTime,
                        browserPackage = pkg,
                        browserLabel = WebNotificationParser.browserLabel(pkg),
                        matched = false,
                        originInfo = outcome.redactedTag,
                        channelId = channelId.ifBlank { "(none)" },
                        hasSubText = !subText.isNullOrBlank(),
                        hasBigText = hasBigText,
                        reason = outcome.reason
                    )
                )
            }
            is WebParseOutcome.Matched -> {
                val msg = outcome.message
                val isTruncated = MessageUtils.isPossiblyTruncated(msg.text)
                container.webDiagnosticsStore.recordEvent(
                    WebDiagnosticEvent(
                        timestamp = sbn.postTime,
                        browserPackage = pkg,
                        browserLabel = WebNotificationParser.browserLabel(pkg),
                        matched = true,
                        originInfo = msg.originSource,
                        channelId = channelId.ifBlank { "(none)" },
                        hasSubText = !subText.isNullOrBlank(),
                        hasBigText = hasBigText,
                        parsedChatTitle = msg.chatTitle,
                        parsedSender = msg.sender,
                        bodyLength = msg.text.length,
                        isPossiblyTruncated = isTruncated,
                        reason = if (browserActive) "Captured" else "Matched (capture toggle OFF)"
                    )
                )

                if (browserActive) {
                    container.settingsStore.recordWebCapture(sbn.postTime)
                    val chatKey = "$pkg|${WebNotificationParser.WHATSAPP_WEB_HOST}|${msg.chatTitle.trim().lowercase()}"
                    val chatType = if (msg.isGroup) ChatFilterEntity.TYPE_GROUP else ChatFilterEntity.TYPE_CHAT
                    val payload = ParsedPayload(
                        chatTitle = msg.chatTitle,
                        isGroup = msg.isGroup,
                        chatType = chatType,
                        messages = listOf(ParsedEntry(msg.sender, msg.text, sbn.postTime))
                    )
                    saveCapturedMessages(container, settings, pkg, chatKey, payload, sbn.postTime)
                }
            }
        }
    }

    private suspend fun saveCapturedMessages(
        container: AppContainer,
        settings: AppSettings,
        pkg: String,
        chatKey: String,
        parsed: ParsedPayload,
        postTime: Long
    ) {
        // Respect opt-in privacy by default; when "Track all" is ON, auto-enable and capture immediately.
        val existingFilter = container.database.chatFilterDao().getByKey(chatKey)
        val resolvedType = if (
            existingFilter?.chatType == ChatFilterEntity.TYPE_CHANNEL ||
            parsed.chatType == ChatFilterEntity.TYPE_CHANNEL
        ) {
            ChatFilterEntity.TYPE_CHANNEL
        } else {
            parsed.chatType
        }

        if (existingFilter == null) {
            val initialTracked = settings.trackAllChats
            container.database.chatFilterDao().insertIfMissing(
                ChatFilterEntity(
                    chatKey = chatKey,
                    packageName = pkg,
                    chatTitle = parsed.chatTitle,
                    isGroup = parsed.isGroup,
                    isTracked = initialTracked,
                    lastSeenAt = postTime,
                    chatType = resolvedType
                )
            )
            if (!initialTracked) {
                // Do NOT persist message text until the user explicitly enables this chat.
                return
            }
        } else {
            container.database.chatFilterDao().touch(
                chatKey = chatKey,
                lastSeenAt = postTime,
                isGroup = parsed.isGroup,
                chatType = resolvedType
            )
            if (!existingFilter.isTracked) {
                return
            }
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
                if (settings.imageOcrEnabled &&
                    (entry.hasImage || PhotoMatcher.isPhotoNotificationText(cleanedText))
                ) {
                    container.settingsStore.recordPendingPhotoEvent(
                        PhotoNotificationEvent(
                            chatKey = chatKey,
                            chatTitle = parsed.chatTitle,
                            sender = entry.sender,
                            timestampMillis = entry.timestamp
                        )
                    )
                }
            }
        }

        if (newlySaved > 0) {
            container.database.chatFilterDao().incrementCaptured(chatKey, postTime)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private data class ParsedEntry(
        val sender: String,
        val text: String,
        val timestamp: Long,
        val hasImage: Boolean = false
    )

    private data class ParsedPayload(
        val chatTitle: String,
        val isGroup: Boolean,
        val chatType: String,
        val messages: List<ParsedEntry>
    )

    private fun extractNotificationPayload(
        sbn: StatusBarNotification,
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

        val isChannel = isChannelNotification(sbn, notification, extras)
        val isGroupFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)
        } else {
            false
        }
        val hasConversationTitle = !extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE).isNullOrBlank()
        val hasColonInTitle = rawTitle.contains(": ")

        // Always read EXTRA_BIG_TEXT so we can keep whichever source exposes more characters.
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val hasPictureExtra = extras.containsKey(Notification.EXTRA_PICTURE)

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
                val msgHasImage = msg.dataMimeType?.startsWith("image/", ignoreCase = true) == true
                if (text.isEmpty() && !msgHasImage) return@mapNotNull null
                val sender = if (isChannel) {
                    chatTitle
                } else {
                    msg.person?.name?.toString()?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: chatTitle
                }
                ParsedEntry(
                    sender = sender,
                    text = text.ifEmpty { "📷 Photo" },
                    timestamp = if (msg.timestamp > 0L) msg.timestamp else postTime,
                    hasImage = msgHasImage || hasPictureExtra
                )
            }.toMutableList()
            if (entries.isNotEmpty()) {
                // On some Android/WhatsApp builds, EXTRA_BIG_TEXT carries more text than MessagingStyle.
                if (!bigText.isNullOrEmpty()) {
                    val bigBody = if (isChannel) {
                        bigText
                    } else {
                        splitSenderPrefix(rawTitle, bigText, chatTitle).second
                    }
                    val bigPrefix = MessageUtils.normalizeWhitespace(bigBody).take(40).lowercase()
                    val matchIndex = entries.indexOfLast {
                        MessageUtils.normalizeWhitespace(it.text).take(40).lowercase() == bigPrefix
                    }
                    if (matchIndex >= 0 && bigBody.length > entries[matchIndex].text.length) {
                        entries[matchIndex] = entries[matchIndex].copy(text = bigBody)
                    }
                }
                val inferredGroup = !isChannel && (
                    isGroupFlag || messagingStyle.isGroupConversation ||
                        entries.any { it.sender != chatTitle }
                    )
                val chatType = resolveChatType(isChannel, inferredGroup)
                return ParsedPayload(chatTitle, inferredGroup, chatType, entries)
            }
        }

        // 2. Fallback: EXTRA_BIG_TEXT (common for long single messages and Channels).
        if (!bigText.isNullOrEmpty()) {
            val (sender, body) = if (isChannel) {
                normalizedTitle to bigText
            } else {
                splitSenderPrefix(rawTitle, bigText, normalizedTitle)
            }
            val inferredGroup = !isChannel && (isGroupFlag || hasConversationTitle || hasColonInTitle)
            return ParsedPayload(
                chatTitle = normalizedTitle,
                isGroup = inferredGroup,
                chatType = resolveChatType(isChannel, inferredGroup),
                messages = listOf(ParsedEntry(sender, body, postTime, hasImage = hasPictureExtra))
            )
        }

        // 3. Fallback: EXTRA_TEXT_LINES (summary lines of several messages).
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        if (!lines.isNullOrEmpty()) {
            val entries = lines.mapNotNull { line ->
                val text = line?.toString()?.trim().orEmpty()
                if (text.isEmpty()) return@mapNotNull null
                val (sender, body) = if (isChannel) {
                    normalizedTitle to text
                } else {
                    splitSenderPrefix(rawTitle, text, normalizedTitle)
                }
                ParsedEntry(sender, body, postTime)
            }
            if (entries.isNotEmpty()) {
                val inferredGroup = !isChannel && (isGroupFlag || hasConversationTitle || entries.size > 1)
                return ParsedPayload(
                    chatTitle = normalizedTitle,
                    isGroup = inferredGroup,
                    chatType = resolveChatType(isChannel, inferredGroup),
                    messages = entries
                )
            }
        }

        // 4. Last fallback: EXTRA_TEXT (covers short Channel posts and image captions).
        val plainText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        if (!plainText.isNullOrEmpty()) {
            val (sender, body) = if (isChannel) {
                normalizedTitle to plainText
            } else {
                splitSenderPrefix(rawTitle, plainText, normalizedTitle)
            }
            val inferredGroup = !isChannel && (isGroupFlag || hasConversationTitle || hasColonInTitle)
            return ParsedPayload(
                chatTitle = normalizedTitle,
                isGroup = inferredGroup,
                chatType = resolveChatType(isChannel, inferredGroup),
                messages = listOf(ParsedEntry(sender, body, postTime, hasImage = hasPictureExtra))
            )
        }

        return null
    }

    /**
     * Detects WhatsApp Channels ("newsletters" internally) using multiple resilient signals
     * so channel posts preserve full text (e.g., "Hiring: ..." isn't stripped as a sender prefix).
     */
    private fun isChannelNotification(
        sbn: StatusBarNotification,
        notification: Notification,
        extras: android.os.Bundle
    ): Boolean {
        val tag = sbn.tag.orEmpty()
        if (tag.contains("@newsletter", ignoreCase = true)) return true

        val channelId = notification.channelId.orEmpty()
        if (channelId.contains("newsletter", ignoreCase = true) ||
            channelId.contains("channel", ignoreCase = true)
        ) {
            return true
        }

        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        if (subText.contains("channel", ignoreCase = true) ||
            subText.contains("newsletter", ignoreCase = true)
        ) {
            return true
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val shortcutId = notification.shortcutId.orEmpty()
            if (shortcutId.contains("newsletter", ignoreCase = true)) return true
        }

        return false
    }

    private fun resolveChatType(isChannel: Boolean, isGroup: Boolean): String = when {
        isChannel -> ChatFilterEntity.TYPE_CHANNEL
        isGroup -> ChatFilterEntity.TYPE_GROUP
        else -> ChatFilterEntity.TYPE_CHAT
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
