package com.actionsummary.app

import com.actionsummary.app.llm.MessageUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageUtilsTest {

    @Test
    fun noiseFilterDropsFillerAndMediaStubs() {
        assertTrue(MessageUtils.isNoiseMessage("ok"))
        assertTrue(MessageUtils.isNoiseMessage("Thanks!"))
        assertTrue(MessageUtils.isNoiseMessage("CFBR"))
        assertTrue(MessageUtils.isNoiseMessage("interested"))
        assertTrue(MessageUtils.isNoiseMessage("👍🔥"))
        assertTrue(MessageUtils.isNoiseMessage("📷 Photo"))
        assertTrue(MessageUtils.isNoiseMessage("This message was deleted"))
    }

    @Test
    fun noiseFilterKeepsShortActionableAndLongPosts() {
        assertFalse(MessageUtils.isNoiseMessage("Apply here: https://example.com/job"))
        assertFalse(MessageUtils.isNoiseMessage("Call HR +91 9876543210"))
        assertFalse(MessageUtils.isNoiseMessage("jobs@acme.io"))
        assertFalse(MessageUtils.isNoiseMessage("Hiring"))
        assertFalse(
            MessageUtils.isNoiseMessage(
                "We have an opening for a junior backend developer in Bengaluru with flexible hours and strong mentorship."
            )
        )
    }

    @Test
    fun extractsUrlsEmailsAndPhones() {
        val sample = """
            Role: Android Intern
            Apply at https://careers.example.com/apply?id=123.
            Email resume to hr.team@example.org or WhatsApp +91 98765-43210.
        """.trimIndent()

        assertEquals(listOf("https://careers.example.com/apply?id=123"), MessageUtils.extractUrls(sample))
        assertEquals(listOf("hr.team@example.org"), MessageUtils.extractEmails(sample))
        assertTrue(MessageUtils.extractPhones(sample).any { it.contains("98765") })
    }

    @Test
    fun detectsPossibleTruncation() {
        assertTrue(MessageUtils.isPossiblyTruncated("Huge job description that gets cut off…"))
        assertTrue(MessageUtils.isPossiblyTruncated("Huge job description..."))
        assertFalse(MessageUtils.isPossiblyTruncated("Complete post. Apply before Friday."))
    }

    @Test
    fun hashesStayStableAcrossWhitespaceWithinBucket() {
        val ts = 1_700_000_000_000L
        val h1 = MessageUtils.contentHash("k", "Rahul", "Hiring   now\napply", ts)
        val h2 = MessageUtils.contentHash("k", "Rahul", "hiring now apply", ts + 30_000L)
        val p1 = MessageUtils.prefixHash("k", "Rahul", "A".repeat(120), ts)
        val p2 = MessageUtils.prefixHash("k", "Rahul", "A".repeat(250), ts)

        assertEquals(h1, h2)
        assertEquals(p1, p2)
        assertNotEquals(h1, MessageUtils.contentHash("k", "Rahul", "Different text", ts))
    }
}
