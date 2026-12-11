package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.studioDataStore by preferencesDataStore(name = "toon_ai_studio_prefs")

data class StudioPrefsSnapshot(
    val isLoaded: Boolean = false,
    val currentUserId: String? = null,
    val dailyFreeLimit: Int = 10,
    val usedTodayCount: Int = 0,
    val lastQuotaDate: String = "",
    val offlineCacheEnabled: Boolean = true,
    val autoEnhancePrompts: Boolean = true,
    val preferredAspectRatio: String = "16:9",
    val preferredModelId: String = "",
    val preferredLanguage: String = "ENGLISH",
    val preferredDurationSeconds: Int = 30,
    val preferredVisualStyle: String = "PIXAR_INSPIRED",
    val preferredVoiceGender: String = "FEMALE",
    val preferredVoicePreset: String = "CHARACTER_DIALOGUE",
    val preferredMusicCategory: String = "CINEMATIC",
    val preferredLipSync: Boolean = true,
    val musicEndpointUrl: String = "",
    val sfxEndpointUrl: String = "",
    val asrEndpointUrl: String = "",
    val renderEndpointUrl: String = "",
)

class StudioPreferences(private val context: Context) {
    private object Keys {
        val CURRENT_USER_ID = stringPreferencesKey("current_user_id")
        val DAILY_FREE_LIMIT = intPreferencesKey("daily_free_limit")
        val USED_TODAY_COUNT = intPreferencesKey("used_today_count")
        val LAST_QUOTA_DATE = stringPreferencesKey("last_quota_date")
        val OFFLINE_CACHE_ENABLED = booleanPreferencesKey("offline_cache_enabled")
        val AUTO_ENHANCE_PROMPTS = booleanPreferencesKey("auto_enhance_prompts")
        val PREFERRED_ASPECT_RATIO = stringPreferencesKey("preferred_aspect_ratio")
        val PREFERRED_MODEL_ID = stringPreferencesKey("preferred_model_id")
        val PREFERRED_LANGUAGE = stringPreferencesKey("preferred_language")
        val PREFERRED_DURATION_SECONDS = intPreferencesKey("preferred_duration_seconds")
        val PREFERRED_VISUAL_STYLE = stringPreferencesKey("preferred_visual_style")
        val PREFERRED_VOICE_GENDER = stringPreferencesKey("preferred_voice_gender")
        val PREFERRED_VOICE_PRESET = stringPreferencesKey("preferred_voice_preset")
        val PREFERRED_MUSIC_CATEGORY = stringPreferencesKey("preferred_music_category")
        val PREFERRED_LIP_SYNC = booleanPreferencesKey("preferred_lip_sync")
        val MUSIC_ENDPOINT_URL = stringPreferencesKey("music_endpoint_url")
        val SFX_ENDPOINT_URL = stringPreferencesKey("sfx_endpoint_url")
        val ASR_ENDPOINT_URL = stringPreferencesKey("asr_endpoint_url")
        val RENDER_ENDPOINT_URL = stringPreferencesKey("render_endpoint_url")
    }

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    val preferencesFlow: Flow<StudioPrefsSnapshot> = context.studioDataStore.data.map { prefs ->
        val today = todayKey()
        val storedDate = prefs[Keys.LAST_QUOTA_DATE] ?: today
        val used = if (storedDate == today) (prefs[Keys.USED_TODAY_COUNT] ?: 0) else 0
        StudioPrefsSnapshot(
            isLoaded = true,
            currentUserId = prefs[Keys.CURRENT_USER_ID],
            dailyFreeLimit = (prefs[Keys.DAILY_FREE_LIMIT] ?: 10).coerceIn(1, 200),
            usedTodayCount = used,
            lastQuotaDate = today,
            offlineCacheEnabled = prefs[Keys.OFFLINE_CACHE_ENABLED] ?: true,
            autoEnhancePrompts = prefs[Keys.AUTO_ENHANCE_PROMPTS] ?: true,
            preferredAspectRatio = prefs[Keys.PREFERRED_ASPECT_RATIO] ?: "16:9",
            preferredModelId = prefs[Keys.PREFERRED_MODEL_ID] ?: "",
            preferredLanguage = prefs[Keys.PREFERRED_LANGUAGE] ?: "ENGLISH",
            preferredDurationSeconds = prefs[Keys.PREFERRED_DURATION_SECONDS] ?: 30,
            preferredVisualStyle = prefs[Keys.PREFERRED_VISUAL_STYLE] ?: "PIXAR_INSPIRED",
            preferredVoiceGender = prefs[Keys.PREFERRED_VOICE_GENDER] ?: "FEMALE",
            preferredVoicePreset = prefs[Keys.PREFERRED_VOICE_PRESET] ?: "CHARACTER_DIALOGUE",
            preferredMusicCategory = prefs[Keys.PREFERRED_MUSIC_CATEGORY] ?: "CINEMATIC",
            preferredLipSync = prefs[Keys.PREFERRED_LIP_SYNC] ?: true,
            musicEndpointUrl = prefs[Keys.MUSIC_ENDPOINT_URL] ?: "",
            sfxEndpointUrl = prefs[Keys.SFX_ENDPOINT_URL] ?: "",
            asrEndpointUrl = prefs[Keys.ASR_ENDPOINT_URL] ?: "",
            renderEndpointUrl = prefs[Keys.RENDER_ENDPOINT_URL] ?: "",
        )
    }

