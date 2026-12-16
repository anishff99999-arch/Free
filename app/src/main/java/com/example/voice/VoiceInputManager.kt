package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.domain.LanguageMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface VoiceInputState {
    data object Idle : VoiceInputState
    data object Listening : VoiceInputState
    data class Partial(val text: String) : VoiceInputState
    data class Result(val text: String) : VoiceInputState
    data class Error(
        val message: String,
        val suggestSystemMic: Boolean = true
    ) : VoiceInputState
}

class VoiceInputManager(private val context: Context) {
    private val appContext = context.applicationContext
    private var speechRecognizer: SpeechRecognizer? = null
    private var lastPartialText: String = ""

    private val _state = MutableStateFlow<VoiceInputState>(VoiceInputState.Idle)
    val state: StateFlow<VoiceInputState> = _state.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun createSpeechIntent(languageMode: LanguageMode, promptText: String? = null): Intent {
        val localeTag = when (languageMode) {
            LanguageMode.HINDI -> "hi-IN"
            LanguageMode.ENGLISH -> "en-IN"
            LanguageMode.AUTO -> "hi-IN"
        }
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 3500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
            if (!promptText.isNullOrBlank()) {
                putExtra(RecognizerIntent.EXTRA_PROMPT, promptText)
            }
        }
    }

    fun startListening(languageMode: LanguageMode) {
        if (!isAvailable()) {
            _state.value = VoiceInputState.Error(
                message = "Inline speech service unavailable. Tap System Mic below.",
                suggestSystemMic = true
            )
            return
        }
        destroyRecognizerOnly()
        lastPartialText = ""

        val recognizer = runCatching {
            SpeechRecognizer.createSpeechRecognizer(appContext)
        }.getOrNull()

        if (recognizer == null) {
            _state.value = VoiceInputState.Error(
                message = "Could not start inline mic. Tap System Mic below.",
                suggestSystemMic = true
            )
            return
        }

        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _state.value = VoiceInputState.Listening
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                _rmsLevel.value = normalized
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                _rmsLevel.value = 0f
            }

            override fun onError(error: Int) {
                _rmsLevel.value = 0f
                // If partial speech was already captured before silence/timeout, deliver it!
                if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                    lastPartialText.isNotBlank()
                ) {
                    val captured = lastPartialText
                    lastPartialText = ""
                    _state.value = VoiceInputState.Result(captured)
                    return
                }

                val (message, suggestSystem) = when (error) {
                    SpeechRecognizer.ERROR_AUDIO ->
                        "Microphone audio error. Tap System Mic to speak." to true
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        "Microphone permission required." to false
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Network error during voice recognition." to true
                    SpeechRecognizer.ERROR_NO_MATCH ->
                        "Could not hear clearly. Speak closer or tap System Mic." to true
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        "No speech detected. Tap Mic or System Mic to try again." to true
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                        "Voice recognizer busy. Tap System Mic or retry." to true
                    else ->
                        "Voice input paused (code $error). Tap System Mic to speak." to true
                }
                _state.value = VoiceInputState.Error(message, suggestSystemMic = suggestSystem)
            }

            override fun onResults(results: Bundle?) {
                _rmsLevel.value = 0f
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val best = matches?.firstOrNull().orEmpty().trim().ifBlank { lastPartialText }
                lastPartialText = ""
                if (best.isNotBlank()) {
                    _state.value = VoiceInputState.Result(best)
                } else {
                    _state.value = VoiceInputState.Error(
                        message = "No speech recognized. Tap System Mic to speak.",
                        suggestSystemMic = true
                    )
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val partial = matches?.firstOrNull().orEmpty().trim()
                if (partial.isNotBlank()) {
                    lastPartialText = partial
                    _state.value = VoiceInputState.Partial(partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = createSpeechIntent(languageMode)
        _state.value = VoiceInputState.Listening
        runCatching {
            recognizer.startListening(intent)
        }.onFailure {
            _state.value = VoiceInputState.Error(
                message = "Inline voice unavailable on this device. Tap System Mic.",
                suggestSystemMic = true
            )
        }
    }

    fun stopListening() {
        _rmsLevel.value = 0f
        val capturedPartial = lastPartialText.trim()
        lastPartialText = ""
        destroyRecognizerOnly()
        if (capturedPartial.isNotBlank()) {
            _state.value = VoiceInputState.Result(capturedPartial)
        } else if (_state.value is VoiceInputState.Listening || _state.value is VoiceInputState.Partial) {
            _state.value = VoiceInputState.Idle
        }
    }

    private fun destroyRecognizerOnly() {
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    fun resetState() {
        lastPartialText = ""
        _state.value = VoiceInputState.Idle
        _rmsLevel.value = 0f
    }
}
