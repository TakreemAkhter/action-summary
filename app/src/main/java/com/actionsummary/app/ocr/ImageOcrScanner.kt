package com.actionsummary.app.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.actionsummary.app.data.db.RawMessageEntity
import com.actionsummary.app.data.prefs.SettingsStore
import com.actionsummary.app.llm.MessageUtils
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class ImageScanResult(
    val scannedImages: Int,
    val savedOcrMessages: Int,
    val note: String? = null
)

/**
 * Fully offline on-device OCR scanner using bundled Google ML Kit Latin text recognition.
 * - Uses SAF folder access (no broad READ_MEDIA_IMAGES gallery permission).
 * - Only opens/scans images whose timestamp correlates with a pending photo notification
 *   from a tracked WhatsApp chat/group/channel.
 * - Images never leave the phone.
 */
class ImageOcrScanner(
    private val context: Context,
    private val settingsStore: SettingsStore
) {
    companion object {
        private const val MAX_IMAGE_DIMENSION_PX = 1600
        private const val MIN_OCR_TEXT_CHARS = 12
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
    }

    suspend fun scanCorrelatedImages(
        insertMessage: suspend (RawMessageEntity) -> Boolean
    ): ImageScanResult = withContext(Dispatchers.IO) {
        val settings = settingsStore.current()
        if (!settings.imageOcrEnabled) {
            return@withContext ImageScanResult(0, 0, "Image OCR is turned OFF.")
        }
        val folderUriStr = settings.whatsappImagesTreeUri
        if (folderUriStr.isBlank()) {
            return@withContext ImageScanResult(0, 0, "No photo access — WhatsApp Images folder not selected.")
        }

        val pendingEvents = settings.pendingPhotoEvents
        if (pendingEvents.isEmpty()) {
            return@withContext ImageScanResult(0, 0, "No pending photo alerts from tracked chats.")
        }

        val treeUri = runCatching { Uri.parse(folderUriStr) }.getOrNull()
            ?: return@withContext ImageScanResult(0, 0, "Invalid folder URI — re-select folder.")

        val rootDir = DocumentFile.fromTreeUri(context, treeUri)
        if (rootDir == null || !rootDir.isDirectory || !rootDir.canRead()) {
            return@withContext ImageScanResult(
                0,
                0,
                "Lost read access to WhatsApp Images folder — re-select it in Settings."
            )
        }

        val processedUris = settings.processedImageUris.toMutableSet()
        val earliestAllowed = (pendingEvents.minOf { it.timestampMillis }) - PhotoMatcher.WINDOW_BEFORE_MS

        val allNewImages = rootDir.listFiles()
            .asSequence()
            .filter { file ->
                if (!file.isFile) return@filter false
                if (file.uri.toString() in processedUris) return@filter false
                val mimeOk = file.type?.startsWith("image/", ignoreCase = true) == true
                val extOk = file.name?.substringAfterLast('.', "")?.lowercase() in IMAGE_EXTENSIONS
                mimeOk || extOk
            }
            .toList()

        val candidates = allNewImages
            .filter { it.lastModified() >= earliestAllowed }
            .sortedBy { it.lastModified() }

        if (candidates.isEmpty()) {
            val newestMs = allNewImages.maxOfOrNull { it.lastModified() } ?: 0L
            val note = if (allNewImages.isEmpty()) {
                "No new images found in selected folder (check Photo auto-download)."
            } else {
                val deltaSec = ((newestMs - pendingEvents.maxOf { it.timestampMillis }) / 1000L)
                "0 images within [-10s, +5m] of photo alert (newest image delta: ${deltaSec}s)."
            }
            settingsStore.pruneOldPhotoEvents()
            return@withContext ImageScanResult(0, 0, note)
        }

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        var scannedCount = 0
        var savedCount = 0
        var skippedShortCount = 0
        var errorNote: String? = null
        val newlyProcessed = mutableListOf<String>()

        try {
            for (doc in candidates) {
                val matchedEvent = PhotoMatcher.findMatchingEvent(doc.lastModified(), pendingEvents)
                    ?: continue

                // Prefer InputImage.fromFilePath so EXIF rotation is respected automatically;
                // fall back to downsampled bitmap if file path loading fails.
                val extractedText = try {
                    val fileImage = runCatching { InputImage.fromFilePath(context, doc.uri) }.getOrNull()
                    if (fileImage != null) {
                        recognizer.process(fileImage).await().text.trim()
                    } else {
                        val bitmap = decodeDownsampled(doc.uri)
                        if (bitmap == null) {
                            errorNote = "Could not decode image file."
                            continue // Don't permanently mark failed decode as processed.
                        }
                        try {
                            recognizer.process(InputImage.fromBitmap(bitmap, 0)).await().text.trim()
                        } finally {
                            bitmap.recycle()
                        }
                    }
                } catch (e: Exception) {
                    errorNote = "OCR error: ${e.message?.take(80) ?: e::class.simpleName}"
                    continue // Don't permanently mark failed OCR as processed.
                }

                scannedCount++
                newlyProcessed += doc.uri.toString()

                if (extractedText.length < MIN_OCR_TEXT_CHARS) {
                    skippedShortCount++
                    continue
                }

                val taggedText = "[IMAGE POSTER OCR]\n$extractedText"
                val contentHash = MessageUtils.contentHash(
                    matchedEvent.chatKey,
                    matchedEvent.sender,
                    taggedText,
                    matchedEvent.timestampMillis
                )
                val prefixHash = MessageUtils.prefixHash(
                    matchedEvent.chatKey,
                    matchedEvent.sender,
                    taggedText,
                    matchedEvent.timestampMillis
                )

                val saved = insertMessage(
                    RawMessageEntity(
                        chatKey = matchedEvent.chatKey,
                        chatTitle = matchedEvent.chatTitle,
                        sender = matchedEvent.sender,
                        text = taggedText,
                        timestamp = doc.lastModified().takeIf { it > 0L } ?: matchedEvent.timestampMillis,
                        contentHash = contentHash,
                        prefixHash = prefixHash,
                        isPossiblyTruncated = false
                    )
                )
                if (saved) savedCount++
            }
        } finally {
            recognizer.close()
        }

        if (newlyProcessed.isNotEmpty()) {
            settingsStore.markImagesProcessed(newlyProcessed)
        }
        settingsStore.pruneOldPhotoEvents()

        val status = buildString {
            append("Scanned $scannedCount image(s) → saved $savedCount poster(s)")
            if (skippedShortCount > 0) append(", $skippedShortCount had little/no text")
            if (errorNote != null) append(" • $errorNote")
        }
        ImageScanResult(scannedCount, savedCount, status)
    }

    private fun decodeDownsampled(uri: Uri): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            var longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / sampleSize > MAX_IMAGE_DIMENSION_PX) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }.getOrNull()
    }
}
