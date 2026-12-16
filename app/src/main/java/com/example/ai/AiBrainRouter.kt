package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.core.NetworkMonitor
import com.example.domain.AiProvider
import com.example.domain.AppSettings
import com.example.domain.ChatMessage
import com.example.domain.ChatRole
import com.example.domain.LanguageMode
import com.example.domain.SmartMemory
import com.example.network.WebSearchResponse
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

private const val TAG = "AiBrainRouter"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

sealed interface AiStreamEvent {
    data class Chunk(val fullTextSoFar: String) : AiStreamEvent
    data class Completed(val finalText: String, val providerLabel: String) : AiStreamEvent
    data class Failed(val errorMessage: String) : AiStreamEvent
}

class AiBrainRouter(
    private val networkMonitor: NetworkMonitor,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    private fun buildSystemPrompt(
        languageMode: LanguageMode,
        memories: List<SmartMemory>,
        webSearch: WebSearchResponse?,
        codingMode: Boolean
    ): String {
        val sb = StringBuilder()
        sb.appendLine("You are NOVA FLOW AI, a helpful, concise, accurate personal AI assistant running on Android 16.")
        when (languageMode) {
            LanguageMode.HINDI -> sb.appendLine("Respond naturally in clear Hindi (Devanagari script or easy conversational Hindi). Keep technical code/identifiers in English.")
            LanguageMode.ENGLISH -> sb.appendLine("Respond in clear, natural English.")
            LanguageMode.AUTO -> sb.appendLine("Detect the user's language automatically. Respond in natural Hindi, Hinglish, or English matching how the user speaks or writes.")
        }
        if (codingMode) {
            sb.appendLine("Coding Assistant Mode is active: provide clean, complete, production-ready code for Kotlin, Jetpack Compose, Java, Python, HTML/CSS/JS, or Termux commands with clear step-by-step explanations and error analysis.")
        }
        val approvedMemories = memories.filter { it.approved }
        if (approvedMemories.isNotEmpty()) {
            sb.appendLine("\nUser-approved Smart Memory context:")
            approvedMemories.take(15).forEach { mem ->
                sb.appendLine("- [${mem.category.label}] ${mem.content}")
            }
        }
        if (webSearch != null && webSearch.summary.isNotBlank()) {
            sb.appendLine("\nLive Web Search Results (cite relevant sources inline or at the end):")
            sb.appendLine(webSearch.summary)
        }
        return sb.toString().trim()
    }

    fun streamResponse(
        userPrompt: String,
        history: List<ChatMessage>,
        settings: AppSettings,
        memories: List<SmartMemory>,
        attachedBitmap: Bitmap?,
        webSearch: WebSearchResponse?,
        codingMode: Boolean
    ): Flow<AiStreamEvent> = flow {
        if (!networkMonitor.checkCurrentConnectivity()) {
            emit(AiStreamEvent.Failed("No internet connection. Please check Wi-Fi or mobile data and try again."))
            return@flow
        }

        val systemInstructionText = buildSystemPrompt(
            languageMode = settings.languageMode,
            memories = memories,
            webSearch = webSearch,
            codingMode = codingMode
        )

        when (settings.aiProvider) {
            AiProvider.GEMINI -> {
                if (settings.geminiCustomApiKey.isNotBlank()) {
                    callGeminiWithUserKey(
                        apiKey = settings.geminiCustomApiKey.trim(),
                        model = settings.geminiModel.ifBlank { "gemini-2.5-flash" },
                        systemPrompt = systemInstructionText,
                        history = history,
                        userPrompt = userPrompt,
                        emitEvent = { emit(it) }
                    )
                } else {
                    streamWithGeminiFirebaseAi(
                        userPrompt = userPrompt,
                        history = history,
                        preferredModel = settings.geminiModel,
                        systemInstructionText = systemInstructionText,
                        attachedBitmap = attachedBitmap,
                        emitEvent = { emit(it) }
                    )
                }
            }
            AiProvider.OPENAI -> {
                if (settings.openAiApiKey.isBlank()) {
                    emit(AiStreamEvent.Failed("OpenAI API key is not configured. Open Settings -> AI Brain & API Keys to add your OpenAI key, or switch to Gemini (no key needed)."))
                    return@flow
                }
                streamOpenAi(
                    apiKey = settings.openAiApiKey.trim(),
                    model = settings.openAiModel.ifBlank { "gpt-4o-mini" },
                    systemPrompt = systemInstructionText,
                    history = history,
                    userPrompt = userPrompt,
                    emitEvent = { emit(it) }
                )
            }
            AiProvider.CLAUDE -> {
                if (settings.claudeApiKey.isBlank()) {
                    emit(AiStreamEvent.Failed("Claude API key is not configured. Open Settings -> AI Brain & API Keys to add your Anthropic key, or switch to Gemini (no key needed)."))
                    return@flow
                }
                callClaudeMessages(
                    apiKey = settings.claudeApiKey.trim(),
                    model = settings.claudeModel.ifBlank { "claude-sonnet-4-20250514" },
                    systemPrompt = systemInstructionText,
                    history = history,
                    userPrompt = userPrompt,
                    emitEvent = { emit(it) }
                )
            }
            AiProvider.PROXY -> {
                if (settings.proxyBaseUrl.isBlank()) {
                    emit(AiStreamEvent.Failed("Backend Proxy URL is empty. Configure your secure proxy endpoint in Settings -> AI Brain & API Keys."))
                    return@flow
                }
                callBackendProxy(
                    proxyUrl = settings.proxyBaseUrl.trim(),
                    authToken = settings.proxyAuthToken.trim(),
                    systemPrompt = systemInstructionText,
                    history = history,
                    userPrompt = userPrompt,
                    emitEvent = { emit(it) }
                )
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun createGeminiModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstructionText: String
    ): GenerativeModel {
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content { text(systemInstructionText) }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun streamWithGeminiFirebaseAi(
        userPrompt: String,
        history: List<ChatMessage>,
        preferredModel: String,
        systemInstructionText: String,
        attachedBitmap: Bitmap?,
        emitEvent: suspend (AiStreamEvent) -> Unit
    ) {
        val primaryName = when (preferredModel) {
            "gemini-3.8-flash", "gemini-4-argon", "gemini-3.5-flash-lite", "gemini-4-hydrogen" -> preferredModel
            else -> "gemini-4-hydrogen"
        }
        val primaryLevel = if (primaryName == "gemini-3.5-flash-lite") {
            ThinkingLevel.MINIMAL
        } else {
            ThinkingLevel.LOW
        }

        val primaryModel by lazy {
            createGeminiModel(primaryName, primaryLevel, systemInstructionText)
        }
        val fallbackModel by lazy {
            createGeminiModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, systemInstructionText)
        }

        val geminiHistory: List<Content> = history
            .filter { !it.isError && it.content.isNotBlank() && it.role != ChatRole.SYSTEM }
            .takeLast(14)
            .map { msg ->
                val roleStr = if (msg.role == ChatRole.USER) "user" else "model"
                content(roleStr) { text(msg.content) }
            }

        suspend fun runModelStream(model: GenerativeModel, label: String): String {
            val buffer = StringBuilder()
            val flow = if (attachedBitmap != null) {
                val promptContent = content("user") {
                    image(attachedBitmap)
                    text(userPrompt)
                }
                model.generateContentStream(promptContent)
            } else {
                val chat = model.startChat(history = geminiHistory)
                chat.sendMessageStream(userPrompt)
            }
            flow.collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    emitEvent(AiStreamEvent.Chunk(buffer.toString()))
                }
            }
            return buffer.toString().trim()
        }

        try {
            var usedLabel = primaryName
            val finalText = try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    runModelStream(primaryModel, primaryName)
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model $primaryName timed out; falling back to gemini-3.5-flash-lite", e)
                usedLabel = "gemini-3.5-flash-lite"
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    runModelStream(fallbackModel, usedLabel)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                Log.w(TAG, "Primary model $primaryName transient failure; falling back to gemini-3.5-flash-lite", e)
                usedLabel = "gemini-3.5-flash-lite"
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    runModelStream(fallbackModel, usedLabel)
                }
            }

            if (finalText.isBlank()) {
                emitEvent(AiStreamEvent.Failed("Model returned an empty response. Please try rephrasing."))
            } else {
                emitEvent(AiStreamEvent.Completed(finalText, usedLabel))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini streaming timed out after fallback", e)
            emitEvent(AiStreamEvent.Failed("Response timed out. Check your internet speed and try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini Firebase AI generation failed", e)
            val msg = e.localizedMessage.orEmpty()
            val friendly = if (e is IllegalStateException && ("FirebaseApp" in msg || "not initialized" in msg)) {
                "Built-in Firebase Gemini is unavailable in this build (missing google-services.json). Please enter a Gemini, OpenAI, or Claude API key in Settings -> AI Brain & API Keys."
            } else {
                msg.ifBlank { "Gemini AI request failed." }
            }
            emitEvent(AiStreamEvent.Failed(friendly))
        }
    }

    private suspend fun streamOpenAi(
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        userPrompt: String,
        emitEvent: suspend (AiStreamEvent) -> Unit
    ) {
        try {
            val messagesArray = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                history.filter { !it.isError && it.content.isNotBlank() }.takeLast(12).forEach { msg ->
                    val role = if (msg.role == ChatRole.USER) "user" else "assistant"
                    put(JSONObject().put("role", role).put("content", msg.content))
                }
                put(JSONObject().put("role", "user").put("content", userPrompt))
            }
            val bodyJson = JSONObject().apply {
                put("model", model)
                put("stream", true)
                put("messages", messagesArray)
            }.toString()

            val request = Request.Builder()
                .url("https://api.openai.com/v1/chat/completions")
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .post(bodyJson.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val err = response.body?.string()?.take(240).orEmpty()
                    emitEvent(AiStreamEvent.Failed("OpenAI API error (HTTP ${response.code}): $err"))
                    return
                }
                val stream = response.body?.byteStream()
                if (stream == null) {
                    emitEvent(AiStreamEvent.Failed("Empty response stream from OpenAI."))
                    return
                }
                val accumulated = StringBuilder()
                BufferedReader(InputStreamReader(stream)).use { reader ->
                    var line: String? = reader.readLine()
                    while (line != null) {
                        currentCoroutineContext().ensureActive()
                        if (line.startsWith("data: ")) {
                            val data = line.removePrefix("data: ").trim()
                            if (data == "[DONE]") break
                            runCatching {
                                val chunkJson = JSONObject(data)
                                val delta = chunkJson
                                    .optJSONArray("choices")
                                    ?.optJSONObject(0)
                                    ?.optJSONObject("delta")
                                    ?.optString("content", "")
                                    .orEmpty()
                                if (delta.isNotEmpty()) {
                                    accumulated.append(delta)
                                    emitEvent(AiStreamEvent.Chunk(accumulated.toString()))
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
                val finalStr = accumulated.toString().trim()
                if (finalStr.isBlank()) {
                    emitEvent(AiStreamEvent.Failed("OpenAI returned an empty response."))
                } else {
                    emitEvent(AiStreamEvent.Completed(finalStr, "OpenAI ($model)"))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "OpenAI call failed", e)
            emitEvent(AiStreamEvent.Failed(e.localizedMessage ?: "OpenAI connection failed."))
        }
    }

    private suspend fun callClaudeMessages(
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        userPrompt: String,
        emitEvent: suspend (AiStreamEvent) -> Unit
    ) {
        try {
            val messagesArray = JSONArray().apply {
                history.filter { !it.isError && it.content.isNotBlank() && it.role != ChatRole.SYSTEM }
                    .takeLast(12)
                    .forEach { msg ->
                        val role = if (msg.role == ChatRole.USER) "user" else "assistant"
                        put(JSONObject().put("role", role).put("content", msg.content))
                    }
                put(JSONObject().put("role", "user").put("content", userPrompt))
            }
            val bodyJson = JSONObject().apply {
                put("model", model)
                put("max_tokens", 2048)
                put("system", systemPrompt)
                put("messages", messagesArray)
            }.toString()

            val request = Request.Builder()
                .url("https://api.anthropic.com/v1/messages")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .header("Content-Type", "application/json")
                .post(bodyJson.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    emitEvent(AiStreamEvent.Failed("Claude API error (HTTP ${response.code}): ${raw.take(240)}"))
                    return
                }
                val json = JSONObject(raw)
                val contentArr = json.optJSONArray("content")
                val textBuilder = StringBuilder()
                if (contentArr != null) {
                    for (i in 0 until contentArr.length()) {
                        val block = contentArr.optJSONObject(i) ?: continue
                        if (block.optString("type") == "text") {
                            textBuilder.append(block.optString("text", ""))
                        }
                    }
                }
                val finalStr = textBuilder.toString().trim()
                if (finalStr.isBlank()) {
                    emitEvent(AiStreamEvent.Failed("Claude returned an empty response."))
                } else {
                    emitEvent(AiStreamEvent.Completed(finalStr, "Claude ($model)"))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Claude call failed", e)
            emitEvent(AiStreamEvent.Failed(e.localizedMessage ?: "Claude connection failed."))
        }
    }

    private suspend fun callBackendProxy(
        proxyUrl: String,
        authToken: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        userPrompt: String,
        emitEvent: suspend (AiStreamEvent) -> Unit
    ) {
        try {
            val messagesArray = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                history.filter { !it.isError && it.content.isNotBlank() }.takeLast(12).forEach { msg ->
                    val role = if (msg.role == ChatRole.USER) "user" else "assistant"
                    put(JSONObject().put("role", role).put("content", msg.content))
                }
                put(JSONObject().put("role", "user").put("content", userPrompt))
            }
            val bodyJson = JSONObject().apply {
                put("messages", messagesArray)
                put("prompt", userPrompt)
            }.toString()

            val builder = Request.Builder()
                .url(proxyUrl)
                .header("Content-Type", "application/json")
                .post(bodyJson.toRequestBody("application/json".toMediaType()))
            if (authToken.isNotBlank()) {
                builder.header("Authorization", "Bearer $authToken")
            }

            httpClient.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    emitEvent(AiStreamEvent.Failed("Backend Proxy error (HTTP ${response.code}): ${raw.take(240)}"))
                    return
                }
                val json = JSONObject(raw)
                val reply = json.optString("reply").ifBlank {
                    json.optString("text").ifBlank {
                        json.optJSONArray("choices")?.optJSONObject(0)
                            ?.optJSONObject("message")?.optString("content").orEmpty()
                    }
                }
                if (reply.isBlank()) {
                    emitEvent(AiStreamEvent.Failed("Backend proxy returned an unrecognized or empty JSON payload."))
                } else {
                    emitEvent(AiStreamEvent.Completed(reply.trim(), "Backend Proxy"))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Backend proxy call failed", e)
            emitEvent(AiStreamEvent.Failed(e.localizedMessage ?: "Backend proxy request failed."))
        }
    }

    private suspend fun callGeminiWithUserKey(
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        userPrompt: String,
        emitEvent: suspend (AiStreamEvent) -> Unit
    ) {
        try {
            val contentsArray = JSONArray().apply {
                history.filter { !it.isError && it.content.isNotBlank() && it.role != ChatRole.SYSTEM }
                    .takeLast(12)
                    .forEach { msg ->
                        val role = if (msg.role == ChatRole.USER) "user" else "model"
                        put(
                            JSONObject().put("role", role).put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", msg.content))
                            )
                        )
                    }
                put(
                    JSONObject().put("role", "user").put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", userPrompt))
                    )
                )
            }
            val bodyJson = JSONObject().apply {
                put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
                put("contents", contentsArray)
            }.toString()

            val targetModel = if (model.startsWith("gemini-4") || model == "gemini-3.5-flash-lite") {
                "gemini-2.5-flash"
            } else {
                model
            }
            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$targetModel:generateContent")
                .header("x-goog-api-key", apiKey)
                .header("Content-Type", "application/json")
                .post(bodyJson.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    emitEvent(AiStreamEvent.Failed("Custom Gemini Key error (HTTP ${response.code}): ${raw.take(240)}"))
                    return
                }
                val json = JSONObject(raw)
                val text = json.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text", "")
                    .orEmpty()
                    .trim()
                if (text.isBlank()) {
                    emitEvent(AiStreamEvent.Failed("Gemini API returned an empty response."))
                } else {
                    emitEvent(AiStreamEvent.Completed(text, "Gemini Key ($targetModel)"))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Custom Gemini API key call failed", e)
            emitEvent(AiStreamEvent.Failed(e.localizedMessage ?: "Gemini API key request failed."))
        }
    }
}
