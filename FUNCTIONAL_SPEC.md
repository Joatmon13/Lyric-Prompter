# Lyric Prompter - Functional Specification

Revision: November 2026. Supersedes the 2025 specification. See "Changes from the previous specification" at the end.

## Overview

Lyric Prompter is an Android app for a guitarist who plays and sings well but cannot reliably recall lyrics. During a performance it tracks where the performer is in the song and speaks the opening words of each prompted line into a Bluetooth earpiece, just before they are needed.

**Target user:** Paul. Plays by ear, knows the songs, gigs solo in pubs. Performs with a phone (Pixel 10), a Bluetooth earpiece, and a Pixel Watch 3 worn on the strumming wrist as the hands-free control. Uses a Bluetooth page-turner pedal for rehearsal at home, not on stage. This is a one-user app. Settings exist only where Paul has needed to change them.

**Stage setup assumed throughout:** the phone is clipped to the mic stand within about a metre of the guitar, screen facing Paul. Both hands are on the guitar for the whole song.

**Core value proposition:** The app follows the player. It never forces a tempo. It uses the best evidence available at the time, from an explicit advance on the watch, from the performer's own rehearsal recording, from recognised sung words, and from tempo, and it degrades gracefully when evidence is weak.

## Principles

1. **Something always works.** An explicit advance, a watch gesture on stage or a pedal press at home, always speaks the next prompt, regardless of what recognition is doing.
2. **Predict, do not react.** A prompt that arrives after the line has started is useless. The app estimates when the next line will start and speaks ahead of it.
3. **Every performance teaches the next.** Every session records audio and events locally. A song played cold tonight becomes a rehearsed song tomorrow.
4. **One tracker, many witnesses.** There is a single position estimate. Each input source adds evidence with a known reliability.
5. **Stage first.** Everything in performance mode must work in a dark, noisy pub, with both hands on the guitar, with no reading. Anything Paul must notice mid-song is signalled on the wrist, not the screen.

## Performance Modes

The app has one performance screen. Which evidence sources are active depends on what exists for the song.

### Rehearsed mode

Available when the song has a **reference recording** made in Rehearse mode. On stage the app aligns the live audio to the reference in real time, following the guitar and voice together. Because the reference carries line markers, the app knows where every line starts relative to the performance and schedules prompts ahead of them. Recognised words and tempo refine the estimate. A watch gesture overrides it.

This is the mode for the setlist. It is expected to be the reliable one, and it is gated by an alignment experiment before prompt scheduling is built on it (see Delivery Phases).

### Cold mode

Available for any song with lyrics, including a request just added from the bar. There is no reference. Position comes from recognised sung words plus a tempo estimate, and from any synced timestamps that came with the lyrics. Prompts will sometimes be late or missed. The watch gesture is expected to be used more often. Every cold performance is recorded, so the song can be promoted to rehearsed afterwards.

### Manual only

Not a separate mode. If the performer prefers, or if recognition is unavailable, the watch gesture alone drives the song in either mode, and the pedal does the same at home. Manual prompting with the pedal and on-screen controls is the first thing to ship. Manual prompting from the watch is the first thing that is stage-ready.

## User Journeys

### Journey 1: Adding a song

1. Library → Add Song → Search Online.
2. Types "Wonderwall Oasis". App searches LRCLIB, then Genius as fallback. Synced lyrics with timestamps are preferred when available and are kept with the song.
3. Selects the match. Lyrics shown for review. Paul fixes line breaks and removes section labels.
4. Metadata: BPM, time signature and original key fetched from GetSongBPM where available. Paul sets the perform key.
5. Saves. The song is now playable in Cold mode.

Alternative: paste lyrics from the clipboard or type them.

### Journey 2: Rehearsing a song (making the reference)

