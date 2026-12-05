package com.lyricprompter.ui.perform

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lyricprompter.R
import com.lyricprompter.domain.model.PerformanceStatus
import com.lyricprompter.tracking.PrompterMode
import com.lyricprompter.ui.theme.PerformanceAccent
import com.lyricprompter.ui.theme.PerformanceBackground
import com.lyricprompter.ui.theme.PerformanceCountIn
import com.lyricprompter.ui.theme.PerformanceListening
import com.lyricprompter.ui.theme.PerformanceReady
import com.lyricprompter.ui.theme.PerformanceText
import com.lyricprompter.ui.theme.PerformanceTypography
import kotlin.math.roundToInt

@Composable
fun PerformScreen(
    songId: String,
    modifier: Modifier = Modifier,
    viewModel: PerformViewModel = hiltViewModel(),
    onBackClick: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Keep screen on and enable hardware key capture while on PerformScreen
    DisposableEffect(Unit) {
        val activity = context as? Activity
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        viewModel.setScreenActive(true)
        onDispose {
            viewModel.setScreenActive(false)
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val isBluetoothConnected = remember {
        mutableStateOf(checkBluetoothConnected(context))
    }

    var volumePercent by remember { mutableStateOf(getVolumePercent(context)) }

    DisposableEffect(context) {
        val volumeReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                    volumePercent = getVolumePercent(context)
                }
            }
        }
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        context.registerReceiver(volumeReceiver, filter)
        onDispose {
            context.unregisterReceiver(volumeReceiver)
        }
    }

    BackHandler {
        viewModel.stop()
        onBackClick()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PerformanceBackground)
            .statusBarsPadding()
    ) {
        when (val state = uiState) {
            is PerformUiState.Loading -> LoadingContent()
            is PerformUiState.Error -> ErrorContent(
                message = state.message,
                onBackClick = onBackClick
            )
            is PerformUiState.Ready -> PerformContent(
                state = state,
                isBluetoothConnected = isBluetoothConnected.value,
                volumePercent = volumePercent,
                onStart = viewModel::start,
                onStop = {
                    viewModel.stop()
                    onBackClick()
                },
                onRestart = viewModel::restart,
                onAdvance = viewModel::advanceManually,
                onStepBack = viewModel::stepBack,
                onTogglePause = viewModel::togglePause,
                onToggleMode = viewModel::toggleMode,
                onTogglePromptLength = viewModel::togglePromptLength,
                onToggleVolumeCapture = viewModel::toggleVolumeKeyCapture,
                onNextSong = viewModel::nextSetlistSong,
                onBackClick = {
                    viewModel.stop()
                    onBackClick()
                }
            )
        }
    }
}

@Composable
private fun LoadingContent() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = PerformanceAccent)
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.loading),
                style = PerformanceTypography.status,
                color = PerformanceText
            )
        }
    }
}

@Composable
private fun ErrorContent(message: String, onBackClick: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.error),
                style = PerformanceTypography.status,
                color = PerformanceAccent
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = PerformanceTypography.status,
                color = PerformanceText
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onBackClick) {
                Text(stringResource(R.string.close))
            }
        }
    }
}

