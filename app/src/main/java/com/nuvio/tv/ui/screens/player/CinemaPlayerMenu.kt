package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.ui.components.tvRemoteSkips
import com.nuvio.tv.ui.mobile.isTvFlavorBuild

import android.view.KeyEvent
import androidx.compose.foundation.layout.fillMaxHeight
import com.nuvio.tv.ui.components.overVideoPanel
import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.CinemaGlyphs
import com.nuvio.tv.ui.components.CinemaMenuScroll
import com.nuvio.tv.ui.theme.CinemaTokens

/** One line of a player menu. */
internal sealed interface CinemaMenuRow {
    val key: String

    /** Something to pick, with a tick when it is the current one, or a plain command. */
    class Choice(
        override val key: String,
        val label: String,
        val checked: Boolean = false,
        val detail: String? = null,
        val onClick: () -> Unit
    ) : CinemaMenuRow

    /** Leads to another page of the menu. */
    class Open(
        override val key: String,
        val label: String,
        val value: String? = null,
        val onClick: () -> Unit
    ) : CinemaMenuRow

    /** Left and right change the value; OK takes the next one. [onStep] gets ±1 and the key repeat count. */
    class Stepper(
        override val key: String,
        val label: String,
        val value: String,
        val swatch: Color? = null,
        val onStep: (direction: Int, repeat: Int) -> Unit
    ) : CinemaMenuRow

    class Note(override val key: String, val text: String) : CinemaMenuRow

    class Divider(override val key: String) : CinemaMenuRow
}

/** Menus sit this far up, just above the round buttons. */
internal val CinemaMenuLift = 147.dp

/** Distance from the right edge for the menu of the [fromEnd]th round button, counted from the end. */
internal fun cinemaMenuInset(fromEnd: Int): Dp = 22.dp + 45.dp * fromEnd

@Composable
internal fun Modifier.playerSideSheet(): Modifier {
    val cinema = com.nuvio.tv.ui.theme.LocalCinemaStyle.current
    val shape = if (cinema) RoundedCornerShape(CinemaTokens.PanelRadius)
        else RoundedCornerShape(topStart = NuvioTheme.spacing.lg, bottomStart = NuvioTheme.spacing.lg)
    return this.then(if (cinema) Modifier.padding(vertical = 18.dp).padding(end = 22.dp) else Modifier)
        .fillMaxHeight().widthIn(max = 520.dp).fillMaxWidth().clip(shape)
        .overVideoPanel(NuvioTheme.colors.BackgroundElevated, shape)
}

private val MenuFill = Color(0xF01B1D21)
private val MenuMuted = Color(0xFF8D8F8E)
private val MenuShape = RoundedCornerShape(25.dp)

private fun CinemaMenuRow.takesFocus() = this !is CinemaMenuRow.Note && this !is CinemaMenuRow.Divider

/**
 * The menu that opens above a round player button. A change of [page] swaps the rows and puts focus
 * on [startKey], or on the ticked row, or on the first one. Focus cannot leave while [open].
 */
