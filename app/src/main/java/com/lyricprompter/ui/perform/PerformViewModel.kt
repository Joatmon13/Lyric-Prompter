package com.lyricprompter.ui.perform

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lyricprompter.audio.routing.AudioRouter
import com.lyricprompter.audio.tts.CountInPlayer
import com.lyricprompter.audio.tts.PromptAudioCache
import com.lyricprompter.audio.tts.PromptSpeaker
import com.lyricprompter.data.repository.SetlistRepository
import com.lyricprompter.data.repository.SettingsRepository
import com.lyricprompter.data.repository.SongRepository
import com.lyricprompter.diagnostics.DiagnosticLogger
import com.lyricprompter.domain.model.PerformanceState
import com.lyricprompter.domain.model.PerformanceStatus
import com.lyricprompter.domain.usecase.ProcessLyricsUseCase
import com.lyricprompter.tracking.PrompterMode
import com.lyricprompter.tracking.SyncedPromptEvent
import com.lyricprompter.tracking.SyncedPrompter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PerformViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val songRepository: SongRepository,
    private val setlistRepository: SetlistRepository,
    private val promptSpeaker: PromptSpeaker,
    private val promptAudioCache: PromptAudioCache,
    private val countInPlayer: CountInPlayer,
    private val audioRouter: AudioRouter,
    private val diagnosticLogger: DiagnosticLogger,
    private val settingsRepository: SettingsRepository,
    private val keyEventBus: PerformKeyEventBus,
    private val processLyricsUseCase: ProcessLyricsUseCase
) : ViewModel() {

    companion object {
        private const val TAG = "LP.Session"
    }

    private val syncedPrompter = SyncedPrompter()
    private var schedulerJob: Job? = null
    private var sessionStartTime: Long = 0L
    private var promptedCount: Int = 0

    private val initialSongId: String = checkNotNull(savedStateHandle["songId"])
    private val setlistId: String? = savedStateHandle.get<String>("setlistId")?.takeIf { it.isNotBlank() }
    private var setlistSongIds: List<String> = emptyList()
    private var setlistIndex: Int = 0

    private val _uiState = MutableStateFlow<PerformUiState>(PerformUiState.Loading)
    val uiState: StateFlow<PerformUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            if (setlistId != null) {
                val setlist = setlistRepository.getSetlistById(setlistId)
                if (setlist != null && setlist.songIds.isNotEmpty()) {
                    setlistSongIds = setlist.songIds
                    setlistIndex = setlistSongIds.indexOf(initialSongId).coerceAtLeast(0)
                }
            }
            loadSong(initialSongId)
        }
        observeHardwareKeys()
    }

    fun setScreenActive(active: Boolean) {
        keyEventBus.isPerformScreenActive = active
    }

    private fun observeHardwareKeys() {
        viewModelScope.launch {
            keyEventBus.actions.collect { action ->
                val ready = _uiState.value as? PerformUiState.Ready ?: return@collect
                when (action) {
                    PerformKeyAction.NEXT_LINE -> {
                        when (ready.state.status) {
                            is PerformanceStatus.Ready -> start()
                            is PerformanceStatus.Playing, is PerformanceStatus.Paused -> advanceManually()
                            else -> Unit
                        }
                    }
                    PerformKeyAction.PREVIOUS_LINE -> {
                        when (ready.state.status) {
                            is PerformanceStatus.Playing, is PerformanceStatus.Paused -> stepBack()
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    private fun loadSong(targetSongId: String) {
        viewModelScope.launch {
            schedulerJob?.cancel()
            countInPlayer.stop()
            promptAudioCache.stop()
            _uiState.value = PerformUiState.Loading

            val song = songRepository.getSongById(targetSongId)
            if (song == null) {
                Log.e(TAG, "[LOAD_ERROR] songId=$targetSongId | error=not_found")
                _uiState.value = PerformUiState.Error("Song not found")
                return@launch
            }

            val settings = settingsRepository.current()
            syncedPrompter.loadSong(song, leadMs = settings.promptLeadMs.toLong())
            val snapshot = syncedPrompter.snapshot()

            val setlistLabel = if (setlistSongIds.isNotEmpty()) {
                "Song ${setlistIndex + 1} of ${setlistSongIds.size}"
            } else null
            val hasNext = setlistSongIds.isNotEmpty() && setlistIndex + 1 < setlistSongIds.size

            _uiState.value = PerformUiState.Ready(
                state = PerformanceState.initial(song).copy(
                    mode = snapshot.mode,
                    isPreparingAudio = true,
                    captureVolumeKeys = keyEventBus.captureVolumeKeys,
                    setlistPositionLabel = setlistLabel,
                    hasNextSongInSetlist = hasNext
                )
            )

            // Initialise TTS and pre-synthesise short cues in the background
            val ttsSpeed = settings.ttsSpeed
            promptSpeaker.initialize()
            promptSpeaker.setSpeechRate(ttsSpeed)
            promptAudioCache.prepare(song, ttsSpeed)

            _uiState.update { ui ->
                if (ui is PerformUiState.Ready) {
                    ui.copy(state = ui.state.copy(isPreparingAudio = false))
                } else ui
            }

            Log.i(
                TAG,
                "[SONG_LOADED] song=\"${song.title}\" | lines=${song.lineCount} | synced=${song.hasSyncedTimestamps}"
            )
        }
    }

    fun start() {
        val currentState = (_uiState.value as? PerformUiState.Ready)?.state ?: return
        val song = currentState.song

        sessionStartTime = System.currentTimeMillis()
        promptedCount = 0

        audioRouter.enterPerformanceMode(enableDndMode = true)
        audioRouter.startBluetoothForPrompts()

        diagnosticLogger.startSession(
            song = song,
            usePhoneMic = false,
            bluetoothConnected = audioRouter.isBluetoothConnected()
        )

        viewModelScope.launch {
            if (song.countInEnabled) {
                val beatsPerBar = song.beatsPerBar
                val totalBars = song.countInBars

                _uiState.update { ui ->
                    if (ui is PerformUiState.Ready) {
                        ui.copy(
                            state = ui.state.copy(
                                status = PerformanceStatus.CountIn(
                                    currentBar = 1,
                                    totalBars = totalBars,
                                    currentBeatInBar = 1,
                                    beatsPerBar = beatsPerBar,
                                    barsRemaining = totalBars
                                )
                            )
                        )
                    } else ui
                }

                countInPlayer.playCountIn(
                    song = song,
                    onBeat = { beat ->
                        val currentBar = ((beat - 1) / beatsPerBar) + 1
                        val currentBeatInBar = ((beat - 1) % beatsPerBar) + 1
                        val barsRemaining = totalBars - currentBar + 1
                        _uiState.update { ui ->
                            if (ui is PerformUiState.Ready) {
                                ui.copy(
                                    state = ui.state.copy(
                                        status = PerformanceStatus.CountIn(
                                            currentBar = currentBar,
                                            totalBars = totalBars,
                                            currentBeatInBar = currentBeatInBar,
                                            beatsPerBar = beatsPerBar,
                                            barsRemaining = barsRemaining
                                        )
                                    )
                                )
                            } else ui
                        }
                    },
                    onComplete = { beginPrompting(skipFirstCue = true) }
                )
            } else {
                beginPrompting(skipFirstCue = false)
            }
        }
    }

    private fun beginPrompting(skipFirstCue: Boolean = false) {
        val now = System.currentTimeMillis()
        // If Count-In just spoke line 0, don't wait through the intro again
        val firstEvent = syncedPrompter.start(now, respectIntro = !skipFirstCue)
        syncUiFromPrompter(status = PerformanceStatus.Playing, startTime = now)

        if (!skipFirstCue && firstEvent != null) {
            handlePromptEvent(firstEvent)
        }
        scheduleNextPrompt()
    }

    /**
     * Tap screen or press Bluetooth trigger: immediately speak next line's cue,
     * re-anchor the synced timer, and adapt tempo if nudged consistently.
     */
    fun advanceManually() {
        val ready = _uiState.value as? PerformUiState.Ready ?: return
        if (ready.state.status !is PerformanceStatus.Playing &&
            ready.state.status !is PerformanceStatus.Paused
        ) return

        schedulerJob?.cancel()
        val now = System.currentTimeMillis()
        val event = syncedPrompter.nudgeNext(now) { promptAudioCache.durationMs(it) }
        syncUiFromPrompter(status = PerformanceStatus.Playing)
        handlePromptEvent(event)
        scheduleNextPrompt()
    }

    /**
     * Step back one line (e.g. repeating a chorus) and re-speak its cue.
     */
    fun stepBack() {
        val ready = _uiState.value as? PerformUiState.Ready ?: return
        if (ready.state.status !is PerformanceStatus.Playing &&
            ready.state.status !is PerformanceStatus.Paused
        ) return

        schedulerJob?.cancel()
        val now = System.currentTimeMillis()
        val event = syncedPrompter.stepBack(now) { promptAudioCache.durationMs(it) }
        syncUiFromPrompter(status = PerformanceStatus.Playing)
        if (event != null) handlePromptEvent(event)
        scheduleNextPrompt()
    }

    fun togglePause() {
        val ready = _uiState.value as? PerformUiState.Ready ?: return
        val now = System.currentTimeMillis()
        when (ready.state.status) {
            is PerformanceStatus.Playing -> {
                schedulerJob?.cancel()
                syncedPrompter.pause(now)
                syncUiFromPrompter(status = PerformanceStatus.Paused)
            }
            is PerformanceStatus.Paused -> {
                syncedPrompter.resume(now)
                syncUiFromPrompter(status = PerformanceStatus.Playing)
                scheduleNextPrompt()
            }
            else -> Unit
        }
    }

    fun toggleMode() {
        val ready = _uiState.value as? PerformUiState.Ready ?: return
        if (!ready.state.song.hasSyncedTimestamps) return

        val nextMode = if (ready.state.mode == PrompterMode.AUTO) {
            PrompterMode.MANUAL
        } else {
            PrompterMode.AUTO
        }

        schedulerJob?.cancel()
        syncedPrompter.setMode(nextMode, System.currentTimeMillis()) {
            promptAudioCache.durationMs(it)
        }
        syncUiFromPrompter()
        if (ready.state.status is PerformanceStatus.Playing) {
            scheduleNextPrompt()
        }
    }

    fun toggleVolumeKeyCapture() {
        val next = !keyEventBus.captureVolumeKeys
        keyEventBus.captureVolumeKeys = next
        _uiState.update { ui ->
            if (ui is PerformUiState.Ready) {
                ui.copy(state = ui.state.copy(captureVolumeKeys = next))
            } else ui
        }
    }

    /**
     * Quick toggle between Full Line (0) and 4-word cues directly from PerformScreen.
     */
    fun togglePromptLength() {
        val ready = _uiState.value as? PerformUiState.Ready ?: return
        val currentSong = ready.state.song
        val nextWordCount = if (currentSong.promptWordCount == 0) 4 else 0
        val updatedSong = processLyricsUseCase.updatePromptWordCount(currentSong, nextWordCount)

        viewModelScope.launch {
            val settings = settingsRepository.current()
            songRepository.saveSong(updatedSong)
            syncedPrompter.loadSong(updatedSong, leadMs = settings.promptLeadMs.toLong())
            _uiState.update { ui ->
                if (ui is PerformUiState.Ready) {
                    ui.copy(state = ui.state.copy(song = updatedSong, isPreparingAudio = true))
                } else ui
            }
            promptAudioCache.prepare(updatedSong, settings.ttsSpeed)
            _uiState.update { ui ->
                if (ui is PerformUiState.Ready) {
                    ui.copy(state = ui.state.copy(isPreparingAudio = false))
                } else ui
            }
        }
    }

    private fun scheduleNextPrompt() {
        schedulerJob?.cancel()
        schedulerJob = viewModelScope.launch {
            while (true) {
                val scheduled = syncedPrompter.nextScheduledPrompt { promptAudioCache.durationMs(it) }
                if (scheduled == null) {
                    updateCountdown(seconds = null, bannerLabel = null)
                    return@launch
                }

                val banner = when {
                    scheduled.isIntro -> "Intro"
                    scheduled.isInstrumentalBreak -> "Instrumental / Solo"
                    else -> null
                }

                // Tick a live countdown while waiting (especially helpful during intros & guitar solos)
                while (true) {
                    val remainingMs = scheduled.fireTimeMs - System.currentTimeMillis()
                    if (remainingMs <= 0L) break

                    val remainingSec = ((remainingMs + 999L) / 1_000L).toInt()
                    val activeBanner = if (banner != null && remainingSec >= 2) banner else null
                    updateCountdown(
                        seconds = if (remainingSec >= 2) remainingSec else null,
                        bannerLabel = activeBanner
                    )
                    delay(minOf(remainingMs, 500L))
                }

                updateCountdown(seconds = null, bannerLabel = null)
                val event = syncedPrompter.onScheduledPromptDue(scheduled.targetLineIndex)
                syncUiFromPrompter()
                if (event != null) {
                    handlePromptEvent(event)
                }
                if (event is SyncedPromptEvent.SongFinished) {
                    return@launch
                }
            }
        }
    }

    private fun updateCountdown(seconds: Int?, bannerLabel: String?) {
        _uiState.update { ui ->
            if (ui is PerformUiState.Ready &&
                (ui.state.nextCueCountdownSec != seconds || ui.state.breakBannerLabel != bannerLabel)
            ) {
                ui.copy(
                    state = ui.state.copy(
                        nextCueCountdownSec = seconds,
                        breakBannerLabel = bannerLabel
                    )
                )
            } else ui
        }
    }

    private fun handlePromptEvent(event: SyncedPromptEvent) {
        when (event) {
            is SyncedPromptEvent.SpeakCue -> {
                promptedCount++
                promptAudioCache.playCue(event.targetLineIndex, event.cueText)
                diagnosticLogger.logPromptFired(
                    lineIndex = event.targetLineIndex,
                    promptText = event.cueText,
                    wordCount = event.cueText.split(Regex("\\s+")).size
                )
                _uiState.update { ui ->
                    if (ui is PerformUiState.Ready) {
                        ui.copy(
                            state = ui.state.copy(
                                lastPromptedLine = event.targetLineIndex
                            )
                        )
                    } else ui
                }
            }
            is SyncedPromptEvent.SongFinished -> {
                Log.i(TAG, "[SONG_FINISHED] prompted=$promptedCount")
                stop()
            }
        }
    }

    private fun syncUiFromPrompter(
        status: PerformanceStatus? = null,
        startTime: Long? = null
    ) {
        val snap = syncedPrompter.snapshot()
        _uiState.update { ui ->
            if (ui is PerformUiState.Ready) {
                ui.copy(
                    state = ui.state.copy(
                        status = status ?: ui.state.status,
                        currentLineIndex = snap.currentLineIndex,
                        mode = snap.mode,
                        tempoScale = snap.tempoScale,
                        startTime = startTime ?: ui.state.startTime
                    )
                )
            } else ui
        }
    }

    fun stop() {
        schedulerJob?.cancel()
        schedulerJob = null
        countInPlayer.stop()
        promptAudioCache.stop()
        audioRouter.exitPerformanceMode()
        diagnosticLogger.endSession()

        _uiState.update { ui ->
            if (ui is PerformUiState.Ready) {
                ui.copy(state = ui.state.copy(status = PerformanceStatus.Finished))
            } else ui
        }
    }

    fun nextSetlistSong() {
        if (setlistIndex + 1 >= setlistSongIds.size) return
        setlistIndex++
        loadSong(setlistSongIds[setlistIndex])
    }

    fun restart() {
        schedulerJob?.cancel()
        syncedPrompter.reset()
        val snap = syncedPrompter.snapshot()
        _uiState.update { ui ->
            if (ui is PerformUiState.Ready) {
                ui.copy(
                    state = PerformanceState.initial(ui.state.song).copy(
                        mode = snap.mode,
                        isPreparingAudio = false,
                        captureVolumeKeys = keyEventBus.captureVolumeKeys,
                        setlistPositionLabel = ui.state.setlistPositionLabel,
                        hasNextSongInSetlist = ui.state.hasNextSongInSetlist
                    )
                )
            } else ui
        }
    }

    override fun onCleared() {
        super.onCleared()
        keyEventBus.isPerformScreenActive = false
        schedulerJob?.cancel()
        countInPlayer.stop()
        promptAudioCache.stop()
        audioRouter.exitPerformanceMode()
    }
}

sealed interface PerformUiState {
    data object Loading : PerformUiState
    data class Ready(val state: PerformanceState) : PerformUiState
    data class Error(val message: String) : PerformUiState
}
