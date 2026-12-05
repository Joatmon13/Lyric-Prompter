package com.lyricprompter.ui.perform

import android.util.Log
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class PerformKeyAction {
    NEXT_LINE,
    PREVIOUS_LINE
}

/**
 * Bridges hardware key presses (Bluetooth camera shutter / finger-ring remotes,
 * page-turner pedals) from [com.lyricprompter.MainActivity] into [PerformViewModel]
 * while the Perform screen is active.
 */
@Singleton
class PerformKeyEventBus @Inject constructor() {

    @Volatile
    var isPerformScreenActive: Boolean = false

    @Volatile
    var captureVolumeKeys: Boolean = false

    private val _actions = MutableSharedFlow<PerformKeyAction>(extraBufferCapacity = 8)
    val actions: SharedFlow<PerformKeyAction> = _actions.asSharedFlow()

    companion object {
        private const val TAG = "LP.KeyBus"
    }

    /**
     * Inspect a hardware [KeyEvent]. Returns true if consumed by performance mode.
     * Supports Lekato WT-1 Modes 1 (Page Up/Down), 2 (Left/Right), 3 (Up/Down),
     * and 5 (Space = Left/Previous, Enter = Right/Next), plus optional Volume keys
     * for Bluetooth shutter buttons.
     */
    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (!isPerformScreenActive) return false

        val action = when (event.keyCode) {
            KeyEvent.KEYCODE_PAGE_DOWN,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_ENTER -> PerformKeyAction.NEXT_LINE

            KeyEvent.KEYCODE_PAGE_UP,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_SPACE -> PerformKeyAction.PREVIOUS_LINE

            KeyEvent.KEYCODE_VOLUME_UP -> if (captureVolumeKeys) PerformKeyAction.NEXT_LINE else null
            KeyEvent.KEYCODE_VOLUME_DOWN -> if (captureVolumeKeys) PerformKeyAction.PREVIOUS_LINE else null
            else -> null
        } ?: return false

        // Trigger once on ACTION_DOWN (ignore key repeats and ACTION_UP, but consume both)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            Log.i(TAG, "[KEY] code=${KeyEvent.keyCodeToString(event.keyCode)} -> $action")
            _actions.tryEmit(action)
        }
        return true
    }
}