1. Song Detail → Rehearse.
2. Count-in plays if enabled for the song. Paul plays and sings the song through once at home, at the tempo he will gig it.
3. As each line starts he presses the pedal, or uses the watch gesture. Each press drops a line marker on the recording. If he misses one he carries on; markers can be fixed afterwards.
4. At the end the app shows the lyrics with a marker per line and flags any lines without one. Paul plays back around a flagged line and taps to place the marker. The app may propose markers from recognition for him to accept.
5. Saves. The song is now a rehearsed song and shows a badge in the library.

Rehearsal can be repeated. The most recent accepted take is the reference. Older takes are kept until deleted.

### Journey 3: Performing a rehearsed song

1. Setlist → Start, or Song Detail → Perform.
2. Earpiece in, watch on the strumming wrist with the companion app open. Taps Start on the phone, or uses the watch gesture.
3. The first line's prompt is spoken immediately, so Paul hears it before he plays. Count-in plays if enabled for the song.
4. Paul plays the intro, however long it is. The app follows the guitar against the reference and knows where line one starts.
5. Before each prompted line, the earpiece speaks its first few words. The watch gives a short buzz as each prompt is spoken, so a missed prompt is noticed.
6. If a prompt is wrong or missing, one watch gesture speaks the next line and realigns the tracker. A further gesture while that prompt is still being spoken, or within 1.5 seconds of it ending, steps forward again.
7. False start: a tap on the watch face restarts the song to Ready. This happens between attempts, not mid-song, so a touch is acceptable.
8. Song ends. The app detects the end from the reference, and loads the next setlist song to Ready. Nothing starts without an explicit Start or watch gesture.

### Journey 4: Playing a request cold

1. Someone asks for "Hallelujah". From the library, or from the running setlist screen, Quick Add → "Hallelujah Cohen". Lyrics imported. Under thirty seconds. If a setlist is running, the new song is inserted after the current one and the setlist resumes afterwards.
2. Taps Perform. The screen shows "Cold" so he knows to expect more manual advances.
3. The first line's prompt is spoken. Count-in plays if enabled. Paul plays.
4. Line one is anchored by the first watch gesture or by a confident word match, whichever comes first. From then on the app estimates when each line will start and speaks the next prompt ahead of it when it has a recent anchor.
5. When it has no recent anchor, it does nothing rather than guess, and the watch signals lost. Paul uses the gesture when he wants the next line.
6. Afterwards the session is in the song's history. Promoting it to a reference opens the Rehearsal Review screen with proposed markers for Paul to accept.

### Journey 5: Playing a setlist

1. Setlists → "Pub Gig December" → Start.
2. Songs load in order with their mode badge. The next song is prepared while the current one plays.
3. On-screen Next, or the watch's secondary gesture, moves to the next song. Previous and Skip are available on screen. The setlist can be reordered from its detail screen while it is running.

## Features

### F1: Song Library

- List of songs with title, artist, perform key, BPM, mode badge (Rehearsed, Rehearsed but stale, or Cold), setlist badges.
- Search by title or artist. Sort by title, artist, date added, last performed.
- Filter by setlist, by rehearsed, by cold.
- Tap for Song Detail. Long-press for quick Perform.

### F2: Add and Import Songs

Sources, in order of preference:

1. **Online search**: LRCLIB first, Genius fallback. When LRCLIB offers synced lyrics, store the per-line timestamps. These give the relative spacing of lines and seed the tempo model.
2. **Paste** from clipboard.
3. **Text file** import.

Processing on import:

- Split into lines. Strip section labels such as [Verse], [Chorus].
- Normalise words for recognition.
- Build each line's prompt text: the first N words of the line, where N is the song's Prompt Words setting.
- Preserve synced timestamps where present.

### F3: Song Editor

Lyrics editing with re-split, and these per-song settings:

| Setting | Default | Notes |
|---|---|---|
| BPM | From API or empty | 40 to 220 |
| Time signature | 4/4 | Common signatures |
| Original key, Perform key | From API or empty | |
| Count-in | Off | On for songs that start on the beat; off for free-time intros |
| Prompt Words | 4 | 2 to 8 |
| Prompt Lead | 1 beat | Gap between the end of the spoken prompt and the start of the line. The app works back from the prompt's audio duration to decide when to start speaking. |
| Prompt Which Lines | Every line | Every line, or only lines marked with `//` |

