package com.example.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.AiProvider
import com.example.domain.AppSettings
import com.example.domain.LanguageMode
import com.example.domain.OrbSize
import com.example.domain.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.novaSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nova_flow_settings"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val OPENAI_MODEL = stringPreferencesKey("openai_model")
        val CLAUDE_MODEL = stringPreferencesKey("claude_model")
        val GEMINI_CUSTOM_KEY = stringPreferencesKey("gemini_custom_api_key")
        val OPENAI_KEY = stringPreferencesKey("openai_api_key")
        val CLAUDE_KEY = stringPreferencesKey("claude_api_key")
        val SEARCH_KEY = stringPreferencesKey("search_api_key")
        val PROXY_URL = stringPreferencesKey("proxy_base_url")
        val PROXY_TOKEN = stringPreferencesKey("proxy_auth_token")
        val LANGUAGE_MODE = stringPreferencesKey("language_mode")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SPEECH_SPEED = floatPreferencesKey("speech_speed")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val PREFERRED_VOICE = stringPreferencesKey("preferred_voice")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak_replies")
        val FLOATING_ORB_ENABLED = booleanPreferencesKey("floating_orb_enabled")
        val SHOW_ORB_ON_MINIMIZE = booleanPreferencesKey("show_orb_on_minimize")
        val ORB_SIZE = stringPreferencesKey("orb_size")
        val ORB_ANIMATIONS = booleanPreferencesKey("orb_animations_enabled")
        val ORB_POS_X = intPreferencesKey("orb_pos_x")
        val ORB_POS_Y = intPreferencesKey("orb_pos_y")
        val BG_SERVICE_ENABLED = booleanPreferencesKey("background_service_enabled")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val MEMORY_AUTO_SUGGEST = booleanPreferencesKey("memory_auto_suggest")
        val CLOUD_SYNC_ENABLED = booleanPreferencesKey("cloud_sync_enabled")
        val WEB_SEARCH_AUTO = booleanPreferencesKey("web_search_auto")
    }

    val settingsFlow: Flow<AppSettings> = context.novaSettingsDataStore.data.map { prefs ->
        AppSettings(
            aiProvider = AiProvider.fromId(prefs[Keys.AI_PROVIDER] ?: AiProvider.GEMINI.id),
            geminiModel = prefs[Keys.GEMINI_MODEL] ?: "gemini-4-hydrogen",
            openAiModel = prefs[Keys.OPENAI_MODEL] ?: "gpt-4o-mini",
            claudeModel = prefs[Keys.CLAUDE_MODEL] ?: "claude-sonnet-4-20250514",
            geminiCustomApiKey = prefs[Keys.GEMINI_CUSTOM_KEY] ?: "",
            openAiApiKey = prefs[Keys.OPENAI_KEY] ?: "",
            claudeApiKey = prefs[Keys.CLAUDE_KEY] ?: "",
            searchApiKey = prefs[Keys.SEARCH_KEY] ?: "",
            proxyBaseUrl = prefs[Keys.PROXY_URL] ?: "",
            proxyAuthToken = prefs[Keys.PROXY_TOKEN] ?: "",
            languageMode = LanguageMode.fromId(prefs[Keys.LANGUAGE_MODE] ?: LanguageMode.AUTO.id),
            themeMode = ThemeMode.fromId(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.id),
            speechSpeed = (prefs[Keys.SPEECH_SPEED] ?: 1.0f).coerceIn(0.6f, 1.8f),
            speechPitch = (prefs[Keys.SPEECH_PITCH] ?: 1.0f).coerceIn(0.7f, 1.4f),
            preferredVoiceName = prefs[Keys.PREFERRED_VOICE] ?: "",
            autoSpeakReplies = prefs[Keys.AUTO_SPEAK] ?: false,
            floatingOrbEnabled = prefs[Keys.FLOATING_ORB_ENABLED] ?: false,
            showOrbOnMinimize = prefs[Keys.SHOW_ORB_ON_MINIMIZE] ?: false,
            orbSize = OrbSize.fromId(prefs[Keys.ORB_SIZE] ?: OrbSize.MEDIUM.id),
            orbAnimationsEnabled = prefs[Keys.ORB_ANIMATIONS] ?: true,
            orbPosX = prefs[Keys.ORB_POS_X] ?: 40,
            orbPosY = prefs[Keys.ORB_POS_Y] ?: 280,
            backgroundServiceEnabled = prefs[Keys.BG_SERVICE_ENABLED] ?: false,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            memoryAutoSuggest = prefs[Keys.MEMORY_AUTO_SUGGEST] ?: true,
            cloudSyncEnabled = prefs[Keys.CLOUD_SYNC_ENABLED] ?: false,
            webSearchAuto = prefs[Keys.WEB_SEARCH_AUTO] ?: false
        )
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.novaSettingsDataStore.edit { prefs ->
            val current = AppSettings(
                aiProvider = AiProvider.fromId(prefs[Keys.AI_PROVIDER] ?: AiProvider.GEMINI.id),
                geminiModel = prefs[Keys.GEMINI_MODEL] ?: "gemini-4-hydrogen",
                openAiModel = prefs[Keys.OPENAI_MODEL] ?: "gpt-4o-mini",
                claudeModel = prefs[Keys.CLAUDE_MODEL] ?: "claude-sonnet-4-20250514",
                geminiCustomApiKey = prefs[Keys.GEMINI_CUSTOM_KEY] ?: "",
                openAiApiKey = prefs[Keys.OPENAI_KEY] ?: "",
                claudeApiKey = prefs[Keys.CLAUDE_KEY] ?: "",
                searchApiKey = prefs[Keys.SEARCH_KEY] ?: "",
                proxyBaseUrl = prefs[Keys.PROXY_URL] ?: "",
                proxyAuthToken = prefs[Keys.PROXY_TOKEN] ?: "",
                languageMode = LanguageMode.fromId(prefs[Keys.LANGUAGE_MODE] ?: LanguageMode.AUTO.id),
                themeMode = ThemeMode.fromId(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.id),
                speechSpeed = prefs[Keys.SPEECH_SPEED] ?: 1.0f,
                speechPitch = prefs[Keys.SPEECH_PITCH] ?: 1.0f,
                preferredVoiceName = prefs[Keys.PREFERRED_VOICE] ?: "",
                autoSpeakReplies = prefs[Keys.AUTO_SPEAK] ?: false,
                floatingOrbEnabled = prefs[Keys.FLOATING_ORB_ENABLED] ?: false,
                showOrbOnMinimize = prefs[Keys.SHOW_ORB_ON_MINIMIZE] ?: false,
                orbSize = OrbSize.fromId(prefs[Keys.ORB_SIZE] ?: OrbSize.MEDIUM.id),
                orbAnimationsEnabled = prefs[Keys.ORB_ANIMATIONS] ?: true,
                orbPosX = prefs[Keys.ORB_POS_X] ?: 40,
                orbPosY = prefs[Keys.ORB_POS_Y] ?: 280,
                backgroundServiceEnabled = prefs[Keys.BG_SERVICE_ENABLED] ?: false,
                notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
                memoryAutoSuggest = prefs[Keys.MEMORY_AUTO_SUGGEST] ?: true,
                cloudSyncEnabled = prefs[Keys.CLOUD_SYNC_ENABLED] ?: false,
                webSearchAuto = prefs[Keys.WEB_SEARCH_AUTO] ?: false
            )
            val updated = transform(current)
            prefs[Keys.AI_PROVIDER] = updated.aiProvider.id
            prefs[Keys.GEMINI_MODEL] = updated.geminiModel
            prefs[Keys.OPENAI_MODEL] = updated.openAiModel
            prefs[Keys.CLAUDE_MODEL] = updated.claudeModel
            prefs[Keys.GEMINI_CUSTOM_KEY] = updated.geminiCustomApiKey
            prefs[Keys.OPENAI_KEY] = updated.openAiApiKey
            prefs[Keys.CLAUDE_KEY] = updated.claudeApiKey
            prefs[Keys.SEARCH_KEY] = updated.searchApiKey
            prefs[Keys.PROXY_URL] = updated.proxyBaseUrl
            prefs[Keys.PROXY_TOKEN] = updated.proxyAuthToken
            prefs[Keys.LANGUAGE_MODE] = updated.languageMode.id
            prefs[Keys.THEME_MODE] = updated.themeMode.id
            prefs[Keys.SPEECH_SPEED] = updated.speechSpeed
            prefs[Keys.SPEECH_PITCH] = updated.speechPitch
            prefs[Keys.PREFERRED_VOICE] = updated.preferredVoiceName
            prefs[Keys.AUTO_SPEAK] = updated.autoSpeakReplies
            prefs[Keys.FLOATING_ORB_ENABLED] = updated.floatingOrbEnabled
            prefs[Keys.SHOW_ORB_ON_MINIMIZE] = updated.showOrbOnMinimize
            prefs[Keys.ORB_SIZE] = updated.orbSize.id
            prefs[Keys.ORB_ANIMATIONS] = updated.orbAnimationsEnabled
            prefs[Keys.ORB_POS_X] = updated.orbPosX
            prefs[Keys.ORB_POS_Y] = updated.orbPosY
            prefs[Keys.BG_SERVICE_ENABLED] = updated.backgroundServiceEnabled
            prefs[Keys.NOTIFICATIONS_ENABLED] = updated.notificationsEnabled
            prefs[Keys.MEMORY_AUTO_SUGGEST] = updated.memoryAutoSuggest
            prefs[Keys.CLOUD_SYNC_ENABLED] = updated.cloudSyncEnabled
            prefs[Keys.WEB_SEARCH_AUTO] = updated.webSearchAuto
        }
    }

    suspend fun saveOrbPosition(x: Int, y: Int) {
        context.novaSettingsDataStore.edit { prefs ->
            prefs[Keys.ORB_POS_X] = x
            prefs[Keys.ORB_POS_Y] = y
        }
    }
}
