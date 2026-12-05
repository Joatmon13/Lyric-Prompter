package com.lyricprompter.domain.model

/**
 * Represents a single line of lyrics with its normalized words and prompt text.
 *
 * @property index The line number (0-indexed)
 * @property text The original text of the line (e.g., "Is this the real life")
 * @property words The normalized words for matching (e.g., ["is", "this", "the", "real", "life"])
 * @property promptText The text to speak as a prompt (first N words of the NEXT line)
 * @property hasPromptMarker Whether this line ends with "//" or "//N" marker, indicating prompt after this line
 * @property cooldownBeats Number of beats to wait after this line before prompting (from //N notation, null = use default)
 * @property startTimeMs Optional millisecond offset from synced LRC lyrics (e.g. LRCLIB)
 */
data class LyricLine(
    val index: Int,
    val text: String,
    val words: List<String>,
    val promptText: String,
    val hasPromptMarker: Boolean = true,
    val cooldownBeats: Int? = null,  // null = use default, or 1-16 beats from //N notation
    val startTimeMs: Long? = null
)
