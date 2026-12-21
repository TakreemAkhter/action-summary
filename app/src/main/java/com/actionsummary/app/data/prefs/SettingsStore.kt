package com.actionsummary.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "action_summary_settings")

data class AppSettings(
    val apiKey: String = "",
    val modelName: String = SettingsStore.DEFAULT_MODEL,
    val promptCriteria: String = SettingsStore.DEFAULT_CRITERIA,
    val digestHour: Int = 6,
    val digestMinute: Int = 0,
    val notifyWhenEmpty: Boolean = false,
    val retentionDays: Int = 7,
    val onboardingCompleted: Boolean = false,
    val trackWhatsAppBusiness: Boolean = true,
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

        private val KEY_API_KEY_ENC = stringPreferencesKey("api_key_enc")
        private val KEY_MODEL_NAME = stringPreferencesKey("model_name")
        private val KEY_PROMPT_CRITERIA = stringPreferencesKey("prompt_criteria")
        private val KEY_DIGEST_HOUR = intPreferencesKey("digest_hour")
        private val KEY_DIGEST_MINUTE = intPreferencesKey("digest_minute")
        private val KEY_NOTIFY_EMPTY = booleanPreferencesKey("notify_empty")
        private val KEY_RETENTION_DAYS = intPreferencesKey("retention_days")
        private val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        private val KEY_TRACK_BUSINESS = booleanPreferencesKey("track_whatsapp_business")
        private val KEY_LAST_RUN_STATUS = stringPreferencesKey("last_run_status")
        private val KEY_LAST_RUN_ERROR = stringPreferencesKey("last_run_error")
        private val KEY_LAST_RUN_AT = longPreferencesKey("last_run_at")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            apiKey = KeystoreCrypto.decrypt(prefs[KEY_API_KEY_ENC].orEmpty()),
            modelName = prefs[KEY_MODEL_NAME]?.takeIf { it.isNotBlank() } ?: DEFAULT_MODEL,
            promptCriteria = prefs[KEY_PROMPT_CRITERIA]?.takeIf { it.isNotBlank() } ?: DEFAULT_CRITERIA,
            digestHour = prefs[KEY_DIGEST_HOUR] ?: 6,
            digestMinute = prefs[KEY_DIGEST_MINUTE] ?: 0,
            notifyWhenEmpty = prefs[KEY_NOTIFY_EMPTY] ?: false,
            retentionDays = prefs[KEY_RETENTION_DAYS] ?: 7,
            onboardingCompleted = prefs[KEY_ONBOARDING_DONE] ?: false,
            trackWhatsAppBusiness = prefs[KEY_TRACK_BUSINESS] ?: true,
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

    suspend fun setOnboardingCompleted(done: Boolean) {
        context.dataStore.edit { it[KEY_ONBOARDING_DONE] = done }
    }

    suspend fun recordRunStatus(status: String, error: String = "") {
        context.dataStore.edit {
            it[KEY_LAST_RUN_STATUS] = status
            it[KEY_LAST_RUN_ERROR] = error
            it[KEY_LAST_RUN_AT] = System.currentTimeMillis()
        }
    }
}
