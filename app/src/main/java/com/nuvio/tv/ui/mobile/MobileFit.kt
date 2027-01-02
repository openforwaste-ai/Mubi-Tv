package com.nuvio.tv.ui.mobile

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.withTimeoutOrNull

fun ComponentActivity.setMobileContent(content: @Composable () -> Unit) =
    setContent { MobileFit(true, content) }

@Composable
fun Dialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest, properties) { MobileFit(false, content) }
}

/** Phones and tablets: shrinks the TV layout to fit and lets taps click TV components. TVs are untouched. */
@Composable
fun MobileFit(root: Boolean, content: @Composable () -> Unit) {
    val view = LocalView.current
    LocalConfiguration.current // recompose on rotation
    val real = view.resources.configuration
    if (real.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION ||
        view.context.packageManager.hasSystemFeature("android.software.leanback")
    ) {
        content()
        return
    }
    val w = real.screenWidthDp.toFloat()
    val h = real.screenHeightDp.toFloat()
    val scale = (if (h > w) w / 640f else minOf(w / 960f, h / 540f)).coerceIn(0.6f, 1f)
    val scaled = Configuration(real).apply {
        screenWidthDp = (w / scale).toInt()
        screenHeightDp = (h / scale).toInt()
    }
    val density = Density(view.resources.displayMetrics.density * scale, LocalDensity.current.fontScale)
    var origin by remember { mutableStateOf(Offset.Zero) }

    fun press(point: Offset, long: Boolean) {
        val owner = (view as? RootForTest)?.semanticsOwner ?: return
        val key = if (long) SemanticsActions.OnLongClick else SemanticsActions.OnClick
        val nodes = owner.getAllSemanticsNodes(mergingEnabled = true)
        fun find(wanted: androidx.compose.ui.semantics.SemanticsPropertyKey<*>) =
            nodes.lastOrNull { wanted in it.config && it.boundsInWindow.contains(point) }
        var node = find(key)
        var action = key
        // A slow tap on something with no long-press action is still a tap.
        if (node == null && long) {
            action = SemanticsActions.OnClick
            node = find(action)
        }
        if (node == null) return
        if (SemanticsProperties.Disabled in node.config) return
        // Settings reacts to remote focus (switches tabs, jumps back), which made taps need
        // repeating, so a tap there only clicks.
        if (!TouchUiBridge.settingsRoute.value) {
            node.config.getOrNull(SemanticsActions.RequestFocus)?.action?.invoke()
        }
        val target = node
        view.post { target.config.getOrNull(action)?.action?.invoke() }
    }

    // Top is never padded at the root: screen backgrounds and hero artwork
    // bleed behind the status bar (no black strip), while foreground
    // content pads itself (NavHost wrapper for inner screens, in-list
    // padding for Home/Detail). The player gets no root padding at all so
    // the video stays centered edge-to-edge (equal letterbox margins and
    // no cutout-top offset in fullscreen).
    val base = if (root) {
        if (TouchUiBridge.playerRoute.value) Modifier.fillMaxSize()
        else Modifier.fillMaxSize().windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
        )
    } else Modifier
    CompositionLocalProvider(LocalDensity provides density, LocalConfiguration provides scaled) {
        Box(
            base.onGloballyPositioned { origin = it.positionInWindow() }
                .pointerInput(view) {
                    awaitEachGesture {
                        // Final pass: anything that already handles touch has consumed it by now.
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                        if (down.isConsumed) return@awaitEachGesture
                        val tapped = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            var result: Boolean? = null
                            while (result == null) {
                                val change = awaitPointerEvent(PointerEventPass.Final)
                                    .changes.firstOrNull { it.id == down.id }
                                if (change == null || change.isConsumed ||
                                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                                ) result = false
                                else if (!change.pressed) result = true
                            }
                            result
                        }
                        if (tapped != false) press(origin + down.position, long = tapped == null)
                    }
                },
            propagateMinConstraints = true
        ) { content() }
    }
}
