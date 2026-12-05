package com.lyricprompter.domain.usecase

import com.lyricprompter.domain.model.LyricLine
import com.lyricprompter.domain.model.Song
import java.util.UUID
import javax.inject.Inject

/**
 * Use case for processing raw lyrics text (plain or LRC synced) into a structured Song.
 * Handles LRC timestamp extraction, text cleaning, line splitting, word extraction,
 * and next-line prompt generation.
 */
class ProcessLyricsUseCase @Inject constructor() {

    private data class ParsedLine(
        val text: String,
        val startTimeMs: Long?
    )

    // Matches leading LRC timestamps like [00:12.34], [01:02.345], [00:12]
    private val lrcTimestampRegex = Regex("^\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?]\\s*")

    // Matches // or //N at end of line (where N is 1-16)
    private val promptMarkerRegex = Regex("//([0-9]{1,2})?\\s*$")

    /**
     * Process raw lyrics text and create a Song with the given metadata.
     *
     * @param rawLyrics The raw lyrics text (plain or LRC with `[mm:ss.xx]` timestamps)
     * @param title The song title
     * @param artist The artist name
     * @param promptWordCount Number of words to include in prompts (0 = full line)
     * @return A new Song with processed lyrics
     */
    fun process(
        rawLyrics: String,
        title: String,
        artist: String,
        promptWordCount: Int = 0
    ): Song {
        val parsedLines = parseLines(rawLyrics)

        val anyHasMarker = parsedLines.any { hasPromptMarker(it.text) }

        val lyricLines = parsedLines.mapIndexed { index, parsed ->
            val rawText = parsed.text
            val hasMarker = hasPromptMarker(rawText)
            val cooldownBeats = if (hasMarker) extractCooldownBeats(rawText) else null
            val textForDisplay = rawText
            val textForMatching = stripPromptMarker(rawText)
            val nextRawText = parsedLines.getOrNull(index + 1)?.text
            val nextText = nextRawText?.let { stripPromptMarker(it) }

            LyricLine(
                index = index,
                text = textForDisplay,
                words = extractWords(textForMatching),
                promptText = generatePrompt(nextText, promptWordCount),
                hasPromptMarker = if (anyHasMarker) hasMarker else true,
                cooldownBeats = cooldownBeats,
                startTimeMs = parsed.startTimeMs
            )
        }

        val vocabulary = lyricLines
            .flatMap { it.words }
            .toSet()

        return Song(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            artist = artist.trim(),
            lines = lyricLines,
            vocabulary = vocabulary,
            promptWordCount = promptWordCount
        )
    }

