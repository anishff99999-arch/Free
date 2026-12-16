package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiStreamEvent
import com.example.avatar.OrbStateHolder
import com.example.core.AppContainer
import com.example.domain.AiProvider
import com.example.domain.AppSettings
import com.example.domain.ChatMessage
import com.example.domain.ChatRole
import com.example.domain.ChatSession
import com.example.domain.LanguageMode
import com.example.domain.MemoryCategory
import com.example.domain.OrbSize
import com.example.domain.OrbState
import com.example.domain.PendingActionConfirmation
import com.example.domain.SmartMemory
import com.example.domain.ThemeMode
import com.example.domain.WebSource
import com.example.phonecontrol.LaunchableAppInfo
import com.example.phonecontrol.VoiceActionParseResult
import com.example.voice.TtsPlaybackState
import com.example.voice.TtsVoiceOption
import com.example.voice.VoiceInputState
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private const val TAG = "NovaViewModel"

class NovaViewModel(private val container: AppContainer) : ViewModel() {

    val settings: StateFlow<AppSettings> = container.settingsDataStore.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = AppSettings()
        )

    val isOnline: StateFlow<Boolean> = container.networkMonitor.isOnline
    val voiceInputState: StateFlow<VoiceInputState> = container.voiceInputManager.state
    val voiceRmsLevel: StateFlow<Float> = container.voiceInputManager.rmsLevel
    val ttsPlaybackState: StateFlow<TtsPlaybackState> = container.voiceOutputManager.playbackState
    val availableVoices: StateFlow<List<TtsVoiceOption>> = container.voiceOutputManager.availableVoices
    val orbState: StateFlow<OrbState> = OrbStateHolder.orbState
    val isServiceRunning: StateFlow<Boolean> = OrbStateHolder.isServiceRunning

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    private val _historySearchQuery = MutableStateFlow("")
    val historySearchQuery: StateFlow<String> = _historySearchQuery.asStateFlow()

    val sessions: StateFlow<List<ChatSession>> = _historySearchQuery
        .flatMapLatest { query -> container.repository.observeSessions(query) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeMessages: StateFlow<List<ChatMessage>> = _activeSessionId
        .flatMapLatest { sid ->
            if (sid == null) flowOf(emptyList())
            else container.repository.observeMessages(sid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val messageSearchResults: StateFlow<List<ChatMessage>> = _historySearchQuery
        .flatMapLatest { query ->
            if (query.isBlank()) flowOf(emptyList())
            else container.repository.searchAllMessages(query)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val memories: StateFlow<List<SmartMemory>> = container.repository.observeAllMemories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _streamingReply = MutableStateFlow("")
    val streamingReply: StateFlow<String> = _streamingReply.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _codingMode = MutableStateFlow(false)
    val codingMode: StateFlow<Boolean> = _codingMode.asStateFlow()

    private val _webSearchOneShot = MutableStateFlow(false)
    val webSearchOneShot: StateFlow<Boolean> = _webSearchOneShot.asStateFlow()

    private val _attachedImageUri = MutableStateFlow<Uri?>(null)
    val attachedImageUri: StateFlow<Uri?> = _attachedImageUri.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingActionConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingActionConfirmation?> = _pendingConfirmation.asStateFlow()

    private val _pendingContactPermissionAction = MutableStateFlow<VoiceActionParseResult.NeedContactsPermission?>(null)
    val pendingContactPermissionAction: StateFlow<VoiceActionParseResult.NeedContactsPermission?> =
        _pendingContactPermissionAction.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _installedApps = MutableStateFlow<List<LaunchableAppInfo>>(emptyList())
    val installedApps: StateFlow<List<LaunchableAppInfo>> = _installedApps.asStateFlow()

    private var generationJob: Job? = null
    private var cloudSyncJobs = mutableListOf<Job>()

    init {
        viewModelScope.launch {
            voiceInputState.collect { inputState ->
                when (inputState) {
                    is VoiceInputState.Listening, is VoiceInputState.Partial -> {
                        OrbStateHolder.setOrbState(OrbState.LISTENING, "Listening…")
                    }
                    is VoiceInputState.Result -> {
                        OrbStateHolder.setOrbState(OrbState.IDLE)
                        container.voiceInputManager.resetState()
                        sendMessage(inputState.text, contextForImage = null, speakReply = true)
                    }
                    is VoiceInputState.AutoFallbackToSystemMic -> {
                        OrbStateHolder.setOrbState(OrbState.LISTENING, "Listening…")
                    }
                    is VoiceInputState.Error -> {
                        OrbStateHolder.setOrbState(OrbState.ERROR, inputState.message)
                        delay(1600)
                        OrbStateHolder.setOrbState(OrbState.IDLE, "Tap orb for Nova Flow")
                    }
                    VoiceInputState.Idle -> Unit
                }
            }
        }

        viewModelScope.launch {
            voiceRmsLevel.collect { rms ->
                OrbStateHolder.setAudioLevel(rms)
            }
        }

        viewModelScope.launch {
            ttsPlaybackState.collect { ttsState ->
                when (ttsState) {
                    TtsPlaybackState.SPEAKING -> OrbStateHolder.setOrbState(OrbState.SPEAKING, "Speaking…")
                    TtsPlaybackState.IDLE, TtsPlaybackState.PAUSED -> {
                        if (!_isGenerating.value && orbState.value == OrbState.SPEAKING) {
                            OrbStateHolder.setOrbState(OrbState.IDLE, "Tap orb for Nova Flow")
                        }
                    }
                }
            }
        }

        refreshInstalledApps()
    }

    fun refreshInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            _installedApps.value = container.phoneControlManager.getInstalledLaunchableApps()
        }
    }

    fun attachCloudSyncForUser(uid: String) {
        detachCloudSync()
        val s = settings.value
        if (!s.cloudSyncEnabled) return
        val user = com.example.auth.safeCurrentUser() ?: return
        if (user.uid != uid) return

        viewModelScope.launch {
            container.cloudSyncRepository.upsertUserProfile(
                displayName = user.displayName ?: "Nova User",
                preferredLanguage = s.languageMode.id,
                aiProvider = s.aiProvider.id
            )
        }

        val memJob = viewModelScope.launch {
            container.cloudSyncRepository.observeMemories(uid)
                .catch { e ->
                    if (e is CancellationException) throw e
                    Log.w(TAG, "Cloud memory sync stream error: ${e.message}")
                }
                .collect { cloudMemories ->
                    container.repository.mergeCloudMemories(cloudMemories)
                }
        }
        val sessJob = viewModelScope.launch {
            container.cloudSyncRepository.observeSessions(uid)
                .catch { e ->
                    if (e is CancellationException) throw e
                    Log.w(TAG, "Cloud session sync stream error: ${e.message}")
                }
                .collect { cloudSessions ->
                    container.repository.mergeCloudSessions(cloudSessions)
                }
        }
        cloudSyncJobs.add(memJob)
        cloudSyncJobs.add(sessJob)
    }

    fun detachCloudSync() {
        cloudSyncJobs.forEach { it.cancel() }
        cloudSyncJobs.clear()
    }

    fun setCodingMode(enabled: Boolean) {
        _codingMode.value = enabled
    }

    fun setWebSearchOneShot(enabled: Boolean) {
        _webSearchOneShot.value = enabled
    }

    fun setAttachedImageUri(uri: Uri?) {
        _attachedImageUri.value = uri
    }

    fun updateHistorySearch(query: String) {
        _historySearchQuery.value = query
    }

    fun selectSession(sessionId: String) {
        _activeSessionId.value = sessionId
    }

    fun startNewChat() {
        generationJob?.cancel()
        _isGenerating.value = false
        _streamingReply.value = ""
        _attachedImageUri.value = null
        _activeSessionId.value = null
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun startVoiceListening() {
        container.voiceOutputManager.stop()
        container.voiceInputManager.startListening(settings.value.languageMode)
    }

    fun stopVoiceListening() {
        container.voiceInputManager.stopListening()
        OrbStateHolder.setOrbState(OrbState.IDLE, "Tap orb for Nova Flow")
    }

    fun dismissVoiceError() {
        container.voiceInputManager.resetState()
        OrbStateHolder.setOrbState(OrbState.IDLE, "Tap orb for Nova Flow")
    }

    fun onSystemVoiceResult(spokenText: String) {
        val clean = spokenText.trim()
        if (clean.isBlank()) return
        container.voiceInputManager.resetState()
        OrbStateHolder.setOrbState(OrbState.IDLE, "Tap orb for Nova Flow")
        sendMessage(clean, contextForImage = null, speakReply = true)
    }

    fun createSystemVoiceIntent(): android.content.Intent {
        return container.voiceInputManager.createSpeechIntent(
            languageMode = settings.value.languageMode,
            promptText = "Speak in Hindi or English…"
        )
    }

    fun speakText(text: String) {
        val s = settings.value
        container.voiceOutputManager.speak(
            text = text,
            languageMode = s.languageMode,
            preferredVoiceName = s.preferredVoiceName,
            speechSpeed = s.speechSpeed,
            speechPitch = s.speechPitch
        )
    }

    fun pauseSpeech() = container.voiceOutputManager.pause()
    fun resumeSpeech() = container.voiceOutputManager.resume()
    fun stopSpeech() = container.voiceOutputManager.stop()

    fun refreshVoices() = container.voiceOutputManager.refreshAvailableVoices()

    fun sendMessage(
        rawText: String,
        contextForImage: Context? = null,
        speakReply: Boolean = false
    ) {
        val trimmed = rawText.trim()
        val imageUri = _attachedImageUri.value
        if (trimmed.isBlank() && imageUri == null) return

        // Intercept local phone control commands first (open apps, confirmed dial/SMS)
        if (imageUri == null && trimmed.isNotBlank()) {
            when (val cmd = container.phoneControlManager.tryParseDeviceCommand(trimmed)) {
                is VoiceActionParseResult.OpenApp -> {
                    val launched = container.phoneControlManager.launchAppSmart(cmd.packageName)
                    val msg = if (launched) "Opening ${cmd.appLabel}…" else "${cmd.appLabel} is not installed on this device."
                    viewModelScope.launch { recordLocalActionTurn(trimmed, msg, speakReply) }
                    return
                }
                VoiceActionParseResult.OpenGames -> {
                    val launched = container.phoneControlManager.openGamesCategory()
                    val msg = if (launched) "Opening Games…" else "Could not find a games launcher on this device."
                    viewModelScope.launch { recordLocalActionTurn(trimmed, msg, speakReply) }
                    return
                }
                VoiceActionParseResult.OpenCamera -> {
                    val launched = container.phoneControlManager.launchCamera()
                    val msg = if (launched) "Opening Camera…" else "Could not open Camera."
                    viewModelScope.launch { recordLocalActionTurn(trimmed, msg, speakReply) }
                    return
                }
                is VoiceActionParseResult.OpenSettingsScreen -> {
                    val opened = container.phoneControlManager.openSystemSettings(cmd.action)
                    val msg = if (opened) "Opening ${cmd.title}." else "Could not open ${cmd.title}."
                    viewModelScope.launch { recordLocalActionTurn(trimmed, msg, speakReply) }
                    return
                }
                is VoiceActionParseResult.RequireConfirmation -> {
                    _pendingConfirmation.value = cmd.confirmation
                    return
                }
                is VoiceActionParseResult.NeedContactsPermission -> {
                    _pendingContactPermissionAction.value = cmd
                    return
                }
                VoiceActionParseResult.NotADeviceCommand -> Unit
            }
        }

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            val currentSettings = settings.value
            val sessionId = _activeSessionId.value ?: container.repository.createNewSession(
                provider = currentSettings.aiProvider.displayName
            ).id.also { _activeSessionId.value = it }

            val historyBefore = container.repository.getMessagesOnce(sessionId)
            val userMsg = ChatMessage(
                id = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                sessionId = sessionId,
                role = ChatRole.USER,
                content = trimmed.ifBlank { "Analyze this attached image." },
                provider = currentSettings.aiProvider.displayName,
                imageUri = imageUri?.toString(),
                createdAtMillis = System.currentTimeMillis()
            )
            container.repository.saveMessage(userMsg, syncToCloud = currentSettings.cloudSyncEnabled)
            _attachedImageUri.value = null

            val bitmap = if (imageUri != null && contextForImage != null) {
                decodeBitmapSafely(contextForImage, imageUri)
            } else {
                null
            }

            _isGenerating.value = true
            _streamingReply.value = ""
            OrbStateHolder.setOrbState(OrbState.THINKING, "Thinking…")

            val shouldSearch = _webSearchOneShot.value || currentSettings.webSearchAuto
            val webResult = if (shouldSearch && trimmed.isNotBlank()) {
                container.webSearchService.search(trimmed, currentSettings.searchApiKey)
            } else {
                null
            }
            _webSearchOneShot.value = false

            val approvedMemories = container.repository.getApprovedMemoriesOnce()
            var finalError: String? = null
            var finalText = ""
            var usedProviderLabel = currentSettings.aiProvider.displayName
            var sources: List<WebSource> = webResult?.sources.orEmpty()

            container.aiBrainRouter.streamResponse(
                userPrompt = userMsg.content,
                history = historyBefore,
                settings = currentSettings,
                memories = approvedMemories,
                attachedBitmap = bitmap,
                webSearch = webResult,
                codingMode = _codingMode.value
            ).collect { event ->
                when (event) {
                    is AiStreamEvent.Chunk -> {
                        _streamingReply.value = event.fullTextSoFar
                    }
                    is AiStreamEvent.Completed -> {
                        finalText = event.finalText
                        usedProviderLabel = event.providerLabel
                        if (event.sources.isNotEmpty()) {
                            sources = event.sources
                        }
                    }
                    is AiStreamEvent.Failed -> {
                        finalError = event.errorMessage
                    }
                }
            }

            _isGenerating.value = false
            _streamingReply.value = ""

            if (finalError != null) {
                val errMsg = ChatMessage(
                    id = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                    sessionId = sessionId,
                    role = ChatRole.ASSISTANT,
                    content = finalError!!,
                    provider = currentSettings.aiProvider.displayName,
                    createdAtMillis = System.currentTimeMillis(),
                    isError = true
                )
                container.repository.saveMessage(errMsg, syncToCloud = false)
                OrbStateHolder.setOrbState(OrbState.ERROR, "Error")
                delay(1500)
                OrbStateHolder.setOrbState(OrbState.IDLE, "Tap orb for Nova Flow")
            } else if (finalText.isNotBlank()) {
                val aiMsg = ChatMessage(
                    id = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                    sessionId = sessionId,
                    role = ChatRole.ASSISTANT,
                    content = finalText,
                    provider = usedProviderLabel,
                    sources = sources,
                    createdAtMillis = System.currentTimeMillis()
                )
                container.repository.saveMessage(aiMsg, syncToCloud = currentSettings.cloudSyncEnabled)
                OrbStateHolder.setOrbState(OrbState.SUCCESS, "Ready")
                if (speakReply || currentSettings.autoSpeakReplies) {
                    speakText(finalText)
                } else {
                    delay(900)
                    OrbStateHolder.setOrbState(OrbState.IDLE, "Tap orb for Nova Flow")
                }
            }
        }
    }

    private suspend fun recordLocalActionTurn(userText: String, assistantText: String, speakReply: Boolean) {
        val currentSettings = settings.value
        val sessionId = _activeSessionId.value ?: container.repository.createNewSession(
            provider = "Phone Control"
        ).id.also { _activeSessionId.value = it }

        val userMsg = ChatMessage(
            id = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}",
            sessionId = sessionId,
            role = ChatRole.USER,
            content = userText,
            provider = "Phone Control",
            createdAtMillis = System.currentTimeMillis()
        )
        val replyMsg = ChatMessage(
            id = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}",
            sessionId = sessionId,
            role = ChatRole.ASSISTANT,
            content = assistantText,
            provider = "Phone Control",
            createdAtMillis = System.currentTimeMillis() + 1
        )
        container.repository.saveMessage(userMsg, syncToCloud = currentSettings.cloudSyncEnabled)
        container.repository.saveMessage(replyMsg, syncToCloud = currentSettings.cloudSyncEnabled)
        OrbStateHolder.setOrbState(OrbState.SUCCESS, assistantText)
        if (speakReply || currentSettings.autoSpeakReplies) {
            speakText(assistantText)
        }
    }

    fun regenerateLastResponse(context: Context) {
        val sid = _activeSessionId.value ?: return
        viewModelScope.launch {
            val msgs = container.repository.getMessagesOnce(sid)
            val lastUser = msgs.lastOrNull { it.role == ChatRole.USER } ?: return@launch
            val lastMsg = msgs.lastOrNull()
            if (lastMsg != null && lastMsg.role == ChatRole.ASSISTANT) {
                container.repository.deleteMessage(lastMsg.id)
            }
            sendMessage(lastUser.content, contextForImage = context)
        }
    }

    fun togglePinSession(session: ChatSession) {
        viewModelScope.launch {
            container.repository.togglePinSession(
                sessionId = session.id,
                pinned = !session.pinned,
                syncToCloud = settings.value.cloudSyncEnabled
            )
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            if (_activeSessionId.value == sessionId) {
                _activeSessionId.value = null
            }
            container.repository.deleteSession(sessionId, syncToCloud = settings.value.cloudSyncEnabled)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            _activeSessionId.value = null
            container.repository.clearAllSessions()
        }
    }

    fun saveSmartMemory(
        content: String,
        category: MemoryCategory,
        approved: Boolean = true,
        existingId: String? = null
    ) {
        if (content.isBlank()) return
        viewModelScope.launch {
            container.repository.addOrUpdateMemory(
                content = content,
                category = category,
                approved = approved,
                existingId = existingId,
                syncToCloud = settings.value.cloudSyncEnabled
            )
            _statusBanner.value = "Saved to Smart Memory."
        }
    }

    fun toggleMemoryApproval(memory: SmartMemory) {
        viewModelScope.launch {
            container.repository.addOrUpdateMemory(
                content = memory.content,
                category = memory.category,
                approved = !memory.approved,
                existingId = memory.id,
                syncToCloud = settings.value.cloudSyncEnabled
            )
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            container.repository.deleteMemory(memoryId, syncToCloud = settings.value.cloudSyncEnabled)
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            container.repository.clearAllMemories()
            _statusBanner.value = "All Smart Memories cleared."
        }
    }

    fun confirmPendingAction() {
        val action = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        when (action) {
            is PendingActionConfirmation.CallNumber -> {
                container.phoneControlManager.executeConfirmedDial(action.phoneNumber)
            }
            is PendingActionConfirmation.PrepareSms -> {
                container.phoneControlManager.executeConfirmedSms(action.phoneNumber, action.body)
            }
        }
    }

    fun dismissPendingAction() {
        _pendingConfirmation.value = null
    }

    fun onContactsPermissionResolved(granted: Boolean) {
        val pending = _pendingContactPermissionAction.value ?: return
        _pendingContactPermissionAction.value = null
        if (!granted) {
            _statusBanner.value = "Contacts permission denied. Enter the phone number directly or grant Contacts permission in Settings."
            return
        }
        val match = container.phoneControlManager.searchContacts(pending.contactQuery).firstOrNull()
        if (match == null) {
            _statusBanner.value = "No contact found matching \"${pending.contactQuery}\"."
            return
        }
        _pendingConfirmation.value = if (pending.isSms) {
            PendingActionConfirmation.PrepareSms(match.displayName, match.phoneNumber, pending.smsBody)
        } else {
            PendingActionConfirmation.CallNumber(match.displayName, match.phoneNumber)
        }
    }

    fun prepareCallConfirmation(name: String, number: String) {
        _pendingConfirmation.value = PendingActionConfirmation.CallNumber(name, number)
    }

    fun prepareSmsConfirmation(name: String, number: String, body: String) {
        _pendingConfirmation.value = PendingActionConfirmation.PrepareSms(name, number, body)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            container.settingsDataStore.updateSettings(transform)
        }
    }

    fun setAiProvider(provider: AiProvider) = updateSettings { it.copy(aiProvider = provider) }
    fun setLanguageMode(mode: LanguageMode) = updateSettings { it.copy(languageMode = mode) }
    fun setThemeMode(mode: ThemeMode) = updateSettings { it.copy(themeMode = mode) }
    fun setOrbSize(size: OrbSize) = updateSettings { it.copy(orbSize = size) }

    private suspend fun decodeBitmapSafely(context: Context, uri: Uri): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val original = BitmapFactory.decodeStream(stream) ?: return@use null
                    val maxDim = 1280
                    if (original.width <= maxDim && original.height <= maxDim) {
                        original
                    } else {
                        val scale = maxDim.toFloat() / maxOf(original.width, original.height)
                        Bitmap.createScaledBitmap(
                            original,
                            (original.width * scale).toInt().coerceAtLeast(1),
                            (original.height * scale).toInt().coerceAtLeast(1),
                            true
                        )
                    }
                }
            }.getOrNull()
        }

    override fun onCleared() {
        super.onCleared()
        detachCloudSync()
    }
}
