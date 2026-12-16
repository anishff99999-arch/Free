package com.example.domain

enum class AiProvider(val id: String, val displayName: String, val defaultModel: String) {
    GEMINI("gemini", "Gemini (Firebase AI)", "gemini-4-hydrogen"),
    OPENAI("openai", "OpenAI", "gpt-4o-mini"),
    CLAUDE("claude", "Claude (Anthropic)", "claude-sonnet-4-20250514"),
    PROXY("proxy", "Backend Proxy", "default");

    companion object {
        fun fromId(id: String): AiProvider = entries.firstOrNull { it.id == id } ?: GEMINI
    }
}

enum class LanguageMode(val id: String, val displayName: String, val localeTag: String) {
    AUTO("auto", "Auto (Hindi + English)", "hi-IN"),
    ENGLISH("en", "English", "en-IN"),
    HINDI("hi", "हिन्दी (Hindi)", "hi-IN");

    companion object {
        fun fromId(id: String): LanguageMode = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class ThemeMode(val id: String, val displayName: String) {
    SYSTEM("system", "System Default"),
    DARK("dark", "Cosmic Dark"),
    LIGHT("light", "Aurora Light");

    companion object {
        fun fromId(id: String): ThemeMode = entries.firstOrNull { it.id == id } ?: DARK
    }
}

enum class OrbState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    SUCCESS,
    ERROR
}

enum class OrbSize(val id: String, val label: String, val dpValue: Int) {
    SMALL("small", "Small (56dp)", 56),
    MEDIUM("medium", "Medium (72dp)", 72),
    LARGE("large", "Large (88dp)", 88);

    companion object {
        fun fromId(id: String): OrbSize = entries.firstOrNull { it.id == id } ?: MEDIUM
    }
}

enum class ChatRole(val value: String) {
    USER("user"),
    ASSISTANT("assistant"),
    SYSTEM("system");

    companion object {
        fun fromValue(value: String): ChatRole = entries.firstOrNull { it.value == value } ?: USER
    }
}

enum class MemoryCategory(val id: String, val label: String) {
    PREFERENCE("preference", "Preference"),
    FACT("fact", "Personal Fact"),
    PROJECT("project", "Project"),
    INSTRUCTION("instruction", "Instruction");

    companion object {
        fun fromId(id: String): MemoryCategory = entries.firstOrNull { it.id == id } ?: FACT
    }
}

data class WebSource(
    val title: String,
    val url: String,
    val snippet: String = ""
)

data class ChatSession(
    val id: String,
    val title: String,
    val provider: String,
    val lastMessagePreview: String,
    val messageCount: Int,
    val pinned: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

data class ChatMessage(
    val id: String,
    val sessionId: String,
    val role: ChatRole,
    val content: String,
    val provider: String,
    val imageUri: String? = null,
    val sources: List<WebSource> = emptyList(),
    val createdAtMillis: Long,
    val isError: Boolean = false
)

data class SmartMemory(
    val id: String,
    val category: MemoryCategory,
    val content: String,
    val approved: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

data class AppSettings(
    val aiProvider: AiProvider = AiProvider.GEMINI,
    val geminiModel: String = "gemini-4-hydrogen",
    val openAiModel: String = "gpt-4o-mini",
    val claudeModel: String = "claude-sonnet-4-20250514",
    val geminiCustomApiKey: String = "",
    val openAiApiKey: String = "",
    val claudeApiKey: String = "",
    val searchApiKey: String = "",
    val proxyBaseUrl: String = "",
    val proxyAuthToken: String = "",
    val languageMode: LanguageMode = LanguageMode.AUTO,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val speechSpeed: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val preferredVoiceName: String = "",
    val autoSpeakReplies: Boolean = false,
    val floatingOrbEnabled: Boolean = false,
    val showOrbOnMinimize: Boolean = false,
    val orbSize: OrbSize = OrbSize.MEDIUM,
    val orbAnimationsEnabled: Boolean = true,
    val orbPosX: Int = 40,
    val orbPosY: Int = 280,
    val backgroundServiceEnabled: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val memoryAutoSuggest: Boolean = true,
    val cloudSyncEnabled: Boolean = false,
    val webSearchAuto: Boolean = false
)

sealed interface PendingActionConfirmation {
    data class CallNumber(val displayName: String, val phoneNumber: String) : PendingActionConfirmation
    data class PrepareSms(val displayName: String, val phoneNumber: String, val body: String) : PendingActionConfirmation
}
