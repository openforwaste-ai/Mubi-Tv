package com.nuvio.tv.ui.components

import com.nuvio.tv.ui.screens.player.PlayerFocusStyle
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection

import android.os.SystemClock
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.mobile.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.screens.ambient.AmbientDialogEffect

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NuvioDialog(
    onDismiss: () -> Unit,
    title: String,
    subtitle: String? = null,
    width: Dp = 520.dp,
    fixedHeight: Dp? = null,
    titleTextAlign: TextAlign = TextAlign.Start,
    suppressFirstKeyUp: Boolean = true,
    usePlatformDefaultWidth: Boolean = true,
    containerBrush: Brush? = null,
    containerBorderColor: Color? = null,
    containerBorderWidth: Dp = NuvioTheme.spacing.hairline,
    containerCornerRadius: Dp = NuvioTheme.radii.xl,
    contentPadding: Dp = NuvioTheme.spacing.xl,
    contentSpacing: Dp = NuvioTheme.spacing.lg,
    backgroundContent: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    var isReady by remember { mutableStateOf(!suppressFirstKeyUp) }
    val maxDialogHeight = (LocalConfiguration.current.screenHeightDp.dp - NuvioTheme.spacing.xxxl).coerceAtLeast(320.dp)
    val containerShape = RoundedCornerShape(
        if (com.nuvio.tv.ui.theme.LocalCinemaStyle.current) com.nuvio.tv.ui.theme.CinemaTokens.PanelRadius else containerCornerRadius
    )
    val cinema = com.nuvio.tv.ui.theme.LocalCinemaStyle.current
    val glass = rememberGlassSnapshot(active = cinema)
    // Popups opened from the player take its flat dark panel and thin edge.
    val player = LocalPlayerChrome.current
    val backgroundModifier = if (player) {
        Modifier.background(PlayerFocusStyle.Panel, containerShape)
            .border(PlayerFocusStyle.EdgeWidth, PlayerFocusStyle.Selected, containerShape)
    } else if (cinema) {
        Modifier.glassPanel(glass, containerShape)
    } else if (containerBrush == null) {
        Modifier.background(NuvioTheme.colors.BackgroundElevated, containerShape)
    } else {
        Modifier.background(containerBrush, containerShape)
    }

    NuvioDialogWindow(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = usePlatformDefaultWidth)
    ) {
        AmbientDialogEffect(onDismiss)
        // A dialog covers the settings picture, so its rows keep their own descriptions.
        androidx.compose.runtime.CompositionLocalProvider(com.nuvio.tv.ui.screens.settings.LocalSettingsHelp provides null) {
        Box(
            modifier = Modifier
                .width(width)
                .then(
                    if (fixedHeight != null) {
                        Modifier.height(fixedHeight.coerceAtMost(maxDialogHeight))
                    } else {
                        Modifier.heightIn(max = maxDialogHeight)
                    }
                )
                .cinemaPopIn()
                .then(if (cinema) Modifier else Modifier.clip(containerShape))
                .then(backgroundModifier)
                .then(
                    if (cinema || player) Modifier else Modifier.border(
                        containerBorderWidth,
                        containerBorderColor ?: NuvioTheme.colors.Border,
                        containerShape
                    )
                )
                .onPreviewKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    if (isSelectKey(native.keyCode) || native.keyCode == AndroidKeyEvent.KEYCODE_MENU) {
                        if (native.action == AndroidKeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                            isReady = true
                        }
                        if (!isReady) {
                            return@onPreviewKeyEvent true
                        }
                    }
                    false
                }
        ) {
            backgroundContent()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (fixedHeight != null) Modifier.fillMaxHeight() else Modifier)
                    .padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(contentSpacing)
            ) {
                if (title.isNotBlank()) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge.copy(
                            textDirection = title.contentTextDirection()
                        ),
                        color = NuvioTheme.colors.TextPrimary,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = titleTextAlign,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextSecondary
                    )
                }

                content()
            }
        }
        }
    }
}

@Composable
internal fun NuvioDialogWindow(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    // Half-screen (windowed) player containment: when set, the content
    // renders inline inside this section box (scrollable, capped)
    // instead of a full-screen dialog window, so a popup opened from
    // the top video box never spills into the bottom panel section
    // (and vice versa).
    windowedOverlayModifier: Modifier? = null,
    windowedMaxWidth: Dp = Dp.Unspecified,
    windowedMaxHeight: Dp = Dp.Unspecified,
    content: @Composable () -> Unit
) {
    if (windowedOverlayModifier != null) {
        Box(
            modifier = windowedOverlayModifier
                .background(Color.Black.copy(alpha = 0.5f))
                .tvRemoteSkips()
                .clickable { onDismissRequest() }
        ) {
            Box(
                modifier = Modifier.align(Alignment.Center)
                    .then(
                        if (windowedMaxWidth == Dp.Unspecified) Modifier
                        else Modifier.widthIn(max = windowedMaxWidth)
                    )
                    .then(
                        if (windowedMaxHeight == Dp.Unspecified) Modifier
                        else Modifier.heightIn(max = windowedMaxHeight)
                    )
            ) {
                CinemaMenuScroll {
                    content()
                }
            }
        }
    } else {
        Dialog(onDismissRequest = onDismissRequest, properties = properties) {
            CinemaMenuScroll(content)
        }
    }
}

@Composable
internal fun menuInk(focused: Boolean): Color =
    if (!focused) NuvioTheme.colors.TextPrimary
    else if (com.nuvio.tv.ui.theme.LocalCinemaStyle.current) com.nuvio.tv.ui.theme.CinemaTokens.TextOnLight
    else NuvioTheme.colors.OnSecondary

@Composable
internal fun menuFill(focused: Boolean, selected: Boolean = false): Color {
    val cinema = com.nuvio.tv.ui.theme.LocalCinemaStyle.current
    return when {
        focused -> if (cinema) com.nuvio.tv.ui.theme.CinemaTokens.GlassFocused else NuvioTheme.colors.Secondary
        selected -> if (cinema) com.nuvio.tv.ui.theme.CinemaTokens.GlassFillStrong else NuvioTheme.colors.FocusBackground
        else -> Color.Transparent
    }
}

/** The popup window owns its blur. Capture the activity, never the menu's own text. */
@Composable
internal fun NuvioDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier,
    offset: androidx.compose.ui.unit.DpOffset = androidx.compose.ui.unit.DpOffset.Zero,
    content: @Composable ColumnScope.() -> Unit
) {
    val cinema = com.nuvio.tv.ui.theme.LocalCinemaStyle.current
    val glass = rememberGlassSnapshot(cinema && expanded)
    val shape = RoundedCornerShape(if (cinema) com.nuvio.tv.ui.theme.CinemaTokens.PanelRadius else 14.dp)
    CinemaMenuScroll {
        androidx.compose.material3.DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            offset = offset,
            modifier = if (cinema) modifier.glassPanel(glass, shape) else modifier,
            shape = shape,
            containerColor = if (cinema) com.nuvio.tv.ui.theme.CinemaTokens.GlassPanelFallback
                else NuvioTheme.colors.BackgroundCard,
            tonalElevation = 0.dp,
            shadowElevation = NuvioTheme.spacing.sm,
            border = if (cinema) null else androidx.compose.foundation.BorderStroke(
                NuvioTheme.spacing.hairline, NuvioTheme.colors.Border
            ),
            content = content
        )
    }
}

private fun isSelectKey(keyCode: Int): Boolean {
    return keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
}
