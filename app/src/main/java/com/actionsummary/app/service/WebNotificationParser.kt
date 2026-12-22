package com.actionsummary.app.service

import java.net.URI

data class BrowserInfo(
    val packageName: String,
    val label: String,
    val recommended: Boolean = false
)

data class ParsedWebMessage(
    val chatTitle: String,
    val sender: String,
    val text: String,
    val isGroup: Boolean,
    val originSource: String
)

sealed class WebParseOutcome {
    data class Matched(val message: ParsedWebMessage) : WebParseOutcome()
    data class Rejected(val reason: String, val redactedTag: String) : WebParseOutcome()
}

data class ParserSelfTestResult(
    val name: String,
    val passed: Boolean,
    val detail: String
)

object WebNotificationParser {
    const val WHATSAPP_WEB_HOST = "web.whatsapp.com"
    const val CHROME_PACKAGE = "com.android.chrome"

    val SUPPORTED_BROWSERS = listOf(
        BrowserInfo(CHROME_PACKAGE, "Chrome", recommended = true),
        BrowserInfo("com.microsoft.emmx", "Edge", recommended = true),
        BrowserInfo("com.sec.android.app.sbrowser", "Samsung Internet"),
        BrowserInfo("com.brave.browser", "Brave"),
        BrowserInfo("org.mozilla.firefox", "Firefox")
    )

    private val browserPackages = SUPPORTED_BROWSERS.associateBy { it.packageName }

    fun isSupportedBrowser(packageName: String): Boolean = packageName in browserPackages

    fun browserLabel(packageName: String): String =
        browserPackages[packageName]?.label ?: packageName

    /**
     * Strictly verifies that a browser notification originates from https://web.whatsapp.com.
     * Never uses loose substring checks like contains("whatsapp") to prevent spoofed domains
     * or private email/bank web notifications from leaking into Action Summary.
     */
    fun verifyOrigin(
        tag: String?,
        subText: String?,
        channelId: String?
    ): String? {
        // 1. Chromium standard push tag: "p#https://web.whatsapp.com#<id>"
        if (!tag.isNullOrBlank()) {
            val cleanedTag = tag.trim()
            if (cleanedTag.startsWith("p#")) {
                val withoutPrefix = cleanedTag.removePrefix("p#")
                val originCandidate = withoutPrefix.substringBefore("#")
                if (isExactWhatsAppWebUrl(originCandidate)) {
                    return "tag:$WHATSAPP_WEB_HOST"
                }
            }
        }

        // 2. Android EXTRA_SUB_TEXT (exact host or exact https:// URL)
        if (!subText.isNullOrBlank()) {
            val cleanedSub = subText.trim().lowercase()
            if (cleanedSub == WHATSAPP_WEB_HOST || isExactWhatsAppWebUrl(cleanedSub)) {
                return "subText:$WHATSAPP_WEB_HOST"
            }
        }

        // 3. Channel ID (delimiter-bounded exact host match only)
        if (!channelId.isNullOrBlank()) {
            val hostTokenRegex = Regex("""(?:^|[^a-z0-9.\-])web\.whatsapp\.com(?:$|[^a-z0-9.\-])""", RegexOption.IGNORE_CASE)
            if (hostTokenRegex.containsMatchIn(channelId)) {
                return "channelId:$WHATSAPP_WEB_HOST"
            }
        }

        return null
    }

    /**
     * Produces a redacted tag summary for diagnostics so non-WhatsApp website domains
     * (e.g., personal email or banking sites) are never leaked.
     */
    fun redactTag(tag: String?): String {
        if (tag.isNullOrBlank()) return "(none)"
        val cleaned = tag.trim()
        return if (cleaned.startsWith("p#")) {
            val originCandidate = cleaned.removePrefix("p#").substringBefore("#")
            if (isExactWhatsAppWebUrl(originCandidate)) {
                "p#https://$WHATSAPP_WEB_HOST"
            } else {
                "p#<redacted-other-origin>"
            }
        } else {
            "<redacted-tag>"
        }
    }

    fun parseBrowserNotification(
        tag: String?,
        subText: String?,
        channelId: String?,
        rawTitle: String?,
        rawBody: String?
    ): WebParseOutcome {
        val originSource = verifyOrigin(tag, subText, channelId)
            ?: return WebParseOutcome.Rejected(
                reason = "Origin did not match $WHATSAPP_WEB_HOST",
                redactedTag = redactTag(tag)
            )

        val title = rawTitle?.trim().orEmpty()
        val body = rawBody?.trim().orEmpty()
        if (title.isEmpty() || body.isEmpty()) {
            return WebParseOutcome.Rejected(
                reason = "Matched $WHATSAPP_WEB_HOST but title or body was empty",
                redactedTag = redactTag(tag)
            )
        }

        val (chatTitle, sender, cleanBody, isGroup) = parseWhatsAppWebFields(title, body)
        return WebParseOutcome.Matched(
            ParsedWebMessage(
                chatTitle = chatTitle,
                sender = sender,
                text = cleanBody,
                isGroup = isGroup,
                originSource = originSource
            )
        )
    }

    private data class ParsedFields(
        val chatTitle: String,
        val sender: String,
        val body: String,
        val isGroup: Boolean
    )

