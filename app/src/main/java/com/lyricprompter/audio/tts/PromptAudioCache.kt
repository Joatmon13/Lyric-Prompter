package com.lyricprompter.audio.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import com.lyricprompter.domain.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pre-synthesises each line's short lyric cue to WAV files at song load and
 * plays them via [SoundPool] for instant (~20 ms) playback over Bluetooth A2DP.
 *
 * Also exposes each clip's exact duration in milliseconds so the synced timer
 * can schedule prompts to finish before the target line begins.
 */
@Singleton
class PromptAudioCache @Inject constructor(
    private val context: Context,
    private val promptSpeaker: PromptSpeaker
) {
    private var soundPool: SoundPool? = null
    private val soundIds = ConcurrentHashMap<Int, Int>()      // targetLineIndex -> soundId
    private val loadedIds = ConcurrentHashMap.newKeySet<Int>() // soundIds finished loading
    private val durationsMs = ConcurrentHashMap<Int, Long>()   // targetLineIndex -> durationMs
    private var activeStreamId: Int = 0
    private var preparedCacheKey: String? = null

    companion object {
        private const val TAG = "LP.AudioCache"
        private const val CACHE_DIR_NAME = "prompt_cache"
        private const val DEFAULT_DURATION_MS = 1_200L
    }

    /**
     * Build the opening cue text for a target line index.
     * - Line 0: opening N words of line 0 itself.
     * - Line i (> 0): lines[i - 1].promptText (already truncated to promptWordCount).
     */
    fun cueTextForLine(song: Song, targetLineIndex: Int): String {
        if (targetLineIndex !in song.lines.indices) return ""
        if (targetLineIndex == 0) {
            val raw = song.lines[0].text.replace(Regex("//([0-9]{1,2})?\\s*$"), "").trim()
            val wordCount = song.promptWordCount
            if (wordCount <= 0) return raw
            val words = raw.split(Regex("\\s+")).filter { it.isNotEmpty() }
            return if (wordCount >= words.size) raw else words.take(wordCount).joinToString(" ")
        }
        return song.lines[targetLineIndex - 1].promptText
    }

    /**
     * Pre-synthesise all line cues for [song]. Re-synthesises whenever the song,
     * its prompt word count, its updatedAt timestamp, or [ttsSpeed] changes.
     */
    suspend fun prepare(song: Song, ttsSpeed: Float = 1.0f): Map<Int, Long> = withContext(Dispatchers.IO) {
        val cacheKey = "${song.id}_${song.updatedAt}_${song.promptWordCount}_$ttsSpeed"
        if (preparedCacheKey == cacheKey && soundPool != null && soundIds.isNotEmpty()) {
            return@withContext durationsMs.toMap()
        }

        clear()

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val pool = SoundPool.Builder()
            .setMaxStreams(2)
            .setAudioAttributes(attrs)
            .build()
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                loadedIds.add(sampleId)
            }
        }
        soundPool = pool

        val cacheDir = File(context.cacheDir, CACHE_DIR_NAME).apply {
            if (exists()) listFiles()?.forEach { it.delete() }
            mkdirs()
        }

        for (targetLine in song.lines.indices) {
            val cue = cueTextForLine(song, targetLine)
            if (cue.isBlank()) continue

            val wavFile = File(cacheDir, "line_$targetLine.wav")
            val ok = promptSpeaker.synthesizeToFile(cue, wavFile)
            if (ok) {
                val duration = readWavDurationMs(wavFile) ?: DEFAULT_DURATION_MS
                durationsMs[targetLine] = duration
                val soundId = pool.load(wavFile.absolutePath, 1)
                if (soundId != 0) {
                    soundIds[targetLine] = soundId
                }
            }
        }

        preparedCacheKey = cacheKey
        Log.i(TAG, "[CACHE_READY] song=\"${song.title}\" | clips=${soundIds.size}/${song.lineCount}")
        durationsMs.toMap()
    }

    /**
     * Play the pre-synthesised cue for [targetLineIndex] immediately.
     * Falls back to live TTS via [PromptSpeaker] if the clip is not yet loaded.
     */
    fun playCue(targetLineIndex: Int, fallbackText: String) {
        val pool = soundPool
        val soundId = soundIds[targetLineIndex]
        if (pool != null && soundId != null && loadedIds.contains(soundId)) {
            if (activeStreamId != 0) {
                pool.stop(activeStreamId)
            }
            activeStreamId = pool.play(soundId, 1.0f, 1.0f, 1, 0, 1.0f)
            Log.i(TAG, "[CUE_PLAYED] line=$targetLineIndex | cached=true | text=\"$fallbackText\"")
        } else {
            Log.i(TAG, "[CUE_PLAYED] line=$targetLineIndex | cached=false (live TTS) | text=\"$fallbackText\"")
            promptSpeaker.speak(fallbackText)
        }
    }

    /**
     * Returns the exact pre-synthesised duration for [targetLineIndex], or a sensible default.
     */
    fun durationMs(targetLineIndex: Int): Long {
        return durationsMs[targetLineIndex] ?: DEFAULT_DURATION_MS
    }

    fun stop() {
        if (activeStreamId != 0) {
            soundPool?.stop(activeStreamId)
            activeStreamId = 0
        }
        promptSpeaker.stop()
    }

    fun clear() {
        stop()
        soundPool?.release()
        soundPool = null
        soundIds.clear()
        loadedIds.clear()
        durationsMs.clear()
        preparedCacheKey = null
    }

    /**
     * Parse PCM WAV header to compute exact clip duration in milliseconds.
     */
    private fun readWavDurationMs(file: File): Long? {
        return try {
            val bytes = file.readBytes()
            if (bytes.size < 44) return null
            if (String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF") return null

            var byteRate = 0
            var dataSize = 0
            var offset = 12
            while (offset + 8 <= bytes.size) {
                val id = String(bytes, offset, 4, Charsets.US_ASCII)
                val size = leInt(bytes, offset + 4)
                val body = offset + 8
                when (id) {
                    "fmt " -> if (body + 12 <= bytes.size) {
                        byteRate = leInt(bytes, body + 8)
                    }
                    "data" -> dataSize = minOf(size, bytes.size - body)
                }
                offset = body + size + (size and 1)
            }
            if (byteRate > 0 && dataSize > 0) {
                (dataSize.toLong() * 1_000L) / byteRate.toLong()
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read WAV duration: ${e.message}")
            null
        }
    }

    private fun leInt(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)
}