@Composable
internal fun CinemaPlayerMenu(
    title: String,
    page: Any,
    rows: List<CinemaMenuRow>,
    open: Boolean,
    modifier: Modifier = Modifier,
    startKey: String? = null
) {
    val isOpen by rememberUpdatedState(open)
    // The menu grows upward from the lift line; on short screens (phones
    // in landscape) cap the list to what actually fits above it.
    val maxListHeight = (LocalConfiguration.current.screenHeightDp - CinemaMenuLift.value.toInt() - 48)
        .coerceIn(150, 330).dp
    Column(
        modifier = modifier
            .width(226.dp)
            .clip(MenuShape)
            .background(MenuFill)
            .border(0.75.dp, Color.White.copy(alpha = 0.06f), MenuShape)
            .padding(8.dp)
            .focusProperties { onExit = { if (isOpen) cancelFocusChange() } }
            .focusGroup()
    ) {
        Text(
            text = title,
            style = TextStyle(fontSize = 11.25.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
            color = MenuMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 14.dp, top = 3.dp, bottom = 4.dp)
        )
        key(page) {
            val reveal = remember { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(Unit) {
                reveal.animateTo(1f, CinemaTokens.libraryFade)
            }
            val start = remember {
                listOf(
                    rows.indexOfFirst { it.key == startKey },
                    rows.indexOfFirst { it is CinemaMenuRow.Choice && it.checked },
                    rows.indexOfFirst { it.takesFocus() }
                ).firstOrNull { it >= 0 } ?: 0
            }
            val listState = rememberLazyListState(initialFirstVisibleItemIndex = (start - 3).coerceAtLeast(0))
            var focusedKey by remember { mutableStateOf(rows.getOrNull(start)?.key) }
            val requester = remember { FocusRequester() }
            LaunchedEffect(open) {
                if (open) requester.requestFocusAfterFrames(frames = 1)
            }
            // The focused row can go away, as a subtitle list does while it is still loading.
            val keys = rows.filter { it.takesFocus() }.map { it.key }
            LaunchedEffect(keys) {
                if (focusedKey !in keys) {
                    focusedKey = keys.firstOrNull()
                    if (open) requester.requestFocusAfterFrames(frames = 1)
                }
            }
            CinemaMenuScroll {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.heightIn(max = maxListHeight).graphicsLayer {
                        alpha = reveal.value
                        translationY = (1f - reveal.value) * 8.dp.toPx()
                    }
                ) {
                    items(rows, key = { it.key }) { row ->
                        val focus = Modifier
                            .then(if (row.key == focusedKey) Modifier.focusRequester(requester) else Modifier)
                            .onFocusChanged { if (it.isFocused) focusedKey = row.key }
                        when (row) {
                            is CinemaMenuRow.Choice -> MenuLine(
                                label = row.label,
                                small = row.detail,
                                ticked = row.checked,
                                onClick = row.onClick,
                                modifier = focus
                            )
                            is CinemaMenuRow.Open -> MenuLine(
                                label = row.label,
                                small = row.value,
                                chevron = true,
                                onClick = row.onClick,
                                modifier = focus
                            )
                            is CinemaMenuRow.Stepper -> MenuLine(
                                label = row.label,
                                small = row.value,
                                swatch = row.swatch,
                                onClick = { row.onStep(1, 0) },
                                onSide = row.onStep,
                                modifier = focus
                            )
                            is CinemaMenuRow.Note -> Text(
                                text = row.text,
                                style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
                                color = MenuMuted,
                                modifier = Modifier.padding(start = 35.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                            )
                            is CinemaMenuRow.Divider -> Box(
                                Modifier
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(Color.White.copy(alpha = 0.1f))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuLine(
    label: String,
    small: String?,
    onClick: () -> Unit,
    modifier: Modifier,
    onSide: ((Int, Int) -> Unit)? = null,
    ticked: Boolean = false,
    chevron: Boolean = false,
    swatch: Color? = null
) {
    var focused by remember { mutableStateOf(false) }
    val tvZoom = isTvFlavorBuild
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val tall = !small.isNullOrBlank()
    val lift = androidx.compose.animation.core.animateFloatAsState(
        if (focused) 1f else 0f, CinemaTokens.menuFocus(focused), label = "playerMenuFocus"
    )
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(if (tall) 45.dp else 35.dp)
            .graphicsLayer {
                scaleX = 1f + (if (tvZoom) 0.09f else 0.025f) * lift.value
                scaleY = scaleX
            }
            .then(
                if (tvZoom) Modifier.border(
                    2.5.dp,
                    Color.White.copy(alpha = if (focused) 1f else 0f),
                    RoundedCornerShape(22.5.dp)
                ) else Modifier
            )
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                val side = when (native.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> if (rtl) 1 else -1
                    KeyEvent.KEYCODE_DPAD_RIGHT -> if (rtl) -1 else 1
                    else -> return@onPreviewKeyEvent false
                }
                if (native.action == KeyEvent.ACTION_DOWN) onSide?.invoke(side, native.repeatCount)
                true
            },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(22.5.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            focusedContainerColor = if (tvZoom) Color.White else CinemaTokens.GlassFocused,
            focusedContentColor = CinemaTokens.TextOnLight,
            pressedContainerColor = CinemaTokens.GlassFocused,
            pressedContentColor = CinemaTokens.TextOnLight
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        if (ticked) SideIcon(CinemaGlyphs.Tick, Modifier.align(Alignment.CenterStart).padding(start = 10.dp).size(16.dp))
        if (swatch != null) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 11.dp)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(1.dp, MenuMuted, CircleShape)
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(
                    start = 35.dp,
                    end = when {
                        onSide != null -> 48.dp
                        chevron -> 30.dp
                        else -> 12.dp
                    }
                )
        ) {
            Text(
                text = label,
                style = TextStyle(fontSize = 12.75.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (tall) {
                Text(
                    text = small.orEmpty(),
                    style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
                    color = if (focused) Color(0xFF5E605F) else MenuMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onSide != null) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(40.dp)
                    .tvRemoteSkips()
                    .clickable { onSide(-1, 0) },
                contentAlignment = Alignment.Center
            ) {
                SideIcon(CinemaGlyphs.Minus, Modifier.size(16.dp))
            }
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(40.dp)
                    .tvRemoteSkips()
                    .clickable { onSide(1, 0) },
                contentAlignment = Alignment.Center
            ) {
                SideIcon(CinemaGlyphs.Plus, Modifier.size(16.dp))
            }
        } else if (chevron) {
            SideIcon(CinemaGlyphs.ChevronRight, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp).size(12.dp))
        }
    }
}

@Composable
private fun SideIcon(icon: ImageVector, modifier: Modifier) {
    Icon(imageVector = icon, contentDescription = null, modifier = modifier)
}
