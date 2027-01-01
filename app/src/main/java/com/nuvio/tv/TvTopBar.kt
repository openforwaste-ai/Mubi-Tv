package com.nuvio.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.ui.components.tvKeyClick
import com.nuvio.tv.ui.navigation.Screen
import kotlinx.coroutines.delay
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

/**
 * Shared TV focus handoff points between the top navigation bar and the
 * home hero. The hero registers its own requester while Home is shown so
 * Down from the top bar can land on its Play button; the top bar registers
 * its Home item so Up from the hero can return to it. Both are pure
 * requester references (no composition state) and are cleared on dispose.
 * [topBarHasFocus] tells the long-Left shortcut (see MainActivity) that
 * focus is already inside the bar so it must not arm there.
 */
internal object TvNavFocusHub {
    var heroRequester: FocusRequester? = null
    var topHomeRequester: FocusRequester? = null
    var topBarHasFocus: Boolean = false
    /** Home takes focus to the bar once per app start, not on every return. */
    var initialFocusDone: Boolean = false
}

private val TvTopBarInk = Color(0xFF16181C)
/** The one highlight on the bar: smoked glass, cool like the frosted white under it. */
private val TvTopBarHighlight = Color(0xFF4B5363).copy(alpha = 0.86f)

/**
 * The TV main navigation, shown on Home only: a glossy frosted-white pill at
 * the top right with one symbol per destination. As on the phone bottom bar, one
 * item is highlighted and named: the current page, or the focused item while the
 * remote is on the bar. Left/Right loop round the ends and Down enters the page. Tabs
 * follow the app's own order and the reorder/hide settings.
 */
@Composable
internal fun TvTopNavBar(
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    drawerItemFocusRequesters: Map<String, FocusRequester>,
    onItemClick: (DrawerItem) -> Unit,
    onItemFocused: (Int) -> Unit = {},
    /** Puts focus on the page's posters, as pressing OK on the current tab does. */
    onExitDown: () -> Unit = {},
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    widthScale: Float = 1f,
    heightScale: Float = 1f
) {
    // Separate width/height sizing (Original = 1f everywhere). Width runs
    // the full Tiny..XXX Large range; height growth is damped so the bar
    // never becomes too tall. The pill wraps its items, so hiding nav
    // symbols shrinks it automatically.
    val effW = widthScale.coerceIn(0.7f, 2.0f)
    val effH = 1f + (heightScale.coerceIn(0.7f, 1.75f) - 1f) * 0.6f
    val homeRequester = drawerItemFocusRequesters[Screen.Home.route]
    val focusManager = LocalFocusManager.current
    DisposableEffect(homeRequester) {
        TvNavFocusHub.topHomeRequester = homeRequester
        onDispose {
            if (TvNavFocusHub.topHomeRequester === homeRequester) {
                TvNavFocusHub.topHomeRequester = null
            }
            TvNavFocusHub.topBarHasFocus = false
        }
    }
    // First launch on Home starts with focus on the top bar Home tab.
    // The bar leaves the screen with Home, so the flag lives outside it: coming
    // back restores Home's own focus instead of yanking it up here.
    LaunchedEffect(Unit) {
        if (!TvNavFocusHub.initialFocusDone && selectedDrawerRoute == Screen.Home.route) {
            TvNavFocusHub.initialFocusDone = true
            // Let the home content settle its own first focus, then the bar
            // (the entry point) wins on a cold start.
            delay(300)
            homeRequester?.let { runCatching { it.requestFocus() } }
        }
    }
    val pillShape = RoundedCornerShape(50)
    // Tracked from item focus gains so the bar's ends can wrap around:
    // Left on the first tab goes to the last, Right on the last to the first.
    // Up is swallowed (nothing above the bar) — Down is the only way out.
    val focusedIndex = remember { mutableIntStateOf(-1) }
    // While the remote is on the bar, only the item it points at is highlighted.
    var barHasFocus by remember { mutableStateOf(false) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val backwardKey = if (isRtl) Key.DirectionRight else Key.DirectionLeft
    val forwardKey = if (isRtl) Key.DirectionLeft else Key.DirectionRight
    Row(
        modifier = modifier
            .clip(pillShape)
            .then(
                if (hazeState != null) {
                    // Real backdrop blur: the fog takes on whatever is
                    // behind the bar — bright hero artwork fogs light,
                    // dark poster rows fog dark (ClipBox behaviour).
                    Modifier.hazeEffect(state = hazeState) {
                        blurRadius = 24.dp
                        noiseFactor = 0.04f
                        inputScale = HazeInputScale.Fixed(0.66f)
                    }
                } else {
                    Modifier
                }
            )
            // Glossy frosted white: about a tenth of the artwork behind shows
            // through and tints it.
            .background(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.95f),
                    0.5f to Color.White.copy(alpha = 0.88f),
                    1f to Color.White.copy(alpha = 0.90f)
                ),
                pillShape
            )
            .border(1.dp, Color.White, pillShape)
            .onFocusChanged { barHasFocus = it.hasFocus }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else if (event.key == Key.DirectionDown) {
                    // Down from any symbol goes straight into the page: the
                    // posters first, then the hero, then the nearest item
                    // below. Down is the only exit from the bar.
                    onExitDown()
                    if (TvNavFocusHub.topBarHasFocus) {
                        TvNavFocusHub.heroRequester?.let { runCatching { it.requestFocus() } }
                    }
                    if (TvNavFocusHub.topBarHasFocus) focusManager.moveFocus(FocusDirection.Down)
                    true
                } else if (event.key == Key.DirectionUp) {
                    // Nothing above the bar: stay put.
                    true
                } else if (event.key == backwardKey && focusedIndex.intValue == 0) {
                    drawerItems.lastOrNull()?.let { drawerItemFocusRequesters[it.route]?.requestFocus() }
                    true
                } else if (event.key == forwardKey && focusedIndex.intValue == drawerItems.lastIndex) {
                    drawerItems.firstOrNull()?.let { drawerItemFocusRequesters[it.route]?.requestFocus() }
                    true
                } else {
                    false
                }
            }
            .padding(horizontal = 6.dp * effW, vertical = 5.dp * effH),
        horizontalArrangement = Arrangement.spacedBy(1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        drawerItems.forEachIndexed { index, item ->
            if (item.route == Screen.Settings.route) {
                Box(
                    Modifier
                        .width(1.dp)
                        .size(1.dp, 20.dp)
                        .background(Color.Black.copy(alpha = 0.20f))
                )
                Spacer(Modifier.width(6.dp))
            }
            TvTopNavItem(
                item = item,
                selected = selectedDrawerRoute == item.route,
                barHasFocus = barHasFocus,
                focusRequester = drawerItemFocusRequesters.getValue(item.route),
                onFocused = {
                    focusedIndex.intValue = index
                    onItemFocused(index)
                },
                onClick = { onItemClick(item) },
                widthScale = effW,
                heightScale = effH
            )
        }
    }
}

