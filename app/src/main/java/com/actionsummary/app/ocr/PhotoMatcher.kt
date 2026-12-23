package com.actionsummary.app.ocr

import kotlinx.serialization.Serializable

@Serializable
data class PhotoNotificationEvent(
    val chatKey: String,
    val chatTitle: String,
    val sender: String,
    val timestampMillis: Long
)

object PhotoMatcher {
    // WhatsApp may save the downloaded file slightly before or up to 5 min after the alert on slower Wi-Fi.
    const val WINDOW_BEFORE_MS = 10_000L
    const val WINDOW_AFTER_MS = 5 * 60_000L

    private val photoStubRegex = Regex(
        """^(?:[^\p{L}\p{N}]*\s*)?(?:photo|image|sent an image|sent a photo|new photo)(?:\s|[:\-–—]|$)""",
        RegexOption.IGNORE_CASE
    )

    fun isPhotoNotificationText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        return photoStubRegex.containsMatchIn(trimmed)
    }

    /**
     * Finds the closest pending photo notification from a tracked chat within [-10s, +5m]
     * of the image file's last-modified timestamp. Returns null if no tracked chat matches,
     * so personal/family images from untracked chats are never opened or OCR'd.
     */
    fun findMatchingEvent(
        fileTimestampMillis: Long,
        events: List<PhotoNotificationEvent>
    ): PhotoNotificationEvent? {
        return events
            .filter { ev ->
                val delta = fileTimestampMillis - ev.timestampMillis
                delta in -WINDOW_BEFORE_MS..WINDOW_AFTER_MS
            }
            .minByOrNull { kotlin.math.abs(fileTimestampMillis - it.timestampMillis) }
    }
}
