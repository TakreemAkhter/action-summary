package com.actionsummary.app.llm

import java.security.MessageDigest

object MessageUtils {
    private const val TIME_BUCKET_MS = 2 * 60 * 1000L // 2-minute bucket for WhatsApp re-posts
    private const val PREFIX_LENGTH = 80

    private val urlRegex = Regex("""https?://\S+|www\.\S+""", RegexOption.IGNORE_CASE)
    private val emailRegex = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private val phoneRegex = Regex("""(?:\+?\d[\d\s\-().]{6,}\d)""")
    private val whitespaceRegex = Regex("""\s+""")

    private val mediaStubs = setOf(
        "photo", "image", "video", "audio", "voice message", "sticker",
        "gif", "document", "contact card", "location", "live location",
        "poll", "this message was deleted", "you deleted this message",
        "missed voice call", "missed video call", "waiting for this message"
    )

    private val noiseWords = setOf(
        "ok", "okay", "k", "kk", "yes", "no", "yup", "nope", "yeah", "sure",
        "thanks", "thank you", "thx", "ty", "gm", "gn", "good morning",
        "good night", "hi", "hello", "hey", "nice", "great", "cool", "wow",
        "congrats", "congratulations", "happy birthday", "hbd", "cfbr",
        "bump", "interested", "intrested", "following", "noted", "done",
        "same", "true", "haha", "lol", "lmao", "rofl", "bhai", "bro",
        "+1", "++", "agreed", "please", "pls", "plz", "send", "shared",
        "received", "check", "seen"
    )

    private val importantKeywords = listOf(
        "hiring", "hire", "job", "intern", "internship", "opening", "vacancy",
        "referral", "refer", "apply", "deadline", "last date", "register",
        "registration", "form", "link", "resume", "cv", "ctc", "stipend",
        "salary", "lpa", "remote", "hybrid", "onsite", "interview", "role",
        "opportunity", "scholarship", "grant", "hackathon", "workshop",
        "bootcamp", "fellowship", "fresher", "experienced", "urgent",
        "requirements", "eligibility", "batch", "contact", "hr", "email", "dm"
    )

    fun normalizeWhitespace(text: String): String =
        text.trim().replace(whitespaceRegex, " ")

    fun contentHash(chatKey: String, sender: String, text: String, timestampMs: Long): String {
        val bucket = timestampMs / TIME_BUCKET_MS
        val normalized = normalizeWhitespace(text).lowercase()
        return sha256("$chatKey|${sender.trim().lowercase()}|$normalized|$bucket")
    }

    fun prefixHash(chatKey: String, sender: String, text: String, timestampMs: Long): String {
        val bucket = timestampMs / TIME_BUCKET_MS
        val prefix = normalizeWhitespace(text).lowercase().take(PREFIX_LENGTH)
        return sha256("$chatKey|${sender.trim().lowercase()}|$prefix|$bucket")
    }

    fun isPossiblyTruncated(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.endsWith("…") || trimmed.endsWith("...")) return true
        // Android / WhatsApp often caps notification text around ~2000–5000 chars
        return trimmed.length >= 2000 && !trimmed.endsWith(".") && !trimmed.endsWith("!")
    }

    fun isNoiseMessage(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true

        val lower = normalizeWhitespace(trimmed).lowercase()
        val stripped = lower.trimEnd('.', '!', '?', ',', ':', ';')

        // Strip leading emoji/media icons used by WhatsApp notification previews
        val withoutLeadingSymbols = stripped.replace(Regex("""^[^\p{L}\p{N}]+"""), "").trim()
        if (withoutLeadingSymbols.isEmpty()) return true
        if (withoutLeadingSymbols in mediaStubs) return true
        if (withoutLeadingSymbols in noiseWords) return true

        // Always keep messages with actionable artifacts
        if (urlRegex.containsMatchIn(trimmed)) return false
        if (emailRegex.containsMatchIn(trimmed)) return false
        if (phoneRegex.containsMatchIn(trimmed)) return false
        if (importantKeywords.any { lower.contains(it) }) return false

        // Keep longer messages even without explicit keywords
        if (trimmed.length >= 45) return false

        // Drop short casual chatter
        return trimmed.length < 18
    }

    fun extractUrls(text: String): List<String> =
        urlRegex.findAll(text)
            .map { it.value.trimEnd('.', ',', ';', ')', ']', '>') }
            .distinct()
            .toList()

    fun extractEmails(text: String): List<String> =
        emailRegex.findAll(text).map { it.value }.distinct().toList()

    fun extractPhones(text: String): List<String> =
        phoneRegex.findAll(text)
            .map { it.value.trim() }
            .filter { candidate ->
                val digits = candidate.count { it.isDigit() }
                digits in 7..15
            }
            .distinct()
            .toList()

    fun estimateTokens(charCount: Int): Int = ((charCount + 3) / 4).coerceAtLeast(0)

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(bytes.size * 2) {
            for (b in bytes) {
                append(((b.toInt() ushr 4) and 0xF).toString(16))
                append((b.toInt() and 0xF).toString(16))
            }
        }
    }
}