A line ending in `//` is a line Paul wants prompted. If any line in the song carries the marker, only marked lines are prompted. Useful for songs where only one verse gives trouble.

Editing lyrics, BPM or key after a reference exists marks the reference stale. The song still plays in Rehearsed mode, but the library badge and the perform screen show the staleness until the song is rehearsed again.

The `//N` cooldown notation from the previous spec is removed. Timing now comes from the tracker, not from per-line delays.

### F4: Rehearse Mode and Reference Recordings

- Records the phone microphone at 16 kHz mono while Paul performs the song at home. Watch motion data is recorded too whenever the watch is connected, whichever control places the markers.
- Pedal press or watch gesture during recording places a line marker. The marker is placed at the press time minus 250 ms for reaction latency, then snapped to the nearest detectable vocal onset. On-screen tap does the same.
- After recording: review screen with lyrics, marker per line, playback with scrub, tap to place or move a marker, flagged lines with no marker. Markers proposed by the app are shown distinctly and must be accepted.
- Save as the song's reference. Keep previous takes. Delete takes individually.
- Reference audio stays on the device. It is never uploaded.
- Storage shown per song and in Settings, with a clear-all option.

### F5: Performance Mode

Minimal screen, large type, dark background, large touch targets.

**Shown:**

- Song title and perform key.
- Mode badge: Rehearsed, Rehearsed (stale), or Cold.
- Status: Ready, Count-in, Playing, Finished.
- Current line, large. Next line, smaller.
- Confidence indicator, three states: following, unsure, lost.
- Earpiece connected indicator. Watch connected indicator.
- Stop. Next song and Previous song when in a setlist.

**Behaviour:**

1. Start: the first prompted line is spoken at once. Count-in plays if enabled. Tracker and session recording begin.
2. Playing: the tracker continuously estimates position and the time of the next line start. Each prompt is spoken so that it ends Prompt Lead before that start. A line is prompted at most once automatically.
3. Manual advance from the watch or pedal: speak the prompt for the line after the last prompted line, set the tracker's position to the start of that line with certainty, buzz the watch once. A manual advance always wins over the tracker's own estimate, even when the tracker is confident. If the tracker had run ahead, Previous steps it back.
4. Previous from the pedal or screen: step the last prompted line back by one and re-speak that prompt.
5. Restart: a tap on the watch face, or Stop then Again on the phone, returns the song to Ready, discards the tracker state and starts a fresh session recording. The abandoned session is kept.
6. End: detected when the reference end is reached, or when the last prompted line has passed and there has been no word evidence and no alignment progress for 12 seconds. Shows a short summary: lines prompted automatically, manual advances, duration. Offers Again, Next song, Done. Next song loads to Ready and waits.

**Audio:**

- Every line's prompt audio is synthesised when the song loads, so speaking a prompt is playback, not synthesis.
- Count-in and prompts go to the Bluetooth earpiece. If no earpiece is connected when a song is started, the phone speaker is used and the screen says so. If the earpiece drops during a song, prompts are not routed to the speaker, because the phone sits next to the vocal mic. The watch gives the lost signal and the screen keeps showing lines until the earpiece returns.
- Recognition and alignment use the phone's own microphone. The earpiece microphone is never used for recognition.
- The recogniser, the aligner and the session recorder share one microphone stream.
- The app requests audio focus and suppresses notification sounds for the duration.

### F6: Controls

Paul's hands are on the guitar throughout a performance, so the primary stage control is the watch on his strumming wrist. The pedal is for rehearsal and as a fallback.

**Watch companion app (Pixel Watch 3)**

