# CLAUDE.md — Lyric Prompter Project Guidelines

## Project Overview

**Lyric Prompter** is a native Android app for a guitarist playing casual parties and sing-alongs. Look up a song on LRCLIB, put in a Bluetooth earpiece, and hear the opening words of each upcoming line just before you need to sing it.

> **Pivot Note (December 2026):** Offline speech recognition (Vosk), fuzzy LCS tracking, and microphone permissions were removed. Singing over an acoustic guitar in a noisy room is hostile to speech ASR, and reactive triggering arrived too late. The app now uses **LRCLIB synced timestamps + pre-synthesised TTS audio + screen-tap / Bluetooth-button nudging**, with full manual fallback for unsynced songs.

## Architecture

MVVM with Jetpack Compose, Hilt, Room, and Coroutines/Flow.

```
com.lyricprompter/
├── di/                  # Hilt modules (AppModule, AudioModule, DatabaseModule, NetworkModule)
├── data/
│   ├── local/db/        # Room database, DAOs, entities, mappers
│   ├── remote/          # LRCLIB lyrics API, GetSongBPM API
│   └── repository/      # SongRepository, SetlistRepository, SettingsRepository
├── domain/
│   ├── model/           # Song, LyricLine (with startTimeMs), PerformanceState, AppSettings
│   └── usecase/         # ProcessLyricsUseCase (LRC timestamp parsing + prompt generation)
├── audio/
│   ├── tts/             # PromptSpeaker, PromptAudioCache (pre-synthesised WAV + SoundPool), CountInPlayer
│   └── routing/         # AudioRouter (Bluetooth A2DP routing, DND)
├── tracking/            # SyncedPrompter (pure-Kotlin synced timer, nudge/re-anchor, adaptive tempo, manual mode)
├── diagnostics/         # DiagnosticLogger
└── ui/
    ├── navigation/      # LyricPrompterNavHost
    ├── perform/         # PerformScreen, PerformViewModel, PerformKeyEventBus
    ├── add/             # AddSongScreen, AddSongViewModel
    ├── library/         # LibraryScreen, LibraryViewModel
    ├── song/            # SongDetailScreen, SongEditorScreen, SongViewModel
    ├── setlist/         # Setlist screens
    ├── settings/        # SettingsScreen, SettingsViewModel
    └── logs/            # SessionLogsScreen
```

## Key Domain Concepts

### `LyricLine`
- `index`: 0-based line index.
- `text`: Display text of the line (timestamps stripped).
- `startTimeMs`: Optional millisecond offset parsed from LRCLIB LRC format (`[mm:ss.xx]`). Stored inside the existing `lyricsJson` column (no Room migration needed).
- `promptText`: Opening N words of the **next** line (default 4 words for new songs; 0 = full line).
- `hasPromptMarker`: When any line uses `//`, only marked lines prompt; otherwise every line prompts.

### `SyncedPrompter` (`tracking/SyncedPrompter.kt`)
Pure-Kotlin state machine + timing calculator (unit-tested without Android dependencies):
- **Auto mode** (when song has `startTimeMs` timestamps): computes the fire time for each upcoming line `i` as:
  `clockOrigin + (line[i].startTimeMs - anchorTimestampMs) / tempoScale - promptDurationMs - leadMs`
- **Nudge / Advance**: Immediately fires the next line's prompt and re-anchors `clockOrigin`. Consecutive nudges in the same direction gently adjust `tempoScale` (`0.75x..1.35x`).
- **Step Back (`previous`)**: Steps back 1 line and re-anchors (e.g., repeating a chorus).
- **Pause / Resume**: Freezes the timer without losing position.
- **Manual mode**: Timer disabled; every tap/key event speaks the next line immediately.

### `PromptAudioCache` (`audio/tts/PromptAudioCache.kt`)
- Pre-synthesises each line's prompt text to WAV files in `cacheDir` via `TextToSpeech.synthesizeToFile()`.
- Reads exact WAV durations from headers and loads clips into `SoundPool` (`USAGE_MEDIA` / `CONTENT_TYPE_SPEECH`) for ~20 ms latency over Bluetooth A2DP.
- Falls back gracefully to live `PromptSpeaker.speak()` if a clip isn't cached.

### Hardware Trigger (`PerformKeyEventBus` + `MainActivity`)
- `MainActivity.dispatchKeyEvent` forwards hardware key presses when `PerformScreen` is active.
- Advance/Nudge: `PAGE_DOWN`, `DPAD_RIGHT`, `DPAD_DOWN`, `ENTER`, and optionally `VOLUME_UP` (for \$10 Bluetooth camera shutter / finger-ring remotes).
- Previous/Repeat: `PAGE_UP`, `DPAD_LEFT`, `DPAD_UP`, and optionally `VOLUME_DOWN`.

## Coding & Testing Conventions

- Immutable `data class` models, `sealed interface` for UI/performance state, `StateFlow` + `collectAsStateWithLifecycle()`.
- Keep `SyncedPrompter` and `ProcessLyricsUseCase` pure Kotlin so `./gradlew testDebugUnitTest` runs fast on JVM.
- No `RECORD_AUDIO` or Vosk dependencies.

## Verification

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```