@Composable
private fun TvTopNavItem(
    item: DrawerItem,
    selected: Boolean,
    barHasFocus: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
    widthScale: Float = 1f,
    heightScale: Float = 1f
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.08f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "tvTopNavItemScale"
    )
    // Like the phone bottom bar, the current page stays highlighted and named.
    val highlighted = focused || (selected && !barHasFocus)
    val pillColor by animateColorAsState(
        targetValue = if (highlighted) TvTopBarHighlight else Color.Transparent,
        animationSpec = tween(durationMillis = 160),
        label = "tvTopNavPill"
    )
    val contentColor = if (highlighted) Color.White else TvTopBarInk
    val pillShape = RoundedCornerShape(50)

    // Only the symbol is shown; the highlighted one opens out to its name.
    Row(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(pillShape)
            .background(pillColor, pillShape)
            .then(if (highlighted) Modifier.border(1.dp, Color.White.copy(alpha = 0.55f), pillShape) else Modifier)
            .focusRequester(focusRequester)
            .focusProperties { canFocus = true }
            .onFocusChanged {
                focused = it.isFocused
                TvNavFocusHub.topBarHasFocus = it.isFocused
                if (it.isFocused) onFocused()
            }
            .tvKeyClick { onClick() }
            .clickable { onClick() }
            .semantics {
                contentDescription = item.label
                role = Role.Tab
                this.selected = selected
            }
            .animateContentSize(tween(durationMillis = 160))
            .padding(horizontal = (if (highlighted) 14.dp else 10.dp) * widthScale, vertical = 8.dp * heightScale),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DrawerItemIcon(
            iconRes = item.iconRes,
            icon = item.icon,
            tint = contentColor,
            modifier = Modifier.size(20.dp * (1f + (widthScale.coerceIn(0.7f, 2.0f) - 1f) * 0.35f))
        )
        if (highlighted) {
            Spacer(Modifier.width(7.dp))
            Text(
                text = item.label,
                color = contentColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
