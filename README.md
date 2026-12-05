# Lyric Prompter

A native Android app for casual guitarists playing parties and sing-alongs. Look up a song's lyrics in seconds, pop in a Bluetooth earpiece, and get whispered cues for the opening words of each upcoming line—just before you need them.

## Architecture Pivot (December 2026)

This project originally tried to track singing live with offline speech recognition (Vosk + fuzzy LCS matching). In practice, singing over an acoustic guitar in a noisy room proved fundamentally unreliable for speech ASR, and reactive triggering landed prompts too late.

We pivoted to a simpler, noise-immune design tailored to casual sing-alongs:
- **Synced-Lyrics Timer**: Keeps line-by-line `[mm:ss.xx]` timestamps from LRCLIB and schedules prompts ahead of each upcoming line.
- **Pre-Synthesised Audio**: Pre-renders each line's 3–4 word cue at song load so playback over Bluetooth A2DP is instant (~20 ms) and duration-aware.
- **Tap / Bluetooth Button Nudge**: Tap the screen or click a cheap Bluetooth shutter/finger-ring remote (or page-turner pedal) to re-anchor the timer, adapt tempo, step back for a repeated chorus, or drive the song completely manually.
- **No microphone required**: Vosk, the 40 MB bundled acoustic model, and `RECORD_AUDIO` permission have been removed.

## Features

- Fast lyrics lookup via [LRCLIB](https://lrclib.net) with synced timestamp preservation
- Auto-paced prompting (when synced timestamps exist) + Manual-only mode
- Pre-synthesised TTS prompts over Bluetooth A2DP earpiece
- Hardware trigger support (Bluetooth camera shutter / finger-ring remotes, page-turner pedals)
- Adaptive tempo scaling when nudging ahead/behind
- Song library & setlists (Room)

## Tech Stack

- Kotlin + Jetpack Compose + Material 3
- MVVM + Hilt + Coroutines/Flow
- Room (local DB) + DataStore (preferences)
- Retrofit + Gson (LRCLIB, GetSongBPM)
- Android `TextToSpeech` + `SoundPool` (pre-synthesised audio cues)

## Docs

- [BUILD_PLAN.md](BUILD_PLAN.md) — Current build plan and remaining polish items
- [FUNCTIONAL_SPEC.md](FUNCTIONAL_SPEC.md) — Target user, journeys, and requirements
- [CLAUDE.md](CLAUDE.md) — Codebase architecture and conventions

## License

Apache License 2.0 — See LICENSE file for details.
