package com.actionsummary.app

import com.actionsummary.app.service.WebNotificationParser
import com.actionsummary.app.service.WebParseOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebNotificationParserTest {

    @Test
    fun allBuiltInSelfTestsPass() {
        val results = WebNotificationParser.runSelfTests()
        assertTrue(results.isNotEmpty())
        val failed = results.filterNot { it.passed }
        assertTrue("Failed self-tests: $failed", failed.isEmpty())
    }

    @Test
    fun rejectsSpoofedSubdomainsAndSubstrings() {
        val spoofed = listOf(
            "p#https://web.whatsapp.com.evil.test#1" to "web.whatsapp.com.evil.test",
            "p#https://fake-web.whatsapp.com#2" to "fake-web.whatsapp.com",
            "p#http://web.whatsapp.com#3" to null,
            "p#https://mail.google.com#4" to "mail.google.com",
            null to "my-whatsapp-notes.com"
        )
        for ((tag, subText) in spoofed) {
            val res = WebNotificationParser.parseBrowserNotification(
                tag = tag,
                subText = subText,
                channelId = "default_sites",
                rawTitle = "Alert",
                rawBody = "OTP 999999"
            )
            assertTrue("Should reject tag=$tag subText=$subText", res is WebParseOutcome.Rejected)
        }
    }

    @Test
    fun redactsOtherOriginsInDiagnostics() {
        assertEquals("p#<redacted-other-origin>", WebNotificationParser.redactTag("p#https://mail.google.com#12"))
        assertEquals("p#https://web.whatsapp.com", WebNotificationParser.redactTag("p#https://web.whatsapp.com#12"))
        assertEquals("(none)", WebNotificationParser.redactTag(null))
    }

    @Test
    fun acceptsExactSubTextWhenTagMissing() {
        val res = WebNotificationParser.parseBrowserNotification(
            tag = null,
            subText = "web.whatsapp.com",
            channelId = "browser_notifications",
            rawTitle = "Riyadh Jobs (Omar)",
            rawBody = "Hiring QA Engineer — send CV"
        )
        assertTrue(res is WebParseOutcome.Matched)
        val msg = (res as WebParseOutcome.Matched).message
        assertEquals("Riyadh Jobs", msg.chatTitle)
        assertEquals("Omar", msg.sender)
        assertTrue(msg.isGroup)
        assertEquals("subText:web.whatsapp.com", msg.originSource)
    }

    @Test
    fun preservesSingleChatFormat() {
        val res = WebNotificationParser.parseBrowserNotification(
            tag = "p#https://web.whatsapp.com#7",
            subText = "web.whatsapp.com",
            channelId = "sites",
            rawTitle = "Tariq",
            rawBody = "Can you call me after 5pm?"
        )
        assertTrue(res is WebParseOutcome.Matched)
        val msg = (res as WebParseOutcome.Matched).message
        assertEquals("Tariq", msg.chatTitle)
        assertEquals("Tariq", msg.sender)
        assertFalse(msg.isGroup)
    }
}
