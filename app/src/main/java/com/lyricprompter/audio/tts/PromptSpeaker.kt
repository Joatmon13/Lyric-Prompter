package com.lyricprompter.audio.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.lyricprompter.audio.routing.AudioRouter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Text-to-speech wrapper for speaking and pre-synthesising lyric prompts.
 */
@Singleton
class PromptSpeaker @Inject constructor(
    private val context: Context,
    private val audioRouter: AudioRouter
) {
    private var tts: TextToSpeech? = null

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val completionCallbacks = ConcurrentHashMap<String, (Boolean) -> Unit>()

    private var speechRate = 1.0f
    private var pitch = 1.0f

    companion object {
        private const val TAG = "LP.Prompt"
    }

    /**
     * Initialize the TTS engine (idempotent).
     */
    suspend fun initialize(): Result<Unit> {
        if (_isReady.value && tts != null) return Result.success(Unit)

        return suspendCancellableCoroutine { continuation ->
            tts = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val result = tts?.setLanguage(Locale.US)
                    if (result == TextToSpeech.LANG_MISSING_DATA ||
                        result == TextToSpeech.LANG_NOT_SUPPORTED
                    ) {
                        Log.e(TAG, "TTS language not supported")
                        _isReady.value = false
                        if (continuation.isActive) {
                            continuation.resume(Result.failure(Exception("TTS language not supported")))
                        }
                    } else {
                        setupUtteranceListener()
                        _isReady.value = true
                        Log.i(TAG, "TTS initialized successfully")
                        if (continuation.isActive) {
                            continuation.resume(Result.success(Unit))
                        }
                    }
                } else {
                    Log.e(TAG, "TTS initialization failed with status: $status")
                    _isReady.value = false
                    if (continuation.isActive) {
                        continuation.resume(Result.failure(Exception("TTS initialization failed")))
                    }
                }
            }
        }
    }

    private fun setupUtteranceListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _isSpeaking.value = true
            }

            override fun onDone(utteranceId: String?) {
                _isSpeaking.value = false
                utteranceId?.let { completionCallbacks.remove(it)?.invoke(true) }
            }

            @Deprecated("Deprecated in API")
            override fun onError(utteranceId: String?) {
                _isSpeaking.value = false
                Log.e(TAG, "TTS error for utterance: $utteranceId")
                utteranceId?.let { completionCallbacks.remove(it)?.invoke(false) }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _isSpeaking.value = false
                Log.e(TAG, "TTS error $errorCode for utterance: $utteranceId")
                utteranceId?.let { completionCallbacks.remove(it)?.invoke(false) }
            }
        })
    }

    /**
     * Synthesise text to a WAV file on disk for instant playback via [PromptAudioCache].
     */
    suspend fun synthesizeToFile(text: String, outFile: File): Boolean {
        if (!_isReady.value || text.isBlank()) return false
        val engine = tts ?: return false

        engine.setSpeechRate(speechRate)
        engine.setPitch(pitch)

        val utteranceId = "synth_${UUID.randomUUID()}"
        return suspendCancellableCoroutine { continuation ->
            completionCallbacks[utteranceId] = { success ->
                if (continuation.isActive) {
                    continuation.resume(success && outFile.exists() && outFile.length() > 44)
                }
            }
            continuation.invokeOnCancellation {
                completionCallbacks.remove(utteranceId)
            }

            val result = engine.synthesizeToFile(text, Bundle(), outFile, utteranceId)
            if (result != TextToSpeech.SUCCESS) {
                completionCallbacks.remove(utteranceId)
                if (continuation.isActive) {
                    continuation.resume(false)
                }
            }
        }
    }

    /**
     * Speak the given text immediately (live fallback / count-in).
     */
    fun speak(text: String, onComplete: (() -> Unit)? = null) {
        if (!_isReady.value) {
            Log.w(TAG, "TTS not ready, cannot speak")
            onComplete?.invoke()
            return
        }

        if (text.isBlank()) {
            onComplete?.invoke()
            return
        }

        val utteranceId = UUID.randomUUID().toString()
        if (onComplete != null) {
            completionCallbacks[utteranceId] = { onComplete() }
        }

        tts?.setSpeechRate(speechRate)
        tts?.setPitch(pitch)

        val speakResult = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (speakResult != TextToSpeech.SUCCESS) {
            completionCallbacks.remove(utteranceId)
            onComplete?.invoke()
        }

        val resultStr = when (speakResult) {
            TextToSpeech.SUCCESS -> "SUCCESS"
            TextToSpeech.ERROR -> "ERROR"
            else -> "UNKNOWN($speakResult)"
        }

        Log.i(TAG, "[PROMPT_SPOKEN] text=\"$text\" | result=$resultStr | rate=$speechRate")
    }

    /**
     * Speak text and wait for completion.
     */
    suspend fun speakAndWait(text: String): Unit = suspendCancellableCoroutine { continuation ->
        speak(text) {
            if (continuation.isActive) {
                continuation.resume(Unit)
            }
        }
        continuation.invokeOnCancellation {
            stop()
        }
    }

    fun stop() {
        tts?.stop()
        _isSpeaking.value = false
    }

    fun setSpeechRate(rate: Float) {
        speechRate = rate.coerceIn(0.5f, 2.0f)
        tts?.setSpeechRate(speechRate)
    }

    fun setPitch(pitchValue: Float) {
        pitch = pitchValue.coerceIn(0.5f, 2.0f)
        tts?.setPitch(pitch)
    }

    fun getAvailableVoices(): List<String> {
        return tts?.voices?.map { it.name } ?: emptyList()
    }

    fun release() {
        stop()
        completionCallbacks.clear()
        tts?.shutdown()
        tts = null
        _isReady.value = false
        Log.i(TAG, "TTS released")
    }
}
