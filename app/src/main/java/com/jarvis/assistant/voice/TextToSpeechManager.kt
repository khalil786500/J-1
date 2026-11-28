package com.jarvis.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.jarvis.assistant.domain.capability.SpeechOutputProvider
import com.jarvis.assistant.domain.model.TtsPlaybackState
import com.jarvis.assistant.domain.model.TtsVoiceOption
import com.jarvis.assistant.domain.model.VoiceError
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

interface SpeechSynthesizerGateway : SpeechOutputProvider {
    val playbackState: StateFlow<TtsPlaybackState>
    val availableVoices: StateFlow<List<TtsVoiceOption>>
    val lastError: StateFlow<VoiceError?>
    val playbackCompleted: SharedFlow<Unit>

    fun speak(
        text: String,
        languageTag: String,
        speechRate: Float,
        pitch: Float,
        volume: Float,
        preferredVoiceName: String
    )

    fun pause()
    fun resume()
    fun refreshVoices()
    fun createInstallVoiceDataIntent(): Intent
    fun release()
}

class TextToSpeechManager(
    context: Context
) : SpeechSynthesizerGateway {

    private val appContext = context.applicationContext

    private val _playbackState = MutableStateFlow(TtsPlaybackState.INITIALIZING)
    override val playbackState: StateFlow<TtsPlaybackState> = _playbackState.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    override val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    private val _lastError = MutableStateFlow<VoiceError?>(null)
    override val lastError: StateFlow<VoiceError?> = _lastError.asStateFlow()

    private val _playbackCompleted = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    override val playbackCompleted: SharedFlow<Unit> = _playbackCompleted.asSharedFlow()

    private var tts: TextToSpeech? = null
    private var isInitialized = false

    private var activeSessionId: String = ""
    private var queuedSegments: List<String> = emptyList()
    private var currentSegmentIndex: Int = 0
    private var lastConfig: SpeakRequestConfig? = null

    private data class SpeakRequestConfig(
        val languageTag: String,
        val speechRate: Float,
        val pitch: Float,
        val volume: Float,
        val preferredVoiceName: String
    )

    init {
        initializeEngine()
    }

    private fun initializeEngine() {
        _playbackState.value = TtsPlaybackState.INITIALIZING
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isInitialized = true
                    _lastError.value = null
                    _playbackState.value = TtsPlaybackState.READY
                    attachProgressListener()
                    refreshVoices()
                } else {
                    isInitialized = false
                    _playbackState.value = TtsPlaybackState.ERROR
                    _lastError.value = VoiceError.TtsInitFailed
                }
            }
        }.onFailure {
            isInitialized = false
            _playbackState.value = TtsPlaybackState.ERROR
            _lastError.value = VoiceError.TtsInitFailed
        }
    }

    private fun attachProgressListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val parsed = parseUtteranceId(utteranceId) ?: return
                if (parsed.first == activeSessionId) {
                    currentSegmentIndex = parsed.second
                    _playbackState.value = TtsPlaybackState.SPEAKING
                }
            }

            override fun onDone(utteranceId: String?) {
                val parsed = parseUtteranceId(utteranceId) ?: return
                if (parsed.first != activeSessionId) return
                if (parsed.second >= queuedSegments.lastIndex) {
                    queuedSegments = emptyList()
                    currentSegmentIndex = 0
                    _playbackState.value = TtsPlaybackState.READY
                    _playbackCompleted.tryEmit(Unit)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                val parsed = parseUtteranceId(utteranceId) ?: return
                if (parsed.first == activeSessionId) {
                    _playbackState.value = TtsPlaybackState.READY
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                val parsed = parseUtteranceId(utteranceId) ?: return
                if (parsed.first == activeSessionId) {
                    _playbackState.value = TtsPlaybackState.READY
                }
            }
        })
    }

    override suspend fun speak(text: String) {
        speak(
            text = text,
            languageTag = "en-US",
            speechRate = 1.0f,
            pitch = 1.0f,
            volume = 1.0f,
            preferredVoiceName = ""
        )
    }

    override fun speak(
        text: String,
        languageTag: String,
        speechRate: Float,
        pitch: Float,
        volume: Float,
        preferredVoiceName: String
    ) {
        val engine = tts
        if (!isInitialized || engine == null) {
            _lastError.value = VoiceError.TtsInitFailed
            _playbackState.value = TtsPlaybackState.ERROR
            return
        }

        val speakable = stripMarkdownForSpeech(text)
        if (speakable.isBlank()) return

        _lastError.value = null
        val config = SpeakRequestConfig(
            languageTag = languageTag,
            speechRate = speechRate.coerceIn(0.5f, 2.0f),
            pitch = pitch.coerceIn(0.5f, 2.0f),
            volume = volume.coerceIn(0.1f, 1.0f),
            preferredVoiceName = preferredVoiceName
        )
        lastConfig = config

        if (!applyEngineConfig(engine, config)) {
            return
        }

        val segments = splitIntoSpeakableChunks(speakable)
        if (segments.isEmpty()) return

        activeSessionId = UUID.randomUUID().toString().take(8)
        queuedSegments = segments
        currentSegmentIndex = 0

        enqueueFromIndex(engine, 0, config.volume)
    }

    private fun applyEngineConfig(engine: TextToSpeech, config: SpeakRequestConfig): Boolean {
        val requestedLocale = Locale.forLanguageTag(config.languageTag)
        val langResult = engine.setLanguage(requestedLocale)

        when (langResult) {
            TextToSpeech.LANG_MISSING_DATA -> {
                _lastError.value = VoiceError.TtsMissingVoiceData
                _playbackState.value = TtsPlaybackState.ERROR
                return false
            }
            TextToSpeech.LANG_NOT_SUPPORTED -> {
                // Attempt base language match if region variant unavailable (e.g. ur-PK -> ur)
                val baseLocale = Locale.forLanguageTag(requestedLocale.language)
                val baseResult = engine.setLanguage(baseLocale)
                if (baseResult == TextToSpeech.LANG_NOT_SUPPORTED || baseResult == TextToSpeech.LANG_MISSING_DATA) {
                    _lastError.value = VoiceError.TtsLanguageUnavailable(config.languageTag)
                    _playbackState.value = TtsPlaybackState.ERROR
                    return false
                }
            }
        }

        if (config.preferredVoiceName.isNotBlank()) {
            val matchingVoice = runCatching {
                engine.voices?.firstOrNull {
                    it.name == config.preferredVoiceName &&
                        it.locale?.language.equals(requestedLocale.language, ignoreCase = true)
                }
            }.getOrNull()
            if (matchingVoice != null) {
                runCatching { engine.voice = matchingVoice }
            }
        }

        engine.setSpeechRate(config.speechRate)
        engine.setPitch(config.pitch)
        return true
    }

    private fun enqueueFromIndex(engine: TextToSpeech, startIndex: Int, volume: Float) {
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume)
        }
        _playbackState.value = TtsPlaybackState.SPEAKING
        for (idx in startIndex until queuedSegments.size) {
            val queueMode = if (idx == startIndex) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val utteranceId = "${activeSessionId}:$idx"
            engine.speak(queuedSegments[idx], queueMode, params, utteranceId)
        }
    }

    override fun pause() {
        if (_playbackState.value != TtsPlaybackState.SPEAKING) return
        activeSessionId = UUID.randomUUID().toString().take(8)
        runCatching { tts?.stop() }
        if (currentSegmentIndex < queuedSegments.size) {
            _playbackState.value = TtsPlaybackState.PAUSED
        } else {
            _playbackState.value = TtsPlaybackState.READY
        }
    }

    override fun resume() {
        if (_playbackState.value != TtsPlaybackState.PAUSED) return
        val engine = tts ?: return
        val config = lastConfig ?: return
        if (currentSegmentIndex >= queuedSegments.size) {
            _playbackState.value = TtsPlaybackState.READY
            return
        }
        activeSessionId = UUID.randomUUID().toString().take(8)
        if (applyEngineConfig(engine, config)) {
            enqueueFromIndex(engine, currentSegmentIndex, config.volume)
        }
    }

    override suspend fun stopSpeaking() {
        activeSessionId = ""
        queuedSegments = emptyList()
        currentSegmentIndex = 0
        runCatching { tts?.stop() }
        if (isInitialized) {
            _playbackState.value = TtsPlaybackState.READY
        }
    }

    override fun refreshVoices() {
        val engine = tts ?: return
        if (!isInitialized) return
        val voiceList = runCatching {
            engine.voices
                ?.asSequence()
                ?.filter { it.locale != null && it.name.isNotBlank() }
                ?.sortedWith(compareBy<android.speech.tts.Voice>({ it.locale.language }, { it.isNetworkConnectionRequired }, { it.name }))
                ?.map { voice ->
                    val netTag = if (voice.isNetworkConnectionRequired) "Online" else "Offline"
                    val langDisplay = voice.locale.displayName.ifBlank { voice.locale.toLanguageTag() }
                    TtsVoiceOption(
                        name = voice.name,
                        displayLabel = "$langDisplay · $netTag",
                        localeTag = voice.locale.toLanguageTag(),
                        isNetworkRequired = voice.isNetworkConnectionRequired,
                        quality = voice.quality
                    )
                }
                ?.distinctBy { it.name }
                ?.take(40)
                ?.toList()
                .orEmpty()
        }.getOrDefault(emptyList())
        _availableVoices.value = voiceList
    }

    override fun createInstallVoiceDataIntent(): Intent =
        Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    override fun release() {
        activeSessionId = ""
        queuedSegments = emptyList()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        isInitialized = false
        _playbackState.value = TtsPlaybackState.IDLE
    }

    private fun parseUtteranceId(utteranceId: String?): Pair<String, Int>? {
        if (utteranceId.isNullOrBlank()) return null
        val parts = utteranceId.split(":")
        if (parts.size != 2) return null
        val idx = parts[1].toIntOrNull() ?: return null
        return parts[0] to idx
    }

    companion object {
        fun stripMarkdownForSpeech(raw: String): String {
            return raw
                .replace(Regex("```[\\s\\S]*?```"), " code block omitted. ")
                .replace(Regex("`([^`]+)`"), "$1")
                .replace(Regex("!\\[[^\\]]*\\]\\([^)]*\\)"), "")
                .replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
                .replace(Regex("(?m)^#{1,6}\\s+"), "")
                .replace(Regex("(?m)^[-*+]\\s+"), "")
                .replace("**", "")
                .replace("__", "")
                .replace("*", "")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun splitIntoSpeakableChunks(cleanText: String, maxChunkChars: Int = 260): List<String> {
            if (cleanText.isBlank()) return emptyList()
            val sentences = cleanText.split(Regex("(?<=[.!?۔؟])\\s+"))
            val chunks = mutableListOf<String>()
            val current = StringBuilder()

            for (sentence in sentences) {
                val trimmed = sentence.trim()
                if (trimmed.isEmpty()) continue
                if (trimmed.length > maxChunkChars) {
                    if (current.isNotEmpty()) {
                        chunks.add(current.toString().trim())
                        current.clear()
                    }
                    trimmed.chunked(maxChunkChars).forEach { chunks.add(it.trim()) }
                } else if (current.length + trimmed.length + 1 > maxChunkChars) {
                    chunks.add(current.toString().trim())
                    current.clear()
                    current.append(trimmed)
                } else {
                    if (current.isNotEmpty()) current.append(' ')
                    current.append(trimmed)
                }
            }
            if (current.isNotEmpty()) {
                chunks.add(current.toString().trim())
            }
            return chunks
        }
    }
}