@Composable
private fun PerformContent(
    state: PerformUiState.Ready,
    isBluetoothConnected: Boolean,
    volumePercent: Int,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onAdvance: () -> Unit,
    onStepBack: () -> Unit,
    onTogglePause: () -> Unit,
    onToggleMode: () -> Unit,
    onTogglePromptLength: () -> Unit,
    onToggleVolumeCapture: () -> Unit,
    onNextSong: () -> Unit,
    onBackClick: () -> Unit
) {
    val perf = state.state
    val song = perf.song
    val isActive = perf.status is PerformanceStatus.Playing || perf.status is PerformanceStatus.Paused

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBackClick) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = PerformanceText
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = song.title,
                        style = PerformanceTypography.status,
                        color = PerformanceText
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        song.displayKey?.let { key ->
                            Text(
                                text = key,
                                style = PerformanceTypography.songKey,
                                color = PerformanceAccent
                            )
                        }
                        perf.setlistPositionLabel?.let { pos ->
                            Text(
                                text = pos,
                                style = PerformanceTypography.status,
                                color = PerformanceText.copy(alpha = 0.6f)
                            )
                        }
                    }
                }

                if (perf.hasNextSongInSetlist) {
                    OutlinedButton(onClick = onNextSong) {
                        Text("Next", color = PerformanceText)
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }
            }

            // Mode & trigger pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val modeLabel = when {
                    !song.hasSyncedTimestamps -> "Manual (unsynced)"
                    perf.mode == PrompterMode.AUTO -> {
                        val pct = (perf.tempoScale * 100).roundToInt()
                        if (pct == 100) "Auto Sync" else "Auto Sync (${pct}%)"
                    }
                    else -> "Manual"
                }
                FilterChip(
                    selected = perf.mode == PrompterMode.AUTO,
                    onClick = onToggleMode,
                    enabled = song.hasSyncedTimestamps,
                    label = { Text(modeLabel) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PerformanceListening.copy(alpha = 0.25f),
                        selectedLabelColor = PerformanceListening,
                        labelColor = PerformanceText.copy(alpha = 0.8f)
                    )
                )

                FilterChip(
                    selected = song.promptWordCount == 0,
                    onClick = onTogglePromptLength,
                    label = { Text(if (song.promptWordCount == 0) "Full Line" else "${song.promptWordCount} Words") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PerformanceAccent.copy(alpha = 0.25f),
                        selectedLabelColor = PerformanceAccent,
                        labelColor = PerformanceText.copy(alpha = 0.8f)
                    )
                )

                FilterChip(
                    selected = perf.captureVolumeKeys,
                    onClick = onToggleVolumeCapture,
                    label = { Text(if (perf.captureVolumeKeys) "BT Button" else "Pedal") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PerformanceAccent.copy(alpha = 0.25f),
                        selectedLabelColor = PerformanceAccent,
                        labelColor = PerformanceText.copy(alpha = 0.8f)
                    )
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Main lyrics tap area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(
                        if (isActive) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onAdvance
                            )
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = perf.status,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "status"
                ) { status ->
                    when (status) {
                        is PerformanceStatus.Ready -> ReadyContent(
                            isPreparingAudio = perf.isPreparingAudio,
                            onStart = onStart
                        )
                        is PerformanceStatus.CountIn -> CountInContent(
                            currentBar = status.currentBar,
                            totalBars = status.totalBars,
                            currentBeatInBar = status.currentBeatInBar,
                            beatsPerBar = status.beatsPerBar,
                            barsRemaining = status.barsRemaining
                        )
                        is PerformanceStatus.Playing, is PerformanceStatus.Paused -> PlayingContent(
                            lines = song.lines.map { it.text },
                            currentLineIndex = perf.currentLineIndex,
                            isPaused = status is PerformanceStatus.Paused,
                            nextCueCountdownSec = perf.nextCueCountdownSec,
                            breakBannerLabel = perf.breakBannerLabel,
                            bpm = song.bpm,
                            beatsPerBar = song.beatsPerBar,
                            tempoScale = perf.tempoScale,
                            onAdvance = onAdvance
                        )
                        is PerformanceStatus.Finished -> FinishedContent(
                            hasNextSong = perf.hasNextSongInSetlist,
                            onNextSong = onNextSong,
                            onRestart = onRestart,
                            onClose = onStop
                        )
                    }
                }
            }

            // Bottom area
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BluetoothIndicator(isConnected = isBluetoothConnected)

                if (isActive) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.perform_tap_to_advance),
                        style = PerformanceTypography.status,
                        color = PerformanceText.copy(alpha = 0.5f)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(onClick = onStepBack) {
                            Text("-1 Line", color = PerformanceText)
                        }
                        if (perf.mode == PrompterMode.AUTO) {
                            OutlinedButton(onClick = onTogglePause) {
                                Text(
                                    text = if (perf.status is PerformanceStatus.Paused) "Resume" else "Pause",
                                    color = PerformanceText
                                )
                            }
                        }
                        Button(
                            onClick = onStop,
                            colors = ButtonDefaults.buttonColors(containerColor = PerformanceAccent)
                        ) {
                            Text(stringResource(R.string.perform_stop))
                        }
                    }
                }
            }
        }

        // Volume bar on right edge
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 8.dp)
        ) {
            VolumeIndicator(volumePercent = volumePercent)
        }
    }
}

@Composable
private fun ReadyContent(isPreparingAudio: Boolean, onStart: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = if (isPreparingAudio) "Preparing cues..." else stringResource(R.string.perform_ready),
            style = PerformanceTypography.status,
            color = PerformanceReady
        )
        Spacer(modifier = Modifier.height(32.dp))
        Button(
            onClick = onStart,
            colors = ButtonDefaults.buttonColors(containerColor = PerformanceReady),
            modifier = Modifier.size(120.dp)
        ) {
            Icon(
                Icons.Default.PlayArrow,
                contentDescription = stringResource(R.string.perform_start),
                modifier = Modifier.size(48.dp)
            )
        }
    }
}

