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

    private val strongOpportunityPhrases = listOf(
        "hiring", "job opening", "job openings", "open roles", "open positions",
        "internship", "internships", "vacancy", "vacancies", "referral",
        "apply now", "link to apply", "how to apply", "last date", "deadline",
        "register now", "registration", "careers", "scholarship", "fellowship",
        "hackathon", "walk-in", "walk in", "ctc", "stipend", "lpa", "fresher",
        "freshers", "send resume", "send cv", "share resume", "shortlist"
    )

    private val secondaryOpportunityWords = listOf(
        "job", "jobs", "career", "apply", "role", "roles", "intern", "hire",
        "opportunity", "opportunities", "salary", "remote", "hybrid", "onsite",
        "interview", "eligibility", "eligible", "batch", "resume", "cv", "hr",
        "recruiter", "recruitment", "joining", "experience", "experienced",
        "package", "compensation", "bootcamp", "workshop", "form", "urgent"
    )

    fun isPossiblyTruncated(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.endsWith("…") || trimmed.endsWith("...")) return true
        val endsCleanly = trimmed.endsWith(".") ||
            trimmed.endsWith("!") ||
            trimmed.endsWith("?") ||
            trimmed.endsWith(")") ||
            trimmed.endsWith("]") ||
            urlRegex.containsMatchIn(trimmed.takeLast(80))
        // WhatsApp on Android often cuts long notifications around 500–2048 chars mid-sentence/word.
        return trimmed.length >= 450 && !endsCleanly
    }

    /**
     * Conservative local detector for truncated messages that may have lost their
     * apply link or contact details before Android handed them to our listener.
     * Avoids flagging general news/sports articles as probable jobs.
     */
    fun looksLikeProbableOpportunity(
        text: String,
        extraKeywords: Set<String> = emptySet()
    ): Boolean {
        val lower = normalizeWhitespace(text).lowercase()
        if (lower.isEmpty()) return false
        if (strongOpportunityPhrases.any { lower.contains(it) }) return true
        val wordTokens = Regex("""\b[a-z]+\b""").findAll(lower).map { it.value }.toSet()
        if (secondaryOpportunityWords.count { it in wordTokens } >= 2) return true
        if (extraKeywords.isNotEmpty()) {
            val dynamicMatches = extraKeywords.count { kw ->
                val clean = kw.trim().lowercase()
                clean.length >= 3 && (if (clean.contains(' ')) lower.contains(clean) else clean in wordTokens)
            }
            if (dynamicMatches >= 2) return true
        }
        return false
    }

    fun extractHeadline(text: String, maxLen: Int = 64): String {
        val skipNoiseLines = listOf("homepage", "logo", "global (", "contact us", "get app", "read more")
        val candidate = text.lineSequence()
            .map { it.trim() }
            .firstOrNull { line ->
                line.length in 10..120 &&
                    skipNoiseLines.none { line.contains(it, ignoreCase = true) }
            }
            ?: text.trim().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        return if (candidate.length > maxLen) candidate.take(maxLen - 1).trimEnd() + "…" else candidate
    }

    fun isNoiseMessage(
        text: String,
        extraKeywords: Set<String> = emptySet()
    ): Boolean {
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

        // Keep if it matches either dynamic prompt-compiled keywords or built-in fallback keywords
        val wordTokens = Regex("""\b[a-z]+\b""").findAll(lower).map { it.value }.toSet()
        if (extraKeywords.isNotEmpty()) {
            val matchedDynamic = extraKeywords.any { kw ->
                val clean = kw.trim().lowercase()
                clean.length >= 2 && (if (clean.contains(' ')) lower.contains(clean) else clean in wordTokens)
            }
            if (matchedDynamic) return false
        } else {
            if (importantKeywords.any { lower.contains(it) }) return false
        }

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
