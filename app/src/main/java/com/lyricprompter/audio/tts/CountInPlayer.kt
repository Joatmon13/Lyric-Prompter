package com.lyricprompter.audio.tts

import android.util.Log
import com.lyricprompter.audio.routing.AudioRouter
import com.lyricprompter.domain.model.Song
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles audio-based count-in using TTS for a fully audio-first experience.
 * Speaks: song name → key → time signature → count "1, 2, 3, 4" → first line
 */
@Singleton
class CountInPlayer @Inject constructor(
    private val promptSpeaker: PromptSpeaker,
    private val audioRouter: AudioRouter
) {
    private var isStopped = false

    companion object {
        private const val TAG = "CountInPlayer"
    }

    /**
     * Play the full audio-based intro sequence.
     *
     * @param song The song to introduce
     * @param onBeat Callback for each count beat (for UI updates)
     * @param onComplete Callback when intro is finished
     */
    suspend fun playCountIn(
        song: Song,
        onBeat: (Int) -> Unit,
        onComplete: () -> Unit
    ) {
        isStopped = false
        val bpm = song.bpm ?: 120
        val beats = song.countInTotalBeats
        val beatsPerBar = song.beatsPerBar
        val intervalMs = (60_000.0 / bpm).toLong()

        Log.i(TAG, "Starting audio intro for '${song.title}' at $bpm BPM")

        // Start Bluetooth audio routing - either SCO or A2DP depending on settings
        Log.i(TAG, "Starting Bluetooth for audio intro")
        audioRouter.startBluetoothForPrompts()
        delay(300) // Short delay for audio route to stabilize

        // Double-check volume isn't muted after audio routing setup
        Log.i(TAG, "Re-checking volume after audio setup delay...")
        audioRouter.ensureVolumeNotMuted()
        delay(300) // Additional delay before speaking

        if (isStopped) return

        // 1. Speak song name
        Log.i(TAG, "Speaking song name: ${song.title}")
        promptSpeaker.speakAndWait(song.title)
        delay(400)

        if (isStopped) return

        // 2. Speak key (if set)
        song.displayKey?.let { key ->
            val spokenKey = formatKeyForSpeech(key)
            Log.i(TAG, "Speaking key: $key ($spokenKey)")
            promptSpeaker.speakAndWait("Key of $spokenKey")
            delay(400)
        }

        if (isStopped) return

        // 3. Speak time signature
        song.timeSignature?.let { timeSig ->
            Log.i(TAG, "Speaking time signature: $timeSig")
            promptSpeaker.speakAndWait("$timeSig time")
            delay(400)
        }

        if (isStopped) return

        // 4. Count in (speak beat words at tempo: "one, two, three, four")
        Log.i(TAG, "Starting count: $beats beats at $bpm BPM")
        val beatWords = listOf("one", "two", "three", "four", "five", "six", "seven", "eight")

        for (beat in 1..beats) {
            if (isStopped) {
                Log.i(TAG, "Count-in stopped")
                return
            }

            onBeat(beat)

            // Speak every beat as a word ("one", "two", "three", "four")
            val beatInBar = ((beat - 1) % beatsPerBar) + 1
            val beatWord = beatWords.getOrElse(beatInBar - 1) { beatInBar.toString() }
            promptSpeaker.speak(beatWord)

            if (beat < beats) {
                delay(intervalMs)
            }
        }

        // Small pause after last count
        delay(intervalMs / 2)

        if (isStopped) return

        // 5. Speak first line as prompt
        val firstLine = song.lines.firstOrNull()?.text
        if (firstLine != null) {
            Log.i(TAG, "Speaking first line: $firstLine")
            promptSpeaker.speakAndWait(firstLine)
            delay(200)
        }

        if (!isStopped) {
            Log.i(TAG, "Audio intro complete")
            onComplete()
        }
    }

    /**
     * Legacy method for backward compatibility - redirects to full intro.
     */
    suspend fun playCountIn(
        bpm: Int,
        beats: Int,
        onBeat: (Int) -> Unit,
        onComplete: () -> Unit
    ) {
        // This is called when song doesn't have full context
        // Just do a simple numeric count
        isStopped = false
        val intervalMs = (60_000.0 / bpm).toLong()

        Log.i(TAG, "Starting simple count-in: $beats beats at $bpm BPM")

        audioRouter.startBluetoothForPrompts()
        delay(300)

        for (beat in 1..beats) {
            if (isStopped) return

            onBeat(beat)
            promptSpeaker.speak(beat.toString())

            if (beat < beats) {
                delay(intervalMs)
            }
        }

        delay(intervalMs / 2)

        if (!isStopped) {
            Log.i(TAG, "Count-in complete")
            onComplete()
        }
    }

    /**
     * Format a musical key like "Dm", "F#m", or "Bb" into natural spoken English.
     */
    private fun formatKeyForSpeech(key: String): String {
        val isMinor = key.endsWith("m")
        val root = if (isMinor) key.dropLast(1) else key
        val spokenRoot = when {
            root.endsWith("#") -> "${root.dropLast(1)} sharp"
            root.endsWith("b") && root.length == 2 -> "${root.dropLast(1)} flat"
            else -> root
        }
        return if (isMinor) "$spokenRoot minor" else spokenRoot
    }

    /**
     * Stop the intro early.
     */
    fun stop() {
        isStopped = true
        promptSpeaker.stop()
        Log.i(TAG, "Intro stopped")
    }

    /**
     * Release resources.
     */
    fun release() {
        stop()
        Log.i(TAG, "CountInPlayer released")
    }
}
