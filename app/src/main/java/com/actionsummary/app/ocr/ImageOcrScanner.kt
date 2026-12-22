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
        private const val MIN_OCR_TEXT_CHARS = 20
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
    }

    suspend fun scanCorrelatedImages(
        insertMessage: suspend (RawMessageEntity) -> Boolean
    ): ImageScanResult = withContext(Dispatchers.IO) {
        val settings = settingsStore.current()
        if (!settings.imageOcrEnabled) {
            return@withContext ImageScanResult(0, 0)
        }
        val folderUriStr = settings.whatsappImagesTreeUri
        if (folderUriStr.isBlank()) {
            return@withContext ImageScanResult(0, 0, "WhatsApp Images folder not selected.")
        }

        val pendingEvents = settings.pendingPhotoEvents
        if (pendingEvents.isEmpty()) {
            return@withContext ImageScanResult(0, 0)
        }

        val treeUri = runCatching { Uri.parse(folderUriStr) }.getOrNull()
            ?: return@withContext ImageScanResult(0, 0, "Invalid folder URI.")

        val rootDir = DocumentFile.fromTreeUri(context, treeUri)
        if (rootDir == null || !rootDir.isDirectory || !rootDir.canRead()) {
            return@withContext ImageScanResult(
                0,
                0,
                "Can't read WhatsApp Images folder. Re-select it in Settings."
            )
        }

        val processedUris = settings.processedImageUris.toMutableSet()
        val earliestAllowed = (pendingEvents.minOf { it.timestampMillis }) - PhotoMatcher.WINDOW_BEFORE_MS

        val candidates = rootDir.listFiles()
            .asSequence()
            .filter { file ->
                if (!file.isFile) return@filter false
                val uriStr = file.uri.toString()
                if (uriStr in processedUris) return@filter false
                val mimeOk = file.type?.startsWith("image/", ignoreCase = true) == true
                val extOk = file.name?.substringAfterLast('.', "")?.lowercase() in IMAGE_EXTENSIONS
                if (!mimeOk && !extOk) return@filter false
                file.lastModified() >= earliestAllowed
            }
            .sortedBy { it.lastModified() }
            .toList()

        if (candidates.isEmpty()) {
            settingsStore.pruneOldPhotoEvents()
            return@withContext ImageScanResult(0, 0)
        }

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        var scannedCount = 0
        var savedCount = 0
        val newlyProcessed = mutableListOf<String>()

        try {
            for (doc in candidates) {
                val matchedEvent = PhotoMatcher.findMatchingEvent(doc.lastModified(), pendingEvents)
                    ?: continue

                val bitmap = decodeDownsampled(doc.uri) ?: run {
                    newlyProcessed += doc.uri.toString()
                    continue
                }

                val extractedText = try {
                    val inputImage = InputImage.fromBitmap(bitmap, 0)
                    recognizer.process(inputImage).await().text.trim()
                } catch (_: Exception) {
                    ""
                } finally {
                    bitmap.recycle()
                }

                scannedCount++
                newlyProcessed += doc.uri.toString()

                if (extractedText.length < MIN_OCR_TEXT_CHARS) {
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

        ImageScanResult(scannedCount, savedCount)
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
