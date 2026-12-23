package com.actionsummary.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.actionsummary.app.ocr.PhotoNotificationEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "action_summary_settings")

data class AppSettings(
    val apiKey: String = "",
    val modelName: String = SettingsStore.DEFAULT_MODEL,
    val promptCriteria: String = SettingsStore.DEFAULT_CRITERIA,
    val signalKeywords: List<String> = emptyList(),
    val antiPatterns: List<String> = emptyList(),
    val digestHour: Int = 6,
    val digestMinute: Int = 0,
    val notifyWhenEmpty: Boolean = false,
    val retentionDays: Int = 7,
    val onboardingCompleted: Boolean = false,
    val trackWhatsAppBusiness: Boolean = true,
    val trackAllChats: Boolean = false,
    val webCaptureEnabled: Boolean = false,
    val enabledBrowserPackages: Set<String> = setOf("com.android.chrome"),
    val lastWebCaptureAt: Long = 0L,
    val webCaptureCount: Int = 0,
    val imageOcrEnabled: Boolean = false,
    val whatsappImagesTreeUri: String = "",
    val pendingPhotoEvents: List<PhotoNotificationEvent> = emptyList(),
    val processedImageUris: List<String> = emptyList(),
    val lastOcrStatus: String = "No OCR scan run yet",
    val lastRunStatus: String = "Never run",
    val lastRunError: String = "",
    val lastRunAt: Long = 0L
)

