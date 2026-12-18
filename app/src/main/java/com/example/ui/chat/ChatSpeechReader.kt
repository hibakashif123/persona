package com.example.ui.chat

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

class ChatSpeechReader(context: Context) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var isReady = false
    private var pendingMessageId: String? = null
    private var pendingText: String? = null
    private var pendingRawText: String? = null

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    private val _ttsUnavailable = MutableStateFlow(false)
    val ttsUnavailable: StateFlow<Boolean> = _ttsUnavailable.asStateFlow()

    private val _fallbackReaderText = MutableStateFlow<String?>(null)
    val fallbackReaderText: StateFlow<String?> = _fallbackReaderText.asStateFlow()

    fun consumeFallbackReaderText() {
        _fallbackReaderText.value = null
    }

    private fun ensureInitialized() {
        if (tts != null || _ttsUnavailable.value) return
        runCatching {
            tts = TextToSpeech(appContext, this).apply {
                setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _speakingMessageId.value = utteranceId
                    }

                    override fun onDone(utteranceId: String?) {
                        if (_speakingMessageId.value == utteranceId) {
                            _speakingMessageId.value = null
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (_speakingMessageId.value == utteranceId) {
                            _speakingMessageId.value = null
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (_speakingMessageId.value == utteranceId) {
                            _speakingMessageId.value = null
                        }
                    }
                })
            }
        }.onFailure {
            _ttsUnavailable.value = true
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isReady = true
            tts?.language = Locale.getDefault()
            val id = pendingMessageId
            val text = pendingText
            val raw = pendingRawText
            pendingMessageId = null
            pendingText = null
            pendingRawText = null
            if (id != null && text != null) {
                speakNow(id, text, raw)
            }
        } else {
            _ttsUnavailable.value = true
            _speakingMessageId.value = null
            val raw = pendingRawText
            pendingMessageId = null
            pendingText = null
            pendingRawText = null
            if (!raw.isNullOrBlank()) {
                _fallbackReaderText.value = raw
            }
        }
    }

    /**
     * Toggles reading [rawText] aloud for [messageId].
     * Returns false if TTS is unavailable on this device so the UI can fall back cleanly.
     */
    fun toggleRead(messageId: String, rawText: String): Boolean {
        if (_speakingMessageId.value == messageId) {
            stop()
            return true
        }
        val cleanText = cleanForSpeech(rawText)
        if (cleanText.isBlank()) return false

        ensureInitialized()
        if (_ttsUnavailable.value) return false

        if (!isReady) {
            pendingMessageId = messageId
            pendingText = cleanText
            pendingRawText = rawText
            _speakingMessageId.value = messageId
            return true
        }

        speakNow(messageId, cleanText, rawText)
        return true
    }

    private fun speakNow(messageId: String, cleanText: String, rawText: String?) {
        val engine = tts
        if (engine == null) {
            _speakingMessageId.value = null
            if (!rawText.isNullOrBlank()) _fallbackReaderText.value = rawText
            return
        }
        _speakingMessageId.value = messageId
        val result = engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, messageId)
        if (result == TextToSpeech.ERROR) {
            _speakingMessageId.value = null
            if (!rawText.isNullOrBlank()) {
                _fallbackReaderText.value = rawText
            }
        }
    }

    fun stop() {
        pendingMessageId = null
        pendingText = null
        pendingRawText = null
        _speakingMessageId.value = null
        runCatching { tts?.stop() }
    }

    fun release() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        isReady = false
    }

    private fun cleanForSpeech(raw: String): String {
        return raw
            .replace(Regex("\\*\\*\\[[^\\]]*]\\*\\*"), "")
            .replace(Regex("\\[[^\\]]*]"), "")
            .replace("**", "")
            .replace("*", "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
