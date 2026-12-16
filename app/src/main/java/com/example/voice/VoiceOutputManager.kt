package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.domain.LanguageMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class TtsVoiceOption(
    val name: String,
    val displayLabel: String,
    val localeTag: String,
    val isNetworkVoice: Boolean,
    val quality: Int
)

enum class TtsPlaybackState {
    IDLE,
    SPEAKING,
    PAUSED
}

private data class PendingSpeech(
    val text: String,
    val languageMode: LanguageMode,
    val preferredVoiceName: String,
    val speechSpeed: Float,
    val speechPitch: Float
)

class VoiceOutputManager(context: Context) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    @Volatile
    private var isInitialized = false
    @Volatile
    private var isInitializing = false
    private var pendingSpeech: PendingSpeech? = null

    private val _playbackState = MutableStateFlow(TtsPlaybackState.IDLE)
    val playbackState: StateFlow<TtsPlaybackState> = _playbackState.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    private var sentenceQueue: List<String> = emptyList()
    private var currentSentenceIndex = 0
    private var currentLanguageMode = LanguageMode.AUTO
    private var currentVoiceName = ""
    private var currentSpeed = 1.0f
    private var currentPitch = 1.0f

    init {
        initTtsEngine(preferredEngine = null)
    }

    private fun initTtsEngine(preferredEngine: String?) {
        if (isInitializing) return
        isInitializing = true
        val listener = TextToSpeech.OnInitListener { status ->
            isInitializing = false
            if (status == TextToSpeech.SUCCESS) {
                isInitialized = true
                tts?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                refreshAvailableVoices()
                setupProgressListener()
                val queued = pendingSpeech
                pendingSpeech = null
                if (queued != null) {
                    speakInternal(queued)
                }
            } else if (preferredEngine == null) {
                // Retry explicitly with Google Speech Services if default engine failed
                runCatching { tts?.shutdown() }
                tts = null
                isInitialized = false
                initTtsEngine("com.google.android.tts")
            } else {
                isInitialized = false
                pendingSpeech = null
            }
        }
        tts = if (preferredEngine == null) {
            TextToSpeech(appContext, listener)
        } else {
            TextToSpeech(appContext, listener, preferredEngine)
        }
    }

    private fun setupProgressListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _playbackState.value = TtsPlaybackState.SPEAKING
            }

            override fun onDone(utteranceId: String?) {
                if (_playbackState.value == TtsPlaybackState.PAUSED) return
                val nextIndex = currentSentenceIndex + 1
                if (nextIndex < sentenceQueue.size) {
                    currentSentenceIndex = nextIndex
                    speakCurrentSentence()
                } else {
                    sentenceQueue = emptyList()
                    currentSentenceIndex = 0
                    _playbackState.value = TtsPlaybackState.IDLE
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _playbackState.value = TtsPlaybackState.IDLE
            }
        })
    }

    fun refreshAvailableVoices() {
        if (!isInitialized) return
        val voices = runCatching { tts?.voices.orEmpty() }.getOrDefault(emptySet())
        val filtered = voices.filter { v ->
            v.locale.language in listOf("hi", "en") &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in v.features
        }.sortedWith(
            compareByDescending<Voice> { !it.isNetworkConnectionRequired }
                .thenByDescending { it.quality }
                .thenBy { it.locale.language }
        ).map { v ->
            val langLabel = if (v.locale.language == "hi") "Hindi" else "English (${v.locale.country.ifBlank { "US" }})"
            val qualityTag = if (v.quality >= Voice.QUALITY_HIGH) "Natural HD" else "Standard"
            TtsVoiceOption(
                name = v.name,
                displayLabel = "$langLabel • $qualityTag (${v.name.takeLast(10)})",
                localeTag = v.locale.toLanguageTag(),
                isNetworkVoice = v.isNetworkConnectionRequired,
                quality = v.quality
            )
        }
        _availableVoices.value = filtered
    }

    fun speak(
        text: String,
        languageMode: LanguageMode,
        preferredVoiceName: String,
        speechSpeed: Float,
        speechPitch: Float
    ) {
        if (text.isBlank()) return
        val request = PendingSpeech(
            text = text,
            languageMode = languageMode,
            preferredVoiceName = preferredVoiceName,
            speechSpeed = speechSpeed,
            speechPitch = speechPitch
        )
        if (!isInitialized) {
            pendingSpeech = request
            if (tts == null && !isInitializing) {
                initTtsEngine(null)
            }
            return
        }
        speakInternal(request)
    }

    private fun speakInternal(request: PendingSpeech) {
        val cleaned = cleanMarkdownForSpeech(request.text)
        if (cleaned.isBlank()) return

        currentLanguageMode = request.languageMode
        currentVoiceName = request.preferredVoiceName
        currentSpeed = request.speechSpeed.coerceIn(0.6f, 1.8f)
        currentPitch = request.speechPitch.coerceIn(0.7f, 1.4f)

        // Split into sentences so Pause & Resume work reliably across Android devices
        sentenceQueue = cleaned
            .split(Regex("(?<=[.!?।\\n])\\s+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .ifEmpty { listOf(cleaned) }
        currentSentenceIndex = 0

        configureVoiceAndRates(cleaned)
        speakCurrentSentence()
    }

    fun pause() {
        if (_playbackState.value == TtsPlaybackState.SPEAKING) {
            _playbackState.value = TtsPlaybackState.PAUSED
            tts?.stop()
        }
    }

    fun resume() {
        if (_playbackState.value == TtsPlaybackState.PAUSED && currentSentenceIndex < sentenceQueue.size) {
            _playbackState.value = TtsPlaybackState.SPEAKING
            speakCurrentSentence()
        }
    }

    fun stop() {
        pendingSpeech = null
        sentenceQueue = emptyList()
        currentSentenceIndex = 0
        _playbackState.value = TtsPlaybackState.IDLE
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        isInitialized = false
        isInitializing = false
    }

    private fun configureVoiceAndRates(sampleText: String) {
        val engine = tts ?: return
        engine.setSpeechRate(currentSpeed)
        engine.setPitch(currentPitch)

        val containsDevanagari = sampleText.any { it in '\u0900'..'\u097F' }
        val targetLocale = when {
            containsDevanagari || currentLanguageMode == LanguageMode.HINDI -> Locale("hi", "IN")
            else -> Locale("en", "IN")
        }

        val allVoices = runCatching { engine.voices.orEmpty() }.getOrDefault(emptySet())
            .filter { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }

        val selectedVoice = if (currentVoiceName.isNotBlank()) {
            allVoices.firstOrNull { it.name == currentVoiceName }
        } else {
            null
        } ?: allVoices
            .filter { it.locale.language == targetLocale.language }
            .sortedWith(
                compareByDescending<Voice> { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
            )
            .firstOrNull()

        if (selectedVoice != null) {
            engine.voice = selectedVoice
        } else {
            val langResult = engine.setLanguage(targetLocale)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.US)
            }
        }
    }

    private fun speakCurrentSentence() {
        val engine = tts ?: return
        if (currentSentenceIndex !in sentenceQueue.indices) {
            _playbackState.value = TtsPlaybackState.IDLE
            return
        }
        val utteranceId = "nova_utt_$currentSentenceIndex"
        _playbackState.value = TtsPlaybackState.SPEAKING
        val sentence = sentenceQueue[currentSentenceIndex]
        val res = engine.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (res == TextToSpeech.ERROR) {
            // Fallback to default Locale.US/hi-IN if custom voice failed
            engine.setLanguage(Locale.getDefault())
            val retry = engine.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (retry == TextToSpeech.ERROR) {
                _playbackState.value = TtsPlaybackState.IDLE
            }
        }
    }

    private fun cleanMarkdownForSpeech(raw: String): String {
        return raw
            .replace(Regex("```[\\s\\S]*?```"), " Code block omitted. ")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
            .replace(Regex("\\*([^*]+)\\*"), "$1")
            .replace(Regex("^#{1,6}\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