@Composable
private fun PlayingContent(
    lines: List<String>,
    currentLineIndex: Int,
    isPaused: Boolean,
    nextCueCountdownSec: Int? = null,
    breakBannerLabel: String? = null,
    bpm: Int? = null,
    beatsPerBar: Int = 4,
    tempoScale: Float = 1.0f,
    onAdvance: () -> Unit = {}
) {
    val listState = rememberLazyListState()
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val activeFontSize = if (isTablet) 44.sp else 30.sp
    val activeLineHeight = if (isTablet) 54.sp else 38.sp
    val upcomingFontSize = if (isTablet) 28.sp else 20.sp
    val upcomingLineHeight = if (isTablet) 36.sp else 26.sp

    LaunchedEffect(currentLineIndex) {
        if (lines.isNotEmpty()) {
            val target = currentLineIndex.coerceIn(0, lines.lastIndex)
            listState.animateScrollToItem(index = target, scrollOffset = -40)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Silent visual metronome (shown when song has a BPM)
        if (bpm != null && bpm > 0) {
            VisualMetronomeBar(
                bpm = bpm,
                beatsPerBar = beatsPerBar,
                tempoScale = tempoScale,
                isPaused = isPaused
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        // Status / countdown line
        Text(
            text = when {
                isPaused -> "Paused — Line ${currentLineIndex + 1} of ${lines.size}"
                breakBannerLabel != null && nextCueCountdownSec != null ->
                    "$breakBannerLabel  •  Next cue in ${nextCueCountdownSec}s"
                nextCueCountdownSec != null ->
                    "Line ${currentLineIndex + 1} of ${lines.size}  •  Next cue in ${nextCueCountdownSec}s"
                else -> stringResource(R.string.perform_line_of, currentLineIndex + 1, lines.size)
            },
            style = PerformanceTypography.status,
            color = when {
                isPaused -> PerformanceAccent
                breakBannerLabel != null -> PerformanceCountIn
                else -> PerformanceListening
            }
        )

        // Prominent pill banner during Intro or Instrumental / Solo breaks
        if (breakBannerLabel != null && nextCueCountdownSec != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .background(
                        color = PerformanceCountIn.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(20.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "$breakBannerLabel (${nextCueCountdownSec}s) — tap to skip",
                    style = PerformanceTypography.status,
                    color = PerformanceCountIn
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Scrolling karaoke-style lyric list (active line highlighted, next lines dimmed below)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onAdvance
                ),
            contentPadding = PaddingValues(top = 24.dp, bottom = 140.dp, start = 12.dp, end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTablet) 24.dp else 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            itemsIndexed(lines) { index, lineText ->
                val isIntroWaiting = breakBannerLabel == "Intro"
                val isActive = !isIntroWaiting && index == currentLineIndex
                val isNext = (isIntroWaiting && index == 0) || (!isIntroWaiting && index == currentLineIndex + 1)
                val isPast = !isIntroWaiting && index < currentLineIndex

                val textColor = when {
                    isActive -> PerformanceText
                    isNext -> PerformanceText.copy(alpha = 0.65f)
                    isPast -> PerformanceText.copy(alpha = 0.18f)
                    else -> PerformanceText.copy(alpha = 0.35f)
                }

                Text(
                    text = lineText,
                    fontSize = if (isActive) activeFontSize else upcomingFontSize,
                    lineHeight = if (isActive) activeLineHeight else upcomingLineHeight,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                    color = textColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun VisualMetronomeBar(
    bpm: Int,
    beatsPerBar: Int,
    tempoScale: Float,
    isPaused: Boolean
) {
    val effectiveBpm = (bpm * tempoScale).roundToInt().coerceIn(30, 260)
    val intervalMs = (60_000L / effectiveBpm).coerceIn(200L, 2_000L)
    val totalBeats = beatsPerBar.coerceIn(2, 8)
    var currentBeat by remember { mutableStateOf(0) }

    LaunchedEffect(intervalMs, totalBeats, isPaused) {
        if (isPaused) return@LaunchedEffect
        while (true) {
            delay(intervalMs)
            currentBeat = (currentBeat + 1) % totalBeats
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(totalBeats) { beat ->
            val isActive = !isPaused && beat == currentBeat
            val isDownbeat = beat == 0
            val dotSize = when {
                isActive && isDownbeat -> 16.dp
                isActive -> 13.dp
                isDownbeat -> 11.dp
                else -> 9.dp
            }
            val dotColor = when {
                isActive && isDownbeat -> PerformanceAccent
                isActive -> PerformanceListening
                else -> PerformanceText.copy(alpha = 0.22f)
            }
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .background(color = dotColor, shape = CircleShape)
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = "$effectiveBpm BPM",
            style = PerformanceTypography.status,
            color = PerformanceText.copy(alpha = 0.55f)
        )
    }
}

@Composable
private fun CountInContent(
    currentBar: Int,
    totalBars: Int,
    currentBeatInBar: Int,
    beatsPerBar: Int,
    barsRemaining: Int
) {
    val totalBeats = totalBars * beatsPerBar
    val currentBeatPosition = (currentBar - 1) * beatsPerBar + currentBeatInBar
    val progress = currentBeatPosition.toFloat() / totalBeats.toFloat()
    val beatWords = listOf("one", "two", "three", "four", "five", "six", "seven", "eight")

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = barsRemaining.toString(),
            style = PerformanceTypography.countDown,
            color = PerformanceCountIn
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(vertical = 24.dp)
        ) {
            repeat(beatsPerBar) { beatIndex ->
                val beatNumber = beatIndex + 1
                val isCurrentBeat = beatNumber == currentBeatInBar
                val isPastBeat = beatNumber < currentBeatInBar
                val isDownbeat = beatNumber == 1
                val beatWord = beatWords.getOrElse(beatIndex) { beatNumber.toString() }

                val infiniteTransition = rememberInfiniteTransition(label = "beat_$beatNumber")
                val scale by infiniteTransition.animateFloat(
                    initialValue = 1f,
                    targetValue = if (isCurrentBeat) 1.3f else 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 150),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "beat_scale_$beatNumber"
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size((if (isDownbeat) 56.dp else 44.dp) * (if (isCurrentBeat) scale else 1f))
                            .background(
                                color = when {
                                    isCurrentBeat -> PerformanceCountIn
                                    isPastBeat -> PerformanceAccent.copy(alpha = 0.6f)
                                    else -> PerformanceText.copy(alpha = 0.2f)
                                },
                                shape = CircleShape
                            )
                    ) {
                        Text(
                            text = beatNumber.toString(),
                            style = PerformanceTypography.status,
                            color = if (isCurrentBeat || isPastBeat) PerformanceBackground else PerformanceText.copy(alpha = 0.5f)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = beatWord,
                        style = PerformanceTypography.nextLine,
                        color = when {
                            isCurrentBeat -> PerformanceCountIn
                            isPastBeat -> PerformanceAccent.copy(alpha = 0.6f)
                            else -> PerformanceText.copy(alpha = 0.3f)
                        }
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.7f)
                .height(8.dp)
                .background(PerformanceText.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(8.dp)
                    .background(PerformanceCountIn, RoundedCornerShape(4.dp))
            )
        }
    }
}

@Composable
private fun FinishedContent(
    hasNextSong: Boolean,
    onNextSong: () -> Unit,
    onRestart: () -> Unit,
    onClose: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.perform_finished),
            style = PerformanceTypography.currentLine,
            color = PerformanceReady
        )
        Spacer(modifier = Modifier.height(32.dp))
        if (hasNextSong) {
            Button(
                onClick = onNextSong,
                colors = ButtonDefaults.buttonColors(containerColor = PerformanceReady)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Next Song")
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(
                onClick = onRestart,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (hasNextSong) PerformanceText.copy(alpha = 0.25f) else PerformanceReady
                )
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Play Again")
            }
            Button(
                onClick = onClose,
                colors = ButtonDefaults.buttonColors(containerColor = PerformanceText.copy(alpha = 0.3f))
            ) {
                Text(stringResource(R.string.close))
            }
        }
    }
}

@Composable
private fun BluetoothIndicator(isConnected: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(
                color = if (isConnected) PerformanceReady.copy(alpha = 0.15f) else PerformanceAccent.copy(alpha = 0.15f),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(
                    color = if (isConnected) PerformanceReady else PerformanceAccent,
                    shape = CircleShape
                )
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (isConnected) "Bluetooth Earpiece" else "Phone Speaker",
            style = PerformanceTypography.status,
            color = if (isConnected) PerformanceReady else PerformanceAccent
        )
    }
}

@Composable
private fun VolumeIndicator(volumePercent: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .width(6.dp)
                .height(100.dp)
                .background(PerformanceText.copy(alpha = 0.15f), RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height((volumePercent.coerceIn(0, 100)).dp)
                    .background(
                        color = if (volumePercent < 20) Color.Red else PerformanceAccent,
                        shape = RoundedCornerShape(3.dp)
                    )
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "$volumePercent%",
            style = PerformanceTypography.status,
            color = PerformanceText.copy(alpha = 0.5f)
        )
    }
}

private fun checkBluetoothConnected(context: Context): Boolean {
    return try {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { device ->
            device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                device.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
    } catch (_: Exception) {
        false
    }
}

private fun getVolumePercent(context: Context): Int {
    return try {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max > 0) (current * 100) / max else 0
    } catch (_: Exception) {
        0
    }
}
