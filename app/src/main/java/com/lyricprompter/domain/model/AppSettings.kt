package com.lyricprompter.domain.model

/**
 * App-wide settings persisted via DataStore.
 *
 * Defaults here intentionally mirror the [Song] model defaults so that an
 * untouched install behaves exactly as before persistence existed.
 *
 * - [defaultTriggerPercent], [defaultPromptWords], [defaultCountInEnabled] are
 *   applied to newly created songs (spec F6 "Applied to new songs").
 * - [defaultCooldownBeats], [ttsSpeed], [keepScreenOn] are app-wide preferences.
 */
data class AppSettings(
    val defaultTriggerPercent: Int = 70,
    val defaultPromptWords: Int = 4, // Opening 4 words cue (0 = full line)
    val defaultCountInEnabled: Boolean = false,
    val defaultCooldownBeats: Int = 2,
    val promptLeadMs: Int = 1_000,   // How early before each line the cue finishes (300..2500 ms)
    val ttsSpeed: Float = 1.0f,
    val keepScreenOn: Boolean = true
) {
    companion object {
        val DEFAULT = AppSettings()
    }
}