    /**
     * Reprocess an existing song's lyrics (e.g., after editing).
     * Preserves existing synced LRC timestamps when the edited text does not
     * contain inline `[mm:ss.xx]` tags (e.g. adding commas or fixing typos).
     */
    fun reprocess(song: Song, newLyrics: String): Song {
        val processed = process(
            rawLyrics = newLyrics,
            title = song.title,
            artist = song.artist,
            promptWordCount = song.promptWordCount
        )

        val mergedLines = if (!processed.hasSyncedTimestamps && song.hasSyncedTimestamps) {
            preserveTimestamps(oldLines = song.lines, newLines = processed.lines)
        } else {
            processed.lines
        }

        return song.copy(
            lines = mergedLines,
            vocabulary = processed.vocabulary,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun preserveTimestamps(
        oldLines: List<LyricLine>,
        newLines: List<LyricLine>
    ): List<LyricLine> {
        if (oldLines.isEmpty() || newLines.isEmpty()) return newLines

        // Same line count (e.g. punctuation/typo edits): preserve 1:1
        if (oldLines.size == newLines.size) {
            return newLines.mapIndexed { i, line ->
                line.copy(startTimeMs = oldLines[i].startTimeMs)
            }
        }

        // Line count changed (e.g. split a line into two): scale/interpolate across old span
        val firstTs = oldLines.firstNotNullOfOrNull { it.startTimeMs } ?: return newLines
        val lastTs = oldLines.lastOrNull { it.startTimeMs != null }?.startTimeMs ?: return newLines
        val span = (lastTs - firstTs).coerceAtLeast(0L)
        val denom = (newLines.size - 1).coerceAtLeast(1)

        return newLines.mapIndexed { i, line ->
            val interpolated = firstTs + (span * i) / denom
            line.copy(startTimeMs = interpolated)
        }
    }

    /**
     * Update prompt word count for a song (regenerates prompts).
     */
    fun updatePromptWordCount(song: Song, promptWordCount: Int): Song {
        val lineTexts = song.lines.map { stripPromptMarker(it.text) }

        val updatedLines = song.lines.mapIndexed { index, line ->
            val nextLineText = lineTexts.getOrNull(index + 1)
            line.copy(
                promptText = generatePrompt(nextLineText, promptWordCount)
            )
        }

        return song.copy(
            lines = updatedLines,
            promptWordCount = promptWordCount,
            updatedAt = System.currentTimeMillis()
        )
    }

    /**
     * Split raw lyrics into lines, extracting any leading LRC `[mm:ss.xx]` timestamp
     * before stripping section headers and annotations.
     */
    private fun parseLines(raw: String): List<ParsedLine> {
        return raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .split("\n")
            .mapNotNull { rawLine ->
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) return@mapNotNull null

                var startTimeMs: Long? = null
                var remainder = trimmed

                // Extract leading LRC timestamp if present
                val tsMatch = lrcTimestampRegex.find(remainder)
                if (tsMatch != null) {
                    val minutes = tsMatch.groupValues[1].toLongOrNull() ?: 0L
                    val seconds = tsMatch.groupValues[2].toLongOrNull() ?: 0L
                    val fracStr = tsMatch.groupValues[3]
                    val millis = when (fracStr.length) {
                        0 -> 0L
                        1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                        else -> fracStr.take(3).toLongOrNull() ?: 0L
                    }
                    startTimeMs = (minutes * 60_000L) + (seconds * 1_000L) + millis
                    remainder = remainder.substring(tsMatch.range.last + 1).trim()
                }

                // Strip section markers ([Verse 1], [Chorus]) and repeat annotations
                val cleaned = cleanLine(remainder)
                if (cleaned.isEmpty()) return@mapNotNull null

                ParsedLine(text = cleaned, startTimeMs = startTimeMs)
            }
    }

    private fun cleanLine(line: String): String {
        return line
            .replace(Regex("\\[.*?]"), "")
            .replace(Regex("\\(x\\d+\\)"), "")
            .replace(Regex("\\(repeat\\)", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun hasPromptMarker(line: String): Boolean {
        return promptMarkerRegex.containsMatchIn(line.trimEnd())
    }

    private fun extractCooldownBeats(line: String): Int? {
        val match = promptMarkerRegex.find(line.trimEnd())
        val beatsStr = match?.groupValues?.getOrNull(1)
        return if (beatsStr.isNullOrEmpty()) {
            null
        } else {
            beatsStr.toIntOrNull()?.coerceIn(1, 16)
        }
    }

    private fun stripPromptMarker(line: String): String {
        return line.trimEnd().replace(promptMarkerRegex, "").trimEnd()
    }

    private fun extractWords(line: String): List<String> {
        return line
            .lowercase()
            .replace(Regex("[^a-z0-9'\\s]"), "")
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() && it != "'" }
    }

    private fun generatePrompt(nextLine: String?, wordCount: Int): String {
        if (nextLine.isNullOrBlank()) return ""

        if (wordCount <= 0) {
            return nextLine.trim()
        }

        val words = nextLine
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }

        if (wordCount >= words.size) {
            return nextLine.trim()
        }

        return words.take(wordCount).joinToString(" ")
    }
}
