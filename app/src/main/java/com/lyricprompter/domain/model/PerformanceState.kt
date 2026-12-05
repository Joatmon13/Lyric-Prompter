package com.lyricprompter.domain.model

import com.lyricprompter.tracking.PrompterMode

/**
 * Represents the current state of a performance session.
 */
data class PerformanceState(
    val status: PerformanceStatus,
    val currentLineIndex: Int,
    val lastPromptedLine: Int,
    val startTime: Long?,
    val song: Song,
    val mode: PrompterMode = if (song.hasSyncedTimestamps) PrompterMode.AUTO else PrompterMode.MANUAL,
    val tempoScale: Float = 1.0f,
    val isPreparingAudio: Boolean = false,
    val captureVolumeKeys: Boolean = false,
    val nextCueCountdownSec: Int? = null,
    val breakBannerLabel: String? = null,
    val setlistPositionLabel: String? = null,
    val hasNextSongInSetlist: Boolean = false
) {
    companion object {
        fun initial(song: Song) = PerformanceState(
            status = PerformanceStatus.Ready,
            currentLineIndex = 0,
            lastPromptedLine = -1,
            startTime = null,
            song = song,
            mode = if (song.hasSyncedTimestamps) PrompterMode.AUTO else PrompterMode.MANUAL,
            tempoScale = 1.0f,
            isPreparingAudio = true,
            captureVolumeKeys = false
        )
    }
}

/**
 * Performance status states.
 */
sealed interface PerformanceStatus {
    data object Ready : PerformanceStatus
    data class CountIn(
        val currentBar: Int,
        val totalBars: Int,
        val currentBeatInBar: Int,
        val beatsPerBar: Int,
        val barsRemaining: Int
    ) : PerformanceStatus
    data object Playing : PerformanceStatus
    data object Paused : PerformanceStatus
    data object Finished : PerformanceStatus
}