class SettingsStore(private val context: Context) {

    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        val MODEL_PRESETS = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.1-flash-lite",
            "gemini-2.5-flash-lite"
        )
        const val DEFAULT_CRITERIA =
            "Find job opportunities, internships, referrals, hiring posts, scholarships, " +
                "events/workshops with registration deadlines, and any important action items " +
                "that could get buried under casual replies. Ignore chit-chat, greetings, memes, " +
                "and replies like 'interested', 'cfbr', or 'thanks'. For each item, extract " +
                "exact URLs, phone numbers, email addresses, deadlines, and key details " +
                "(company, role, location/remote, stipend/salary, eligibility if mentioned)."

        val PROMPT_PRESETS: List<Pair<String, String>> = listOf(
            "Jobs & Internships" to DEFAULT_CRITERIA,
            "Requests & Tasks" to (
                "Find messages asking me (or my group/team) to send, share, forward, pay, call, " +
                    "bring, or do something. Extract what is requested, who asked, any deadline, " +
                    "and exact links/numbers/emails mentioned."
                ),
            "Events & Deadlines" to (
                "Find upcoming events, meetings, exams, submissions, workshops, and payment or " +
                    "registration deadlines with exact dates, times, venues, and links."
                )
        )

        private val json = Json { ignoreUnknownKeys = true }

        private val KEY_API_KEY_ENC = stringPreferencesKey("api_key_enc")
        private val KEY_MODEL_NAME = stringPreferencesKey("model_name")
        private val KEY_PROMPT_CRITERIA = stringPreferencesKey("prompt_criteria")
        private val KEY_SIGNAL_KEYWORDS = stringPreferencesKey("signal_keywords_json")
        private val KEY_ANTI_PATTERNS = stringPreferencesKey("anti_patterns_json")
        private val KEY_DIGEST_HOUR = intPreferencesKey("digest_hour")
        private val KEY_DIGEST_MINUTE = intPreferencesKey("digest_minute")
        private val KEY_NOTIFY_EMPTY = booleanPreferencesKey("notify_empty")
        private val KEY_RETENTION_DAYS = intPreferencesKey("retention_days")
        private val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        private val KEY_TRACK_BUSINESS = booleanPreferencesKey("track_whatsapp_business")
        private val KEY_TRACK_ALL_CHATS = booleanPreferencesKey("track_all_chats")
        private val KEY_WEB_CAPTURE_ENABLED = booleanPreferencesKey("web_capture_enabled")
        private val KEY_ENABLED_BROWSERS = stringPreferencesKey("enabled_browsers_json")
        private val KEY_LAST_WEB_CAPTURE_AT = longPreferencesKey("last_web_capture_at")
        private val KEY_WEB_CAPTURE_COUNT = intPreferencesKey("web_capture_count")
        private val KEY_IMAGE_OCR_ENABLED = booleanPreferencesKey("image_ocr_enabled")
        private val KEY_WHATSAPP_IMAGES_TREE_URI = stringPreferencesKey("whatsapp_images_tree_uri")
        private val KEY_PENDING_PHOTO_EVENTS = stringPreferencesKey("pending_photo_events_json")
        private val KEY_PROCESSED_IMAGE_URIS = stringPreferencesKey("processed_image_uris_json")
        private val KEY_LAST_OCR_STATUS = stringPreferencesKey("last_ocr_status")
        private val KEY_LAST_RUN_STATUS = stringPreferencesKey("last_run_status")
        private const val MAX_PENDING_PHOTO_EVENTS = 120
        private const val MAX_PROCESSED_IMAGE_URIS = 500
        private const val PHOTO_EVENT_TTL_MS = 48L * 60 * 60 * 1000L
        private val KEY_LAST_RUN_ERROR = stringPreferencesKey("last_run_error")
        private val KEY_LAST_RUN_AT = longPreferencesKey("last_run_at")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            apiKey = KeystoreCrypto.decrypt(prefs[KEY_API_KEY_ENC].orEmpty()),
            modelName = prefs[KEY_MODEL_NAME]?.takeIf { it.isNotBlank() } ?: DEFAULT_MODEL,
            promptCriteria = prefs[KEY_PROMPT_CRITERIA]?.takeIf { it.isNotBlank() } ?: DEFAULT_CRITERIA,
            signalKeywords = prefs[KEY_SIGNAL_KEYWORDS]?.let {
                runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList())
            }.orEmpty(),
            antiPatterns = prefs[KEY_ANTI_PATTERNS]?.let {
                runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList())
            }.orEmpty(),
            digestHour = prefs[KEY_DIGEST_HOUR] ?: 6,
            digestMinute = prefs[KEY_DIGEST_MINUTE] ?: 0,
            notifyWhenEmpty = prefs[KEY_NOTIFY_EMPTY] ?: false,
            retentionDays = prefs[KEY_RETENTION_DAYS] ?: 7,
            onboardingCompleted = prefs[KEY_ONBOARDING_DONE] ?: false,
            trackWhatsAppBusiness = prefs[KEY_TRACK_BUSINESS] ?: true,
            trackAllChats = prefs[KEY_TRACK_ALL_CHATS] ?: false,
            webCaptureEnabled = prefs[KEY_WEB_CAPTURE_ENABLED] ?: false,
            enabledBrowserPackages = prefs[KEY_ENABLED_BROWSERS]?.let {
                runCatching { json.decodeFromString<List<String>>(it).toSet() }
                    .getOrDefault(setOf("com.android.chrome"))
            } ?: setOf("com.android.chrome"),
            lastWebCaptureAt = prefs[KEY_LAST_WEB_CAPTURE_AT] ?: 0L,
            webCaptureCount = prefs[KEY_WEB_CAPTURE_COUNT] ?: 0,
            imageOcrEnabled = prefs[KEY_IMAGE_OCR_ENABLED] ?: false,
            whatsappImagesTreeUri = prefs[KEY_WHATSAPP_IMAGES_TREE_URI].orEmpty(),
            pendingPhotoEvents = prefs[KEY_PENDING_PHOTO_EVENTS]?.let {
                runCatching { json.decodeFromString<List<PhotoNotificationEvent>>(it) }.getOrDefault(emptyList())
            }.orEmpty(),
            processedImageUris = prefs[KEY_PROCESSED_IMAGE_URIS]?.let {
                runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList())
            }.orEmpty(),
            lastOcrStatus = prefs[KEY_LAST_OCR_STATUS] ?: "No OCR scan run yet",
            lastRunStatus = prefs[KEY_LAST_RUN_STATUS] ?: "Never run",
            lastRunError = prefs[KEY_LAST_RUN_ERROR].orEmpty(),
            lastRunAt = prefs[KEY_LAST_RUN_AT] ?: 0L
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setApiKey(plainKey: String) {
        val trimmed = plainKey.trim()
        val encrypted = if (trimmed.isEmpty()) "" else KeystoreCrypto.encrypt(trimmed)
        context.dataStore.edit { it[KEY_API_KEY_ENC] = encrypted }
    }

    suspend fun setModelName(model: String) {
        val cleaned = model.trim().ifEmpty { DEFAULT_MODEL }
        context.dataStore.edit { it[KEY_MODEL_NAME] = cleaned }
    }

    suspend fun setPromptCriteria(criteria: String) {
        val cleaned = criteria.trim().ifEmpty { DEFAULT_CRITERIA }
        context.dataStore.edit { it[KEY_PROMPT_CRITERIA] = cleaned }
    }

    suspend fun setCompiledPromptConfig(
        signalKeywords: List<String>,
        antiPatterns: List<String>
    ) {
        val cleanKeywords = signalKeywords
            .map { it.trim().lowercase() }
            .filter { it.length in 2..32 }
            .distinct()
            .take(40)
        val cleanAntiPatterns = antiPatterns
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(10)
        context.dataStore.edit {
            it[KEY_SIGNAL_KEYWORDS] = json.encodeToString(cleanKeywords)
            it[KEY_ANTI_PATTERNS] = json.encodeToString(cleanAntiPatterns)
        }
    }

    suspend fun setDigestTime(hour: Int, minute: Int) {
        context.dataStore.edit {
            it[KEY_DIGEST_HOUR] = hour.coerceIn(0, 23)
            it[KEY_DIGEST_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setNotifyWhenEmpty(enabled: Boolean) {
        context.dataStore.edit { it[KEY_NOTIFY_EMPTY] = enabled }
    }

    suspend fun setRetentionDays(days: Int) {
        context.dataStore.edit { it[KEY_RETENTION_DAYS] = days.coerceIn(1, 90) }
    }

    suspend fun setTrackWhatsAppBusiness(enabled: Boolean) {
        context.dataStore.edit { it[KEY_TRACK_BUSINESS] = enabled }
    }

    suspend fun setTrackAllChats(enabled: Boolean) {
        context.dataStore.edit { it[KEY_TRACK_ALL_CHATS] = enabled }
    }

    suspend fun setWebCaptureEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_WEB_CAPTURE_ENABLED] = enabled }
    }

    suspend fun setBrowserEnabled(packageName: String, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_ENABLED_BROWSERS]?.let {
                runCatching { json.decodeFromString<List<String>>(it).toMutableSet() }
                    .getOrDefault(mutableSetOf("com.android.chrome"))
            } ?: mutableSetOf("com.android.chrome")
            if (enabled) current.add(packageName) else current.remove(packageName)
            prefs[KEY_ENABLED_BROWSERS] = json.encodeToString(current.toList())
        }
    }

    suspend fun recordWebCapture(timestampMillis: Long) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LAST_WEB_CAPTURE_AT] = timestampMillis
            prefs[KEY_WEB_CAPTURE_COUNT] = (prefs[KEY_WEB_CAPTURE_COUNT] ?: 0) + 1
        }
    }

    suspend fun setImageOcrEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_IMAGE_OCR_ENABLED] = enabled }
    }

    suspend fun setWhatsAppImagesTreeUri(uriString: String) {
        context.dataStore.edit { it[KEY_WHATSAPP_IMAGES_TREE_URI] = uriString }
    }

    suspend fun recordPendingPhotoEvent(event: PhotoNotificationEvent) {
        val cutoff = System.currentTimeMillis() - PHOTO_EVENT_TTL_MS
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_PENDING_PHOTO_EVENTS]?.let {
                runCatching { json.decodeFromString<List<PhotoNotificationEvent>>(it) }.getOrDefault(emptyList())
            }.orEmpty()
            val updated = (current + event)
                .filter { it.timestampMillis >= cutoff }
                .takeLast(MAX_PENDING_PHOTO_EVENTS)
            prefs[KEY_PENDING_PHOTO_EVENTS] = json.encodeToString(updated)
        }
    }

    suspend fun pruneOldPhotoEvents() {
        val cutoff = System.currentTimeMillis() - PHOTO_EVENT_TTL_MS
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_PENDING_PHOTO_EVENTS]?.let {
                runCatching { json.decodeFromString<List<PhotoNotificationEvent>>(it) }.getOrDefault(emptyList())
            }.orEmpty()
            val pruned = current.filter { it.timestampMillis >= cutoff }
            prefs[KEY_PENDING_PHOTO_EVENTS] = json.encodeToString(pruned)
        }
    }

    suspend fun markImagesProcessed(uris: List<String>) {
        if (uris.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_PROCESSED_IMAGE_URIS]?.let {
                runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList())
            }.orEmpty()
            val updated = (current + uris).distinct().takeLast(MAX_PROCESSED_IMAGE_URIS)
            prefs[KEY_PROCESSED_IMAGE_URIS] = json.encodeToString(updated)
        }
    }

    suspend fun setOnboardingCompleted(done: Boolean) {
        context.dataStore.edit { it[KEY_ONBOARDING_DONE] = done }
    }

    suspend fun setLastOcrStatus(status: String) {
        context.dataStore.edit { it[KEY_LAST_OCR_STATUS] = status }
    }

    suspend fun recordRunStatus(status: String, error: String = "") {
        context.dataStore.edit {
            it[KEY_LAST_RUN_STATUS] = status
            it[KEY_LAST_RUN_ERROR] = error
            it[KEY_LAST_RUN_AT] = System.currentTimeMillis()
        }
    }
}
