package com.signage.player.presentation.diagnostics

import android.view.KeyEvent

/**
 * Detects store technician D-Pad secret unlock sequences on Xiaomi TV Box S remotes:
 * 1) UP, UP, DOWN, DOWN, CENTER
 * 2) 5 rapid presses on CENTER within 2.5 seconds
 * 3) Long press on MENU key
 */
class RemoteKeySequenceDetector {

    private val konamiTarget = listOf(
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_CENTER,
    )

    private val recentDirectionalKeys = ArrayDeque<Int>(5)
    private var centerTapCount = 0
    private var centerWindowStartMs = 0L

    fun onKeyEvent(event: KeyEvent): Boolean {
        val normalizedCode = normalizeCenterKey(event.keyCode)

        if (event.action == KeyEvent.ACTION_DOWN && normalizedCode == KeyEvent.KEYCODE_MENU && event.isLongPress) {
            reset()
            return true
        }

        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) {
            return false
        }

        // Check 5 rapid CENTER taps
        val now = System.currentTimeMillis()
        if (normalizedCode == KeyEvent.KEYCODE_DPAD_CENTER) {
            if (centerTapCount == 0 || now - centerWindowStartMs > RAPID_TAP_WINDOW_MS) {
                centerTapCount = 1
                centerWindowStartMs = now
            } else {
                centerTapCount++
                if (centerTapCount >= REQUIRED_RAPID_TAPS) {
                    reset()
                    return true
                }
            }
        }

        // Check UP, UP, DOWN, DOWN, CENTER sequence
        if (recentDirectionalKeys.size >= konamiTarget.size) {
            recentDirectionalKeys.removeFirst()
        }
        recentDirectionalKeys.addLast(normalizedCode)

        if (recentDirectionalKeys.toList() == konamiTarget) {
            reset()
            return true
        }
        return false
    }

    fun reset() {
        recentDirectionalKeys.clear()
        centerTapCount = 0
        centerWindowStartMs = 0L
    }

    private fun normalizeCenterKey(keyCode: Int): Int = when (keyCode) {
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER -> KeyEvent.KEYCODE_DPAD_CENTER
        else -> keyCode
    }

    private companion object {
        const val RAPID_TAP_WINDOW_MS = 2_500L
        const val REQUIRED_RAPID_TAPS = 5
    }
}