- A small Wear OS app that stays in the foreground during a performance and forwards gestures to the phone.
- **Double pinch** is the primary gesture. It uses the Wear OS one-handed gesture framework, which on Wear OS 7 and later delivers the platform double-pinch gesture to the foreground app through the Compose for Wear OS `oneHandedGesture` modifier. No custom detection. Requires Wear OS 7 on the watch, which must be confirmed in the feasibility phase.
- **Guitar tap** is an experimental alternative, default off: a sharp strike of the hand on the guitar body, detected by the watch from its own motion sensors and distinguished from strumming by its sharpness and brevity. Sensitivity adjustable. A lockout after each detected tap prevents a double count. It is built only after the evaluation rig exists to measure its false-trigger rate, because a false advance on a rehearsed song that was tracking well is expensive.
- The chosen gesture maps to Next line. The platform's secondary gesture (wrist turn) maps to Next song in a setlist, or is ignored, as configured. A tap on the watch face is Restart.
- Haptics: one short buzz confirms an advance was received; one short buzz as each automatic prompt is spoken (can be turned off); two short buzzes on entering lost. The lost buzz is the primary lost signal, not the screen.
- The watch shows the current line number and the confidence state, nothing more.
- Battery: three hours in the foreground with at least 30 percent remaining.

**Fallback if the watch gesture is not viable:** the pedal returns to the stage. The feasibility phase decides this before any watch code is written.

**Pedal (rehearsal and fallback)**

A Bluetooth page-turner that presents as a keyboard. Keys are fixed:

| Action | Keys |
|---|---|
| Next line | Page Down, Right, Down |
| Previous line | Page Up, Left, Up |
| Start | Space, Enter |
| Stop | Space or Enter held for one second |

Key events must not move focus or scroll the lyrics view.

**On-screen**

Tap anywhere on the lyrics area is Next line. Swipe down is Previous line. Large-target fallbacks for when neither watch nor pedal is available.

### F7: Position Tracker

Functional description. Implementation is in the technical spec.

The tracker holds one estimate of the performer's position in the song, as the last prompted line, a predicted time for the next line start, and a confidence. It combines these evidence sources, each with a fixed reliability:

| Source | Available in | Reliability | Role |
|---|---|---|---|
| Manual advance (watch or pedal) | Both modes | Certain | Sets position directly |
| Reference alignment | Rehearsed | High | Primary position and timing |
| Recognised sung words | Both | Noisy | Primary in Cold, corrector in Rehearsed |
| Tempo and line spacing | Both | Prior | Predicts forward between other evidence |
| Synced lyric timestamps | Both, when present | Prior | Relative line spacing |

Required behaviour:

- Position moves backward only on an explicit Previous or Restart from the performer, never on recognition or alignment.
- Alignment may jump forward any distance when confident, which is how a dropped verse is handled. If alignment confidence falls while audio is still active, as when Paul extends an outro or adds a chorus, the tracker goes to unsure, then lost, and stops prompting.
- Repeated sections such as choruses are resolved by preferring the position nearest the current estimate.
- Confidence: following while evidence is arriving as predicted; unsure once one predicted line start has passed with no supporting evidence; lost once two have. A lost tracker does not speak prompts. It waits for a manual advance or strong evidence.
- Cold mode timing rule: the anchor is the time of the last confident line, from a manual advance or a strong word match. The next line start is the anchor plus the gap from synced timestamps, scaled by the observed ratio of performance time to timestamp time, when synced timestamps exist; otherwise the anchor plus a line duration estimated from BPM and syllable count. A prompt is spoken only when the anchor is within the last two lines.
- A prompt is scheduled from the predicted line start, the prompt audio's duration and Prompt Lead. If evidence later shows the line started earlier than predicted, the prompt is spoken immediately. If the line has clearly already started, the prompt is skipped and logged.
- Each line is prompted at most once automatically. Manual advances may repeat.

### F8: Setlists

- Create, rename, duplicate, delete. Add songs from a picker. Drag to reorder. Swipe to remove. Quick Add from the running setlist inserts after the current song.
- Each row shows title, artist, perform key, mode badge.
- Warns before a gig if any song in the setlist is Cold or stale.
- Start plays through in order. Next, Previous, Skip. Next song's reference, prompts and vocabulary are prepared while the current song plays. The next song never starts without an explicit Start or watch gesture.

