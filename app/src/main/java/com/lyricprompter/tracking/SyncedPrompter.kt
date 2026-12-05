package com.lyricprompter.tracking

import com.lyricprompter.domain.model.Song
import kotlin.math.abs

enum class PrompterMode {
    /** Auto-paces using LRCLIB synced timestamps, with tap/button nudge + tempo adaptation. */
    AUTO,
    /** No timer — every tap or Bluetooth button press speaks the next line's cue immediately. */
    MANUAL
}

data class ScheduledPrompt(
    val targetLineIndex: Int,
    val fireTimeMs: Long,
    val expectedLineStartMs: Long,
    val isIntro: Boolean = false,
    val isInstrumentalBreak: Boolean = false
)

sealed interface SyncedPromptEvent {
    data class SpeakCue(
        val targetLineIndex: Int,
        val cueText: String
    ) : SyncedPromptEvent

    data object SongFinished : SyncedPromptEvent
}

data class PrompterSnapshot(
    val mode: PrompterMode,
    val currentLineIndex: Int,
    val nextPromptLineIndex: Int,
    val tempoScale: Float,
    val isPaused: Boolean,
    val hasSyncedTimestamps: Boolean,
    val isInIntro: Boolean = false
)

/**
 * Pure-Kotlin predictive prompter for casual guitar sing-alongs.
 *
 * Uses LRCLIB synced timestamps when available to schedule pre-synthesised cues
 * ahead of each upcoming line (including studio intro timing), while allowing
 * instant tap / Bluetooth-button nudges to re-anchor the clock, skip intros/solos,
 * adapt tempo, step back for repeated choruses, or run completely manually.
 */
