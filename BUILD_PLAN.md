# Lyric Prompter — Build Plan

> **Pivot Summary (December 2026):** Removed Vosk offline speech recognition, the 40 MB acoustic model, fuzzy LCS tracking, and microphone permissions. Pivoted to **LRCLIB synced-lyrics pacing + pre-synthesised TTS prompts + screen-tap & Bluetooth-button nudging** for casual guitar sing-alongs.

## Phase 1: Core Pivot (Implemented)

- [x] **Remove Vosk & obsolete docs/code**
  - Removed `vosk-android`, `VoskEngine`, bundled `vosk-model-small-en-us` assets, `FuzzyMatcher`, `PositionTracker`, `PromptTrigger`, `RECORD_AUDIO` permission, and obsolete Vosk/gig-alignment specs.
- [x] **Preserve LRCLIB synced timestamps**
  - Added nullable `startTimeMs: Long?` to `LyricLine` (JSON-compatible, no DB migration).
  - Updated `LyricsSearchService` to prefer `syncedLyrics` and expose `hasSyncedLyrics` on search results.
  - Updated `ProcessLyricsUseCase` to parse `[mm:ss.xx]` LRC timestamps and default to 4-word cues for new songs.
- [x] **Pre-synthesised prompt audio (`PromptAudioCache`)**
  - Pre-renders each line's prompt WAV via `TextToSpeech.synthesizeToFile()` at song load.
  - Loads into `SoundPool` (`USAGE_MEDIA` / `CONTENT_TYPE_SPEECH`) with exact WAV duration lookup and live-TTS fallback.
- [x] **Synced timer & manual controller (`SyncedPrompter`)**
  - Predictive scheduling using `startTimeMs - promptDurationMs - leadMs` scaled by `tempoScale`.
  - Tap/button nudge re-anchors the clock and gently adapts `tempoScale` after consecutive same-direction nudges.
  - Step-back (`previous`), Pause/Resume, and pure Manual mode.
  - Unit tests covering scheduling, nudging, tempo adaptation, step-back, and manual mode.
- [x] **Hardware Bluetooth trigger & updated Perform UI**
  - `MainActivity.dispatchKeyEvent` → `PerformKeyEventBus` supporting Bluetooth shutter/ring remotes (optional Volume Up/Down capture) and page-turner pedals.
  - Updated `PerformScreen` (removed mic permission gate, added Auto/Manual toggle, Pause/Resume, `-1` step-back, Volume-trigger toggle, tempo indicator).

## Phase 2: Party-Speed Polish

- [x] **Home-screen "Search online" shortcut** — typing a song not in your library jumps straight to LRCLIB search.
- [x] **Synced badge in Add Song search results** — visually highlights which LRCLIB hits have synced timestamps.
- [x] **Clean up obsolete settings/editor fields** — removed `Trigger %`, `Default Cooldown`, and `Use Phone Mic` from `SettingsScreen` and `SongEditorScreen`.
- [x] **Lead-time tuning slider** — exposed `Prompt Lead Time` (`0.3s–2.5s`, default `1.0s`) in Settings.
- [x] **Intro timer, Instrumental/Solo banner, scrolling karaoke lyrics, visual metronome & Major/Minor key picker**.
- [ ] **One-tap "Play Now" from Add Song** — optional shortcut to jump straight from LRCLIB search result to `PerformScreen`.
- [ ] **Bluetooth steering-wheel media button keys** — map `MEDIA_NEXT` / `MEDIA_PREVIOUS` once a pickguard button is chosen.