### F9: Sessions and Review

- Every performance and rehearsal records 16 kHz mono audio plus its events: prompts spoken, manual advances, recognised words, alignment position, tracker confidence over time, and watch motion when connected. A three-hour gig is roughly 350 MB.
- Song Detail shows session history. Each session can be played back with the events overlaid, promoted to the reference, exported, or deleted.
- Promotion opens the Rehearsal Review screen with proposed markers placed at each manual advance time plus the prompt's remaining duration plus Prompt Lead, flagged as proposed and requiring acceptance, exactly like app-proposed markers in F4.
- Retention: keep the last five sessions per song. Rehearsal takes that are the current reference are always kept.
- Sessions can be exported as a bundle for offline analysis on a computer. This is the data that drives tuning of recognition, tracking and gesture detection, so the export format is stable.

### F10: Settings

| Setting | Default |
|---|---|
| Default Prompt Words | 4 |
| Default Prompt Lead | 1 beat |
| Prompt voice | System TTS default |
| Prompt speed | 1.0x |
| Watch gesture | Double pinch |
| Guitar tap sensitivity | Medium, only shown when guitar tap is selected |
| Watch buzz on prompt | On |
| Reference storage summary and clear | |
| Keep screen on in performance | On |

The app is always dark.

## Screen Inventory

| Screen | Purpose |
|---|---|
| S1 Library | Song list, search, filters, Quick Add, recent songs |
| S2 Song Detail | Metadata, mode badge, lyrics preview, Perform, Rehearse, Edit, Sessions |
| S3 Song Editor | Lyrics and per-song settings |
| S4 Add Song | Search, paste, file import |
| S5 Perform | As F5 |
| S6 Rehearse | Recording with live marker placement |
| S7 Rehearsal Review | Marker editing and playback, save as reference |
| S8 Sessions | History for a song, playback, promote, export |
| S9 Setlist List | All setlists |
| S10 Setlist Detail | Ordered songs, reorder, start, Quick Add while running |
| S11 Settings | As F10 |
| W1 Watch | Current line number, confidence, gesture capture, haptics, Restart |

## Non-Functional Requirements

### Timing

All latencies are measured at the phone's audio output. The earpiece adds its own fixed Bluetooth latency, which Prompt Lead absorbs.

- Pedal press to prompt audio starting: under 150 ms.
- Watch gesture to prompt audio starting: under 400 ms, including the watch-to-phone hop.
- On time, both modes: the prompt audio ends before the line starts and begins no earlier than twice Prompt Lead plus the prompt's duration before it.
- Rehearsed mode: at least 95 percent of prompted lines on time, measured on the evaluation set.
- Song load to ready, including reference, synthesised prompts and recogniser: under 3 seconds.

### Reliability

- The evaluation set includes at least three gig recordings, and every metric is reported separately for home and gig material.
- The tracker never gets stuck. Lost is a legitimate state that the performer can feel on the wrist and resolve with one gesture.
- Guitar tap, if enabled: fewer than one false advance per ten songs during normal strumming at the chosen sensitivity, measured on the evaluation recordings.
- Loss of the earpiece, watch, pedal or microphone is shown on screen, signalled on the watch where possible, and the session continues with what remains.

### Usability

- Performance screen usable in the dark at arm's length.
- From launch to performing a library song: two taps.
- From request to performing a new song: under 30 seconds.
- No hand leaves the guitar to control the app during a song.

### Privacy

- All recognition, alignment and recordings are on-device.
- Lyrics and recordings stay local. Online access only for search, initiated by the user.
- No analytics or tracking.

### Platform

- Android. Performance phone is a Pixel 10. Control is a Pixel Watch 3. No other devices are supported, so the minimum SDK is whatever the Pixel 10 ships with, and the watch app targets Wear OS 7.

## Evaluation

Progress is measured on recordings, not on feelings after a gig.

