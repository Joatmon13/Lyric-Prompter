package com.lyricprompter.tracking

import com.lyricprompter.domain.usecase.ProcessLyricsUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SyncedPrompterTest {

    private lateinit var processLyrics: ProcessLyricsUseCase
    private lateinit var prompter: SyncedPrompter

    private val syncedLrc = """
        [00:10.00] Old man look at my life
        [00:16.00] I'm a lot like you were
        [00:22.00] Old man look at my life
        [00:28.00] Twenty four and there's so much more
    """.trimIndent()

    @Before
    fun setUp() {
        processLyrics = ProcessLyricsUseCase()
        prompter = SyncedPrompter(defaultLeadMs = 1_000L)
    }

    @Test
    fun `synced song with intro enters Intro mode and schedules line 0 ahead of entry`() {
        val song = processLyrics.process(syncedLrc, "Old Man", "Neil Young", promptWordCount = 4)
        prompter.loadSong(song)

        assertEquals(PrompterMode.AUTO, prompter.snapshot().mode)

        // Line 0 is at 10_000ms -> enters Intro mode, does not speak line 0 yet
        val startEvent = prompter.start(nowMs = 100_000L)
        assertNull(startEvent)
        assertTrue(prompter.snapshot().isInIntro)

        // Line 0 fires at 100_000 + 10_000 - 800 - 1_000 = 108_200
        val next = prompter.nextScheduledPrompt { 800L }
        assertNotNull(next)
        assertEquals(0, next!!.targetLineIndex)
        assertTrue(next.isIntro)
        assertEquals(108_200L, next.fireTimeMs)
    }

    @Test
    fun `nudge during intro exits intro immediately and speaks line 0 without changing tempo`() {
        val song = processLyrics.process(syncedLrc, "Old Man", "Neil Young", promptWordCount = 4)
        prompter.loadSong(song)
        prompter.start(nowMs = 100_000L)

        val nudge = prompter.nudgeNext(nowMs = 103_000L) { 800L } as SyncedPromptEvent.SpeakCue
        assertEquals(0, nudge.targetLineIndex)
        assertEquals("Old man look at", nudge.cueText)
        assertFalse(prompter.snapshot().isInIntro)
        assertEquals(1.0f, prompter.snapshot().tempoScale, 0.001f)
    }

    @Test
    fun `plain song defaults to MANUAL mode with no scheduled prompts`() {
        val song = processLyrics.process("Line one\nLine two", "Plain", "Artist", promptWordCount = 4)
        prompter.loadSong(song)

        assertEquals(PrompterMode.MANUAL, prompter.snapshot().mode)
        prompter.start(nowMs = 1_000L)
        assertNull(prompter.nextScheduledPrompt { 800L })

        val nudge = prompter.nudgeNext(nowMs = 5_000L) { 800L } as SyncedPromptEvent.SpeakCue
        assertEquals(1, nudge.targetLineIndex)
        assertEquals("Line two", nudge.cueText)
    }

    @Test
    fun `two consecutive early nudges speed up tempoScale`() {
        val song = processLyrics.process(syncedLrc, "Old Man", "Neil Young", promptWordCount = 4)
        prompter.loadSong(song)
        prompter.start(nowMs = 10_000L, respectIntro = false)

        // Expected fire for line 1 is 10_000 + 6000 - 1800 = 14_200. Nudge early at 13_000.
        prompter.nudgeNext(nowMs = 13_000L) { 800L }
        assertEquals(1.0f, prompter.snapshot().tempoScale, 0.001f)

        // Re-anchored: line 1 starts at 13_000 + 1800 = 14_800; line 2 fires at 14_800 + 6000 - 1800 = 19_000.
        // Nudge early again at 17_500 -> tempoScale increases to 1.05.
        prompter.nudgeNext(nowMs = 17_500L) { 800L }
        assertEquals(1.05f, prompter.snapshot().tempoScale, 0.001f)
    }

    @Test
    fun `long gap between lines flags instrumental break`() {
        val lrcWithSolo = """
            [00:01.00] Verse one line
            [00:35.00] Chorus after solo
        """.trimIndent()
        val song = processLyrics.process(lrcWithSolo, "Solo Song", "Artist", promptWordCount = 4)
        prompter.loadSong(song)
        prompter.start(nowMs = 10_000L)

        val next = prompter.nextScheduledPrompt { 800L }
        assertNotNull(next)
        assertTrue(next!!.isInstrumentalBreak)
        assertFalse(next.isIntro)
    }

    @Test
    fun `stepBack moves back one line, re-anchors, and pulls tempo back 5 percent`() {
        val song = processLyrics.process(syncedLrc, "Old Man", "Neil Young", promptWordCount = 4)
        prompter.loadSong(song)
        prompter.start(nowMs = 10_000L, respectIntro = false)
        prompter.onScheduledPromptDue(1)

        assertEquals(1, prompter.snapshot().currentLineIndex)

        val backEvent = prompter.stepBack(nowMs = 20_000L) { 800L } as SyncedPromptEvent.SpeakCue
        assertEquals(0, backEvent.targetLineIndex)
        assertEquals(0, prompter.snapshot().currentLineIndex)
        assertEquals(1, prompter.snapshot().nextPromptLineIndex)
        assertEquals(0.95f, prompter.snapshot().tempoScale, 0.001f)
    }

    @Test
    fun `pause and resume shifts schedule by paused duration`() {
        val song = processLyrics.process(syncedLrc, "Old Man", "Neil Young", promptWordCount = 4)
        prompter.loadSong(song)
        prompter.start(nowMs = 10_000L, respectIntro = false)

        val beforePause = prompter.nextScheduledPrompt { 800L }!!.fireTimeMs
        prompter.pause(nowMs = 12_000L)
        assertTrue(prompter.snapshot().isPaused)
        assertNull(prompter.nextScheduledPrompt { 800L })

        prompter.resume(nowMs = 17_000L) // paused for 5_000ms
        assertFalse(prompter.snapshot().isPaused)
        val afterResume = prompter.nextScheduledPrompt { 800L }!!.fireTimeMs
        assertEquals(beforePause + 5_000L, afterResume)
    }
}
