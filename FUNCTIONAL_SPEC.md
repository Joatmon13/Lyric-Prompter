# Lyric Prompter — Functional Specification

Revision: December 2026 (Party & Sing-Along Pivot).

> **Pivot Note:** Earlier revisions targeted solo pub gigs using Vosk voice recognition and later Wear OS + rehearsal audio alignment. In reality, this app is for casual parties and sing-alongs: someone asks *"Do you know Old Man by Neil Young?"*, you know how to play it on guitar, and you just need the opening words of each line whispered in an earpiece so you don't get stuck after verse one. Vosk and all microphone/alignment complexity have been removed in favour of LRCLIB synced timestamps, pre-synthesised prompts, and instant tap/Bluetooth-button nudging.

## Core User Journey ("Old Man at a Party")

1. Open app → **Add Song** → search `"Old Man Neil Young"`.
2. LRCLIB results show a **Synced** badge where line timestamps are available.
3. Tap result → imports lyrics (preserving `[mm:ss.xx]` timestamps) → jump straight to **Perform** (or Song Detail).
4. Pop in Bluetooth earpiece → tap **Start** as you begin line 1.
5. **Auto mode (synced songs):** The app whispers the first ~4 words of each upcoming line into your earpiece ~1 second before it is due, accounting for prompt audio length.
6. **Nudge / Re-sync:** If you speed up, slow down, or stretch a break, tap the screen or click a Bluetooth finger-ring/shutter button. The app immediately whispers the next line, re-anchors the clock, and gently adapts tempo if you nudge consistently early/late.
7. **Repeat chorus / Step back:** Tap **-1** (or Volume Down / Page Up) to step back a line and re-anchor.
8. **Manual mode (unsynced songs or by toggle):** No timer runs—every tap or Bluetooth click immediately whispers the next line.

## Modes & Controls

| Control | Action |
|---|---|
| Tap lyrics area | Advance / Nudge next line |
| Bluetooth trigger (`Page Down`, `Right`, `Down`, `Enter`, optional `Vol Up`) | Advance / Nudge next line |
| `-1` button or `Page Up`, `Left`, `Up`, optional `Vol Down` | Previous line (repeat chorus) |
| Pause / Resume button | Freeze/resume synced timer |
| Auto / Manual toggle | Switch between synced timer and pure on-demand prompting |
| Volume-key capture toggle | Opt-in to capture `Vol Up`/`Vol Down` from Bluetooth camera-shutter remotes |

## Non-Functional Goals

- **Zero mic / zero noise sensitivity:** Works in a loud living room with 10 people singing along.
- **Instant cues:** Pre-synthesised prompt playback (< 100 ms to audio start on phone output).
- **Fast cold-start:** Search to playing a brand-new song in under 15 seconds.
- **Offline playback:** Once imported, songs and timestamps live locally in Room.
