package com.nuvio.tv.ui.components

import com.nuvio.tv.ui.screens.player.PlayerFocusStyle
import com.nuvio.tv.ui.screens.player.playerFocus
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.composed
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.mobile.isTvFlavorBuild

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

/**
 * TV: shows where the remote is on a plain `.clickable` control, which has no
 * highlight of its own. Place it before the `.clickable`. No effect elsewhere.
 */
fun Modifier.tvFocusOutline(
    shape: Shape = RoundedCornerShape(10.dp),
    color: Color = Color.White
): Modifier = if (!isTvFlavorBuild) this else composed {
    var focused by remember { mutableStateOf(false) }
    val player = LocalPlayerChrome.current
    onFocusChanged { focused = it.isFocused }
        .graphicsLayer {
            val scale = if (focused && !player) 1.06f else 1f
            scaleX = scale
            scaleY = scale
        }
        .then(
            when {
                !focused -> Modifier
                player -> Modifier.playerFocus(true, PlayerFocusStyle.Pill)
                else -> Modifier.border(3.dp, color, shape)
            }
        )
}

/** TV: a touch-only click area the remote must not land on. Place it before the `.clickable`. */
fun Modifier.tvRemoteSkips(): Modifier =
    if (!isTvFlavorBuild) this else focusProperties { canFocus = false }
