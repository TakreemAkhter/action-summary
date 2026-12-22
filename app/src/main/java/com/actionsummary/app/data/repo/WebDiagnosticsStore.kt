package com.actionsummary.app.data.repo

import com.actionsummary.app.service.WebNotificationParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class WebDiagnosticEvent(
    val timestamp: Long,
    val browserPackage: String,
    val browserLabel: String,
    val matched: Boolean,
    val originInfo: String,
    val channelId: String,
    val hasSubText: Boolean,
    val hasBigText: Boolean,
    val parsedChatTitle: String? = null,
    val parsedSender: String? = null,
    val bodyLength: Int? = null,
    val isPossiblyTruncated: Boolean = false,
    val reason: String
)

data class WebDiagnosticsState(
    val liveTestEndsAtMillis: Long = 0L,
    val sessionMatchedCount: Int = 0,
    val sessionRejectedCount: Int = 0,
    val events: List<WebDiagnosticEvent> = emptyList()
) {
    fun isLiveTestActive(nowMillis: Long = System.currentTimeMillis()): Boolean =
        liveTestEndsAtMillis > nowMillis
}

/**
 * Strictly in-memory ring buffer for troubleshooting WhatsApp Web browser notifications.
 * Never persisted to Room DB and never sent to Gemini. Non-WhatsApp browser notifications
 * record redacted structural metadata only (no titles or message bodies).
 */
class WebDiagnosticsStore {
    companion object {
        private const val MAX_EVENTS = 15
        private const val LIVE_TEST_DURATION_MS = 2 * 60 * 1000L
    }

    private val _state = MutableStateFlow(WebDiagnosticsState())
    val state: StateFlow<WebDiagnosticsState> = _state.asStateFlow()

    fun isLiveTestRunning(): Boolean = _state.value.isLiveTestActive()

    fun startLiveTest() {
        _state.update {
            it.copy(liveTestEndsAtMillis = System.currentTimeMillis() + LIVE_TEST_DURATION_MS)
        }
    }

    fun stopLiveTest() {
        _state.update { it.copy(liveTestEndsAtMillis = 0L) }
    }

    fun clearEvents() {
        _state.update {
            it.copy(events = emptyList(), sessionMatchedCount = 0, sessionRejectedCount = 0)
        }
    }

    fun recordEvent(event: WebDiagnosticEvent) {
        _state.update { current ->
            val updatedMatched = if (event.matched) current.sessionMatchedCount + 1 else current.sessionMatchedCount
            val updatedRejected = if (!event.matched) current.sessionRejectedCount + 1 else current.sessionRejectedCount
            val updatedEvents = if (current.isLiveTestActive()) {
                (listOf(event) + current.events).take(MAX_EVENTS)
            } else {
                current.events
            }
            current.copy(
                sessionMatchedCount = updatedMatched,
                sessionRejectedCount = updatedRejected,
                events = updatedEvents
            )
        }
    }

    fun buildRedactedReport(
        listenerEnabled: Boolean,
        webCaptureEnabled: Boolean,
        enabledBrowsers: Set<String>,
        hasActiveNetwork: Boolean,
        lastWebCaptureAt: Long,
        totalWebCaptures: Int
    ): String {
        val current = _state.value
        val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val lastText = if (lastWebCaptureAt > 0L) timeFmt.format(Date(lastWebCaptureAt)) else "Never"

        return buildString {
            appendLine("=== Action Summary Web Diagnostics (Redacted) ===")
            appendLine("Notification Access: $listenerEnabled")
            appendLine("Web Capture Enabled: $webCaptureEnabled")
            appendLine("Enabled Browsers: ${enabledBrowsers.joinToString { WebNotificationParser.browserLabel(it) }.ifBlank { "None" }}")
            appendLine("Network Connected: $hasActiveNetwork")
            appendLine("Total WA Web Captured: $totalWebCaptures")
            appendLine("Last WA Web Capture: $lastText")
            appendLine("Session Matched / Rejected: ${current.sessionMatchedCount} / ${current.sessionRejectedCount}")
            appendLine("--- Recent Live Test Events (${current.events.size}) ---")
            current.events.forEach { ev ->
                val ts = timeFmt.format(Date(ev.timestamp))
                val status = if (ev.matched) "MATCH" else "REJECT"
                val extra = if (ev.matched) {
                    "chars=${ev.bodyLength}, truncated=${ev.isPossiblyTruncated}"
                } else {
                    "subText=${ev.hasSubText}, bigText=${ev.hasBigText}"
                }
                appendLine("[$ts] $status | ${ev.browserLabel} | origin=${ev.originInfo} | ch=${ev.channelId} | $extra | ${ev.reason}")
            }
        }.trim()
    }
}
