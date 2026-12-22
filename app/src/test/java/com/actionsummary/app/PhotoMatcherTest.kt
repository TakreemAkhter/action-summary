package com.actionsummary.app

import com.actionsummary.app.ocr.PhotoMatcher
import com.actionsummary.app.ocr.PhotoNotificationEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoMatcherTest {

    @Test
    fun detectsPhotoNotificationTexts() {
        assertTrue(PhotoMatcher.isPhotoNotificationText("📷 Photo"))
        assertTrue(PhotoMatcher.isPhotoNotificationText("Photo"))
        assertTrue(PhotoMatcher.isPhotoNotificationText("Image"))
        assertTrue(PhotoMatcher.isPhotoNotificationText("Sent an image"))
        assertTrue(PhotoMatcher.isPhotoNotificationText("📷 Photo: Apply here"))
        assertFalse(PhotoMatcher.isPhotoNotificationText("Hiring Android developer"))
        assertFalse(PhotoMatcher.isPhotoNotificationText("Good morning"))
    }

    @Test
    fun matchesClosestTrackedEventInsideWindowAndIgnoresOthers() {
        val base = 1_700_000_000_000L
        val events = listOf(
            PhotoNotificationEvent("k1", "Job Group A", "Alice", base),
            PhotoNotificationEvent("k2", "Job Group B", "Bob", base + 40_000L)
        )

        // File saved 5s after Group A notification -> matches Group A
        val matchA = PhotoMatcher.findMatchingEvent(base + 5_000L, events)
        assertNotNull(matchA)
        assertEquals("Job Group A", matchA?.chatTitle)

        // File saved 38s after base (2s before Group B) -> matches Group B
        val matchB = PhotoMatcher.findMatchingEvent(base + 38_000L, events)
        assertNotNull(matchB)
        assertEquals("Job Group B", matchB?.chatTitle)

        // File saved 10 minutes later (e.g. personal/family photo) -> rejected
        assertNull(PhotoMatcher.findMatchingEvent(base + 600_000L, events))

        // File saved 30s before any photo event -> rejected
        assertNull(PhotoMatcher.findMatchingEvent(base - 30_000L, events))
    }
}
