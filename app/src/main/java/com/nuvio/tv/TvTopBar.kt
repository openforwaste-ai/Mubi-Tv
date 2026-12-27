package com.nuvio.tv

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
}

/**
 * The TV main navigation: a slim glass pill anchored to the top-right
 * (like the reference apps), working like the phone bottom bar. There is
 * no sidebar on TV in any layout — this bar is the only destination
 * switcher. With a haze state the pill blurs the content behind it, so
 * the fog adapts to the backdrop (light over a bright hero, dark over
 * poster rows); without one it falls back to a plain translucent fill.
 * Tabs follow the app's own order and the reorder/hide settings;
 * the bar is end-anchored, so hiding tabs widens the left gap while the
 * right margin never moves. The selected (and focused) item becomes a
 * white pill with icon + label; idle destinations show just their label
 * and Settings is icon-only after a divider. Down lands on the hero Play
 * button while Home is shown. The bar stays put on Home — it never
 * auto-hides while focus moves through the hero or poster rows.
 */
@Composable
internal fun TvTopNavBar(
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    drawerItemFocusRequesters: Map<String, FocusRequester>,
    onItemClick: (DrawerItem) -> Unit,
    onItemFocused: (Int) -> Unit = {},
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
    // rememberSaveable so returning from detail/player pages restores the
    // previous focus instead of yanking it back to the bar.
    var initialFocusDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialFocusDone && selectedDrawerRoute == Screen.Home.route) {
            initialFocusDone = true
            // Let the home content settle its own first focus, then the bar
            // (the entry point) wins on a cold start.
            delay(300)
            homeRequester?.let { runCatching { it.requestFocus() } }
        }
    }
    val pillShape = RoundedCornerShape(50)
    // Tracked from item focus gains so the bar's own ends are hard dead
    // ends: Left on the first tab / Right on the last tab is swallowed
    // and focus stays in the bar. Up is swallowed too (nothing above the
    // bar) — Down is the only way out of the bar into the content.
    val focusedIndex = remember { mutableIntStateOf(-1) }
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
            .background(
                Color(0xFF0D0F12).copy(alpha = if (hazeState != null) 0.30f else 0.52f),
                pillShape
            )
            .border(1.dp, Color.White.copy(alpha = 0.20f), pillShape)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else if (event.key == Key.DirectionDown) {
                    // Down from anywhere on the bar goes to the hero Play
                    // button (Home hero registers its requester while
                    // shown); everywhere else it falls through to the
                    // content below — Down is the only exit from the bar.
                    val hero = TvNavFocusHub.heroRequester
                    if (hero != null && runCatching { hero.requestFocus() }.isSuccess) {
                        true
                    } else {
                        false
                    }
                } else if (event.key == Key.DirectionUp) {
                    // Nothing above the bar: stay put.
                    true
                } else if (event.key == backwardKey && focusedIndex.intValue == 0) {
                    // Left edge dead end: focus stays on the first tab.
                    true
                } else if (event.key == forwardKey && focusedIndex.intValue == drawerItems.lastIndex) {
                    // Right edge dead end: focus stays on the last tab.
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
            val iconOnly = item.route == Screen.Settings.route
            if (iconOnly) {
                Box(
                    Modifier
                        .width(1.dp)
                        .size(1.dp, 20.dp)
                        .background(Color.White.copy(alpha = 0.30f))
                )
                Spacer(Modifier.width(6.dp))
            }
            TvTopNavItem(
                item = item,
                selected = selectedDrawerRoute == item.route,
                iconOnly = iconOnly,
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
    iconOnly: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
    widthScale: Float = 1f,
    heightScale: Float = 1f
) {
    var focused by remember { mutableStateOf(false) }
    val pill = selected || focused
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.08f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "tvTopNavItemScale"
    )
    val pillColor by animateColorAsState(
        targetValue = if (pill) Color.White else Color.Transparent,
        animationSpec = tween(durationMillis = 160),
        label = "tvTopNavPill"
    )
    val contentColor = if (pill) Color.Black else Color.White.copy(alpha = 0.92f)
    val pillShape = RoundedCornerShape(50)

    Row(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(pillShape)
            .background(pillColor, pillShape)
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
            .padding(horizontal = (if (pill) 14.dp else 10.dp) * widthScale, vertical = 8.dp * heightScale),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconOnly) {
            DrawerItemIcon(
                iconRes = item.iconRes,
                icon = item.icon,
                tint = contentColor,
                modifier = Modifier.size(20.dp * (1f + (widthScale.coerceIn(0.7f, 2.0f) - 1f) * 0.35f))
            )
        } else if (pill) {
            DrawerItemIcon(
                iconRes = item.iconRes,
                icon = item.icon,
                tint = contentColor,
                modifier = Modifier.size(19.dp * (1f + (widthScale.coerceIn(0.7f, 2.0f) - 1f) * 0.35f))
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = item.label,
                color = contentColor,
                fontSize = 15.sp,
                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium
            )
        } else {
            Text(
                text = item.label,
                color = contentColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