    private fun parseWhatsAppWebFields(title: String, body: String): ParsedFields {
        // Pattern 1: "Sender @ Group Name"
        if (title.contains(" @ ")) {
            val sender = title.substringBefore(" @ ").trim()
            val group = title.substringAfter(" @ ").trim()
            if (sender.isNotEmpty() && group.isNotEmpty()) {
                return ParsedFields(group, sender, stripLeadingSenderPrefix(sender, body), isGroup = true)
            }
        }

        // Pattern 2: "Group Name (Sender Name)" — ignore count suffixes like "(12 messages)"
        val parenMatch = Regex("""^(.+?)\s*\(([^()]{1,40})\)$""").matchEntire(title)
        if (parenMatch != null) {
            val group = parenMatch.groupValues[1].trim()
            val inside = parenMatch.groupValues[2].trim()
            val isMessageCount = Regex("""^\d+\s+messages?$""", RegexOption.IGNORE_CASE).matches(inside)
            if (group.isNotEmpty() && inside.isNotEmpty() && !isMessageCount) {
                return ParsedFields(group, inside, stripLeadingSenderPrefix(inside, body), isGroup = true)
            }
        }

        // Pattern 3: title = "Group Name", body = "Sender: actual message"
        val bodySenderMatch = Regex("""^([^:\n]{1,40}):\s+(.+)$""", RegexOption.DOT_MATCHES_ALL).matchEntire(body)
        if (bodySenderMatch != null) {
            val possibleSender = bodySenderMatch.groupValues[1].trim()
            val rest = bodySenderMatch.groupValues[2].trim()
            val looksLikeLabel = possibleSender.startsWith("http", ignoreCase = true) ||
                possibleSender.lowercase() in setOf(
                    "hiring", "urgent", "role", "link", "note", "update",
                    "deadline", "apply", "contact", "date", "time", "venue",
                    "location", "salary", "ctc", "stipend", "reminder"
                )
            if (!looksLikeLabel && rest.isNotEmpty()) {
                return ParsedFields(title, possibleSender, rest, isGroup = true)
            }
        }

        // Pattern 4: 1-on-1 chat or unparsed format (preserve full body safely)
        return ParsedFields(title, title, body, isGroup = false)
    }

    private fun stripLeadingSenderPrefix(sender: String, body: String): String {
        val prefix = "$sender:"
        return if (body.startsWith(prefix, ignoreCase = true)) {
            body.substring(prefix.length).trim().ifEmpty { body }
        } else {
            body
        }
    }

    private fun isExactWhatsAppWebUrl(candidate: String): Boolean {
        return runCatching {
            val uri = URI(candidate.trim())
            uri.scheme?.equals("https", ignoreCase = true) == true &&
                uri.host?.equals(WHATSAPP_WEB_HOST, ignoreCase = true) == true &&
                (uri.port == -1 || uri.port == 443)
        }.getOrDefault(false)
    }

    fun runSelfTests(): List<ParserSelfTestResult> {
        val checks = listOf(
            "Chrome 1-on-1 chat" to {
                val res = parseBrowserNotification(
                    tag = "p#https://web.whatsapp.com#1",
                    subText = "web.whatsapp.com",
                    channelId = "sites",
                    rawTitle = "Rahul",
                    rawBody = "Send me the PDF"
                )
                res is WebParseOutcome.Matched && res.message.chatTitle == "Rahul" && res.message.text == "Send me the PDF"
            },
            "Chrome group (Group (Sender))" to {
                val res = parseBrowserNotification(
                    tag = "p#https://web.whatsapp.com#2",
                    subText = "web.whatsapp.com",
                    channelId = "sites",
                    rawTitle = "Tech Jobs (Amina)",
                    rawBody = "Hiring Android Dev https://example.com"
                )
                res is WebParseOutcome.Matched && res.message.chatTitle == "Tech Jobs" && res.message.sender == "Amina" && res.message.isGroup
            },
            "Chrome group (Sender @ Group)" to {
                val res = parseBrowserNotification(
                    tag = "p#https://web.whatsapp.com#3",
                    subText = "web.whatsapp.com",
                    channelId = "sites",
                    rawTitle = "Amina @ Tech Jobs",
                    rawBody = "Amina: Apply before Friday"
                )
                res is WebParseOutcome.Matched && res.message.chatTitle == "Tech Jobs" && res.message.sender == "Amina" && res.message.text == "Apply before Friday"
            },
            "Preserve 'Hiring:' headline" to {
                val res = parseBrowserNotification(
                    tag = "p#https://web.whatsapp.com#4",
                    subText = "web.whatsapp.com",
                    channelId = "sites",
                    rawTitle = "Jobs Board",
                    rawBody = "Hiring: Backend Engineer in Riyadh"
                )
                res is WebParseOutcome.Matched && res.message.text == "Hiring: Backend Engineer in Riyadh"
            },
            "Block spoofed fake-whatsapp.com" to {
                val res = parseBrowserNotification(
                    tag = "p#https://fake-whatsapp.com#9",
                    subText = "fake-whatsapp.com",
                    channelId = "sites",
                    rawTitle = "Bank Alert",
                    rawBody = "OTP 123456"
                )
                res is WebParseOutcome.Rejected && res.redactedTag == "p#<redacted-other-origin>"
            },
            "Block non-WA site (Gmail web)" to {
                val res = parseBrowserNotification(
                    tag = "p#https://mail.google.com#5",
                    subText = "mail.google.com",
                    channelId = "sites",
                    rawTitle = "Private Email",
                    rawBody = "Sensitive content"
                )
                res is WebParseOutcome.Rejected
            }
        )

        return checks.map { (name, fn) ->
            val ok = runCatching(fn).getOrDefault(false)
            ParserSelfTestResult(
                name = name,
                passed = ok,
                detail = if (ok) "Passed" else "Failed"
            )
        }
    }
}