class SyncedPrompter(
    private val defaultLeadMs: Long = DEFAULT_LEAD_MS
) {
    private var song: Song? = null
    private var mode: PrompterMode = PrompterMode.MANUAL
    private var currentLineIndex: Int = 0
    private var nextPromptLineIndex: Int = 0
    private var anchorLineIndex: Int = 0 // -1 means anchored at song start (0:00) during intro
    private var anchorWallTimeMs: Long = 0L
    private var tempoScale: Float = 1.0f
    private var isPaused: Boolean = false
    private var pausedAtMs: Long = 0L
    private var isInIntro: Boolean = false
    private var leadMs: Long = defaultLeadMs

    // Adaptive tempo tracking: +1 = nudged early (faster), -1 = nudged late (slower)
    private var lastNudgeDirection: Int = 0
    private var consecutiveNudges: Int = 0

    companion object {
        const val DEFAULT_LEAD_MS = 1_000L
        const val MIN_INTRO_MS = 3_000L
        const val INSTRUMENTAL_BREAK_GAP_MS = 12_000L
        const val MIN_TEMPO_SCALE = 0.75f
        const val MAX_TEMPO_SCALE = 1.35f
        private const val TEMPO_STEP = 0.05f
        private const val ADAPT_ERROR_THRESHOLD_MS = 350L
    }

    fun loadSong(song: Song, leadMs: Long = defaultLeadMs) {
        this.song = song
        this.leadMs = leadMs
        this.mode = if (song.hasSyncedTimestamps) PrompterMode.AUTO else PrompterMode.MANUAL
        reset()
    }

    fun reset() {
        currentLineIndex = 0
        nextPromptLineIndex = 0
        anchorLineIndex = 0
        anchorWallTimeMs = 0L
        tempoScale = 1.0f
        isPaused = false
        pausedAtMs = 0L
        isInIntro = false
        lastNudgeDirection = 0
        consecutiveNudges = 0
    }

    fun setMode(newMode: PrompterMode, nowMs: Long, durationProvider: (Int) -> Long = { 1_000L }) {
        val currentSong = song ?: return
        if (newMode == PrompterMode.AUTO && !currentSong.hasSyncedTimestamps) {
            return
        }
        mode = newMode
        if (newMode == PrompterMode.AUTO && !isPaused) {
            isInIntro = false
            anchorLineIndex = currentLineIndex.coerceIn(0, currentSong.lines.lastIndex.coerceAtLeast(0))
            anchorWallTimeMs = nowMs
            lastNudgeDirection = 0
            consecutiveNudges = 0
        }
    }

    fun setTempoScale(scale: Float) {
        tempoScale = scale.coerceIn(MIN_TEMPO_SCALE, MAX_TEMPO_SCALE)
    }

    /**
     * Begin prompting.
     *
     * In AUTO mode, if line 0 has a synced timestamp >= [MIN_INTRO_MS], starts in Intro mode
     * anchored at 0:00 and schedules line 0's cue ahead of its entry (returns null now).
     * Otherwise speaks line 0's cue immediately and anchors to line 0.
     */
    fun start(nowMs: Long, respectIntro: Boolean = true): SyncedPromptEvent? {
        val currentSong = song ?: return null
        if (currentSong.lines.isEmpty()) return SyncedPromptEvent.SongFinished

        reset()

        val firstTs = currentSong.lines[0].startTimeMs
        if (respectIntro && mode == PrompterMode.AUTO && firstTs != null && firstTs >= MIN_INTRO_MS) {
            isInIntro = true
            anchorLineIndex = -1
            anchorWallTimeMs = nowMs
            currentLineIndex = 0
            nextPromptLineIndex = 0
            return null
        }

        isInIntro = false
        anchorLineIndex = 0
        anchorWallTimeMs = nowMs
        currentLineIndex = 0
        nextPromptLineIndex = 1

        val cue = cueTextForLine(currentSong, 0)
        return if (cue.isNotEmpty()) {
            SyncedPromptEvent.SpeakCue(targetLineIndex = 0, cueText = cue)
        } else {
            null
        }
    }

    /**
     * Compute the next scheduled prompt fire time in AUTO mode, or null if paused,
     * in MANUAL mode, at end of song, or missing timestamps.
     */
    fun nextScheduledPrompt(durationProvider: (Int) -> Long): ScheduledPrompt? {
        val currentSong = song ?: return null
        if (mode != PrompterMode.AUTO || isPaused) return null

        val target = findNextPromptableLine(currentSong, nextPromptLineIndex) ?: return null
        val anchorTs = if (anchorLineIndex < 0) {
            0L
        } else {
            currentSong.lines.getOrNull(anchorLineIndex)?.startTimeMs ?: return null
        }
        val targetTs = currentSong.lines.getOrNull(target)?.startTimeMs ?: return null

        val deltaSongMs = (targetTs - anchorTs).coerceAtLeast(0L)
        val scaledDeltaMs = (deltaSongMs / tempoScale).toLong()
        val expectedLineStartMs = anchorWallTimeMs + scaledDeltaMs
        val cueDuration = durationProvider(target)
        val fireTimeMs = expectedLineStartMs - cueDuration - leadMs

        val prevLineTs = if (target > 0) currentSong.lines.getOrNull(target - 1)?.startTimeMs else null
        val gapFromPrevMs = if (prevLineTs != null) (targetTs - prevLineTs).coerceAtLeast(0L) else 0L
        val isSolo = !isInIntro && gapFromPrevMs >= INSTRUMENTAL_BREAK_GAP_MS

        return ScheduledPrompt(
            targetLineIndex = target,
            fireTimeMs = fireTimeMs,
            expectedLineStartMs = expectedLineStartMs,
            isIntro = isInIntro,
            isInstrumentalBreak = isSolo
        )
    }

    /**
     * Called by the scheduler when [ScheduledPrompt.fireTimeMs] is reached.
     */
    fun onScheduledPromptDue(targetLineIndex: Int): SyncedPromptEvent? {
        val currentSong = song ?: return null
        if (targetLineIndex !in currentSong.lines.indices) {
            return SyncedPromptEvent.SongFinished
        }

        isInIntro = false
        currentLineIndex = targetLineIndex
        nextPromptLineIndex = targetLineIndex + 1

        val cue = cueTextForLine(currentSong, targetLineIndex)
        return if (cue.isNotEmpty()) {
            SyncedPromptEvent.SpeakCue(targetLineIndex = targetLineIndex, cueText = cue)
        } else if (targetLineIndex >= currentSong.lines.lastIndex) {
            SyncedPromptEvent.SongFinished
        } else {
            null
        }
    }

    /**
     * Manual advance / nudge (screen tap or Bluetooth button).
     * Immediately speaks the next line's cue, exits Intro/Solo if active,
     * re-anchors the timer, and adapts tempo if nudged consistently early or late.
     */
    fun nudgeNext(nowMs: Long, durationProvider: (Int) -> Long): SyncedPromptEvent {
        val currentSong = song ?: return SyncedPromptEvent.SongFinished
        if (currentSong.lines.isEmpty() || nextPromptLineIndex >= currentSong.lines.size) {
            return SyncedPromptEvent.SongFinished
        }

        val target = nextPromptLineIndex
        val wasInIntro = isInIntro

        // Adapt tempo on mid-song nudges (don't adapt tempo when skipping an intro)
        if (mode == PrompterMode.AUTO && !isPaused && !wasInIntro) {
            val scheduled = nextScheduledPrompt(durationProvider)
            if (scheduled != null && scheduled.targetLineIndex == target && !scheduled.isInstrumentalBreak) {
                val errorMs = scheduled.fireTimeMs - nowMs
                if (abs(errorMs) >= ADAPT_ERROR_THRESHOLD_MS) {
                    val direction = if (errorMs > 0) 1 else -1
                    if (direction == lastNudgeDirection) {
                        consecutiveNudges++
                        if (consecutiveNudges >= 2) {
                            tempoScale = (tempoScale + direction * TEMPO_STEP)
                                .coerceIn(MIN_TEMPO_SCALE, MAX_TEMPO_SCALE)
                            consecutiveNudges = 0
                        }
                    } else {
                        lastNudgeDirection = direction
                        consecutiveNudges = 1
                    }
                } else {
                    consecutiveNudges = 0
                }
            }
        }

        isInIntro = false
        isPaused = false
        currentLineIndex = target
        nextPromptLineIndex = target + 1
        anchorLineIndex = target
        anchorWallTimeMs = nowMs + durationProvider(target) + leadMs

        val cue = cueTextForLine(currentSong, target)
        return if (cue.isNotEmpty()) {
            SyncedPromptEvent.SpeakCue(targetLineIndex = target, cueText = cue)
        } else {
            SyncedPromptEvent.SongFinished
        }
    }

    /**
     * Step back one line (e.g. repeating a chorus or pulling back when the prompter
     * gets ahead), re-speak its cue, and gently slow tempo by -5% in AUTO mode.
     */
    fun stepBack(nowMs: Long, durationProvider: (Int) -> Long): SyncedPromptEvent? {
        val currentSong = song ?: return null
        if (currentSong.lines.isEmpty()) return null

        if (mode == PrompterMode.AUTO) {
            tempoScale = (tempoScale - TEMPO_STEP).coerceIn(MIN_TEMPO_SCALE, MAX_TEMPO_SCALE)
        }

        val target = (currentLineIndex - 1).coerceAtLeast(0)
        isInIntro = false
        isPaused = false
        currentLineIndex = target
        nextPromptLineIndex = target + 1
        anchorLineIndex = target
        anchorWallTimeMs = nowMs + durationProvider(target) + leadMs
        lastNudgeDirection = 0
        consecutiveNudges = 0

        val cue = cueTextForLine(currentSong, target)
        return if (cue.isNotEmpty()) {
            SyncedPromptEvent.SpeakCue(targetLineIndex = target, cueText = cue)
        } else {
            null
        }
    }

    fun pause(nowMs: Long) {
        if (!isPaused) {
            isPaused = true
            pausedAtMs = nowMs
        }
    }

    fun resume(nowMs: Long) {
        if (isPaused) {
            val pausedDuration = (nowMs - pausedAtMs).coerceAtLeast(0L)
            anchorWallTimeMs += pausedDuration
            isPaused = false
        }
    }

    fun snapshot(): PrompterSnapshot {
        val currentSong = song
        return PrompterSnapshot(
            mode = mode,
            currentLineIndex = currentLineIndex,
            nextPromptLineIndex = nextPromptLineIndex,
            tempoScale = tempoScale,
            isPaused = isPaused,
            hasSyncedTimestamps = currentSong?.hasSyncedTimestamps == true,
            isInIntro = isInIntro
        )
    }

    private fun findNextPromptableLine(song: Song, fromIndex: Int): Int? {
        val anyMarkers = song.lines.any { !it.hasPromptMarker }
        for (i in fromIndex until song.lines.size) {
            if (i == 0) return 0
            val prevLine = song.lines[i - 1]
            if (!anyMarkers || prevLine.hasPromptMarker) {
                return i
            }
        }
        return null
    }

    private fun cueTextForLine(song: Song, targetLineIndex: Int): String {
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
}