    suspend fun setCurrentUserId(uid: String?) {
        context.studioDataStore.edit { prefs ->
            if (uid == null) prefs.remove(Keys.CURRENT_USER_ID)
            else prefs[Keys.CURRENT_USER_ID] = uid
        }
    }

    suspend fun incrementDailyUsage(): Boolean {
        var allowed = false
        val today = todayKey()
        context.studioDataStore.edit { prefs ->
            val limit = (prefs[Keys.DAILY_FREE_LIMIT] ?: 10).coerceIn(1, 200)
            val storedDate = prefs[Keys.LAST_QUOTA_DATE] ?: ""
            val currentUsed = if (storedDate == today) (prefs[Keys.USED_TODAY_COUNT] ?: 0) else 0
            if (currentUsed < limit) {
                prefs[Keys.LAST_QUOTA_DATE] = today
                prefs[Keys.USED_TODAY_COUNT] = currentUsed + 1
                allowed = true
            }
        }
        return allowed
    }

    suspend fun setDailyFreeLimit(limit: Int) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.DAILY_FREE_LIMIT] = limit.coerceIn(1, 200)
        }
    }

    suspend fun resetDailyUsage() {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.LAST_QUOTA_DATE] = todayKey()
            prefs[Keys.USED_TODAY_COUNT] = 0
        }
    }

    suspend fun updateSettings(
        offlineCacheEnabled: Boolean? = null,
        autoEnhancePrompts: Boolean? = null,
        preferredAspectRatio: String? = null,
    ) {
        context.studioDataStore.edit { prefs ->
            offlineCacheEnabled?.let { prefs[Keys.OFFLINE_CACHE_ENABLED] = it }
            autoEnhancePrompts?.let { prefs[Keys.AUTO_ENHANCE_PROMPTS] = it }
            preferredAspectRatio?.let { prefs[Keys.PREFERRED_ASPECT_RATIO] = it }
        }
    }

    suspend fun updateGenerationPreferences(
        modelId: String? = null,
        language: String? = null,
        aspectRatioCode: String? = null,
        durationSeconds: Int? = null,
        visualStyle: String? = null,
        voiceGender: String? = null,
        voicePreset: String? = null,
        musicCategory: String? = null,
        lipSync: Boolean? = null,
    ) {
        context.studioDataStore.edit { prefs ->
            modelId?.let { prefs[Keys.PREFERRED_MODEL_ID] = it }
            language?.let { prefs[Keys.PREFERRED_LANGUAGE] = it }
            aspectRatioCode?.let { prefs[Keys.PREFERRED_ASPECT_RATIO] = it }
            durationSeconds?.let { prefs[Keys.PREFERRED_DURATION_SECONDS] = it }
            visualStyle?.let { prefs[Keys.PREFERRED_VISUAL_STYLE] = it }
            voiceGender?.let { prefs[Keys.PREFERRED_VOICE_GENDER] = it }
            voicePreset?.let { prefs[Keys.PREFERRED_VOICE_PRESET] = it }
            musicCategory?.let { prefs[Keys.PREFERRED_MUSIC_CATEGORY] = it }
            lipSync?.let { prefs[Keys.PREFERRED_LIP_SYNC] = it }
        }
    }

    suspend fun updateProductionEndpoints(
        musicEndpointUrl: String,
        sfxEndpointUrl: String,
        asrEndpointUrl: String,
        renderEndpointUrl: String,
    ) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.MUSIC_ENDPOINT_URL] = musicEndpointUrl.trim()
            prefs[Keys.SFX_ENDPOINT_URL] = sfxEndpointUrl.trim()
            prefs[Keys.ASR_ENDPOINT_URL] = asrEndpointUrl.trim()
            prefs[Keys.RENDER_ENDPOINT_URL] = renderEndpointUrl.trim()
        }
    }
}