- An evaluation set of recordings of Paul singing and playing, with hand-checked line start times. Rehearsal recordings and gig sessions feed this set. Watch motion data is captured alongside audio in the same sessions so gesture detection can be evaluated on the same material.
- For each candidate recogniser, aligner and tracker, run the recordings through the exact pipeline the app uses and report: percentage of lines prompted on time, percentage late, percentage missed, percentage wrong line, manual advances that would have been needed, and time spent lost.
- A change to recognition, alignment, tracking or gesture detection is accepted only if it improves these numbers on the set.

## Delivery Phases

0. **Feasibility, no code.** Two questions with written answers. Is the watch on Wear OS 7, and does the one-handed gesture API deliver double pinch to a foreground third-party app on it? Can Paul double-pinch on the strumming wrist while playing with his usual pick grip, tested by opening a gesture-enabled app such as Spotify on the watch and playing through a song? If either answer is no, the pedal returns to the stage and guitar tap moves up the order.
1. **Manual first.** Pedal and on-screen advance driving pre-synthesised prompts in the existing app. Session recording. Usable at home immediately and at a gig in a pinch.
2. **Watch companion.** Wear OS app with double pinch, haptics, Restart and the phone link. Stage-ready with manual control only.
3. **Evaluation rig, rehearsal and the alignment experiment.** Rehearse mode, reference recordings with markers, session export with watch motion, the offline evaluation harness. Then: align at least three gig recordings to their rehearsal references offline and report median and 90th percentile line-start error. Gate: 90 percent of lines within 500 ms. Guitar tap detection is evaluated on the same recordings and built only if it meets its false-trigger target.
4. **Rehearsed mode tracking.** Only if the alignment gate passes. Live alignment to the reference, predictive prompt scheduling, confidence and haptics.
5. **Cold mode tracking.** Streaming recogniser chosen on the evaluation set, word evidence and tempo prior in the tracker, synced-timestamp seeding.
6. **Setlist polish.** Next-song preparation, mid-gig Quick Add and reorder, storage management.

## Out of Scope

- iOS.
- Cloud sync or backup.
- Chord charts.
- Multiple users.
- Harmony parts.
- Streaming-service integration.
- Watches other than Wear OS.
- Medleys. Enter each song in the setlist and use Next song.
- A large-type tablet display. Possible later as a dumb client over Bluetooth or a phone hotspot that receives only line index and confidence. Not in this revision.

## Success Criteria

1. **Baseline works at the next gig:** with the stage control alone, every advance speaks the right line within the stated latency, and no hand leaves the guitar.
2. **Rehearsed songs run hands-free:** across a rehearsed setlist, fewer than one manual advance per song on average, with prompts on time by the evaluation definition.
3. **Cold songs are still usable:** a newly added song can be performed with prompts, with the stage control covering what recognition misses, and the session can be promoted to a reference afterwards.
4. **Follows the player:** no tempo is ever imposed. Rubato, pauses, extended intros and dropped verses do not break tracking.
5. **Pub-ready:** works in a real acoustic gig environment with the performer's own guitar in the microphone, measured on gig recordings.

## Changes from the Previous Specification

- "No pedals, no tablet" is removed. A Pixel Watch on the strumming wrist is the stage control. A Bluetooth page-turner pedal is used for rehearsal and as a fallback. The tablet display is deferred.
- Trigger percent and the match-threshold model are removed. Prompts are scheduled from a predicted line start, with a Prompt Lead setting measured from the end of the spoken prompt.
- `//N` cooldown notation is removed. The `//` marker survives only to choose which lines are prompted.
- Rehearse mode, reference recordings and session recording are new.
- Two performance modes, Rehearsed and Cold, are new, with an alignment experiment gating the rehearsed one.
- A Wear OS companion app with gesture input and haptic feedback is new, gated by a feasibility phase.
- Recognition is no longer tied to Vosk. The recogniser is chosen on the evaluation set.
- Recognition uses the phone microphone only. The earpiece microphone is never used.
- Prompt audio is pre-synthesised at song load.
- An explicit evaluation section defines how progress is measured.
