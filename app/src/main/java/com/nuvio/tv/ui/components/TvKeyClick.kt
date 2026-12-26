package com.nuvio.tv.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.nativeKeyEvent
import androidx.compose.ui.input.key.onKeyEvent

/** Native select keys that activate a focused control (mirrors LightweightCardFocusNode). */
internal val TvSelectKeyCodes = setOf(
    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
    AndroidKeyEvent.KEYCODE_ENTER,
    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
)

/**
 * Remote "OK" activation for foundation `.clickable` controls on TV builds.
 * Foundation clickable does not reliably fire on DPAD_CENTER, so mirror the
 * LightweightCard native-key path (ACTION_UP -> onClick) as an outer
 * onKeyEvent. Key events bubble from the focused node outward, so when the
 * inner clickable does consume the key this never fires twice.
 */
fun Modifier.tvKeyClick(enabled: Boolean = true, onClick: () -> Unit): Modifier =
    onKeyEvent { event ->
        if (!enabled) return@onKeyEvent false
        val native = event.nativeKeyEvent
        if (native.keyCode !in TvSelectKeyCodes) return@onKeyEvent false
        when (native.action) {
            AndroidKeyEvent.ACTION_UP -> {
                onClick()
                true
            }
            AndroidKeyEvent.ACTION_DOWN -> true
            else -> false
        }
    }
