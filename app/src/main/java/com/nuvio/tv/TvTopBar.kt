package com.nuvio.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.components.tvKeyClick
import com.nuvio.tv.ui.navigation.Screen
import kotlinx.coroutines.delay

/**
 * Shared TV focus handoff points between the top navigation bar and the
 * home hero. The hero registers its own requester while Home is shown so
 * Down from the top bar can land on its Play button; the top bar registers
 * its Home item so Up from the hero can return to it. Both are pure
 * requester references (no composition state) and are cleared on dispose.
 */
internal object TvNavFocusHub {
    var heroRequester: FocusRequester? = null
    var topHomeRequester: FocusRequester? = null
}

/**
 * The TV main navigation: a horizontal pill floating at the top edge,
 * working exactly like the phone bottom bar. There is no sidebar on TV in
 * any layout — this bar is the only destination switcher. Tabs follow the
 * same list (and the same hidden-tab setting) as every other navigation
 * surface. Left/right at the bar ends are dead ends; Down lands on the
 * hero Play button while Home is shown.
 */
@Composable
internal fun TvTopNavBar(
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    drawerItemFocusRequesters: Map<String, FocusRequester>,
    onItemClick: (DrawerItem) -> Unit,
    onItemFocused: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val homeRequester = drawerItemFocusRequesters[Screen.Home.route]
    DisposableEffect(homeRequester) {
        TvNavFocusHub.topHomeRequester = homeRequester
        onDispose {
            if (TvNavFocusHub.topHomeRequester === homeRequester) {
                TvNavFocusHub.topHomeRequester = null
            }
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
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(Color(0xFF0D0F12).copy(alpha = 0.68f), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
            .onPreviewKeyEvent { event ->
                // Down from anywhere on the bar goes to the hero Play
                // button (Home hero registers its requester while shown);
                // everywhere else the key falls through to spatial focus.
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                    val hero = TvNavFocusHub.heroRequester
                    if (hero != null && runCatching { hero.requestFocus() }.isSuccess) {
                        true
                    } else {
                        false
                    }
                } else {
                    false
                }
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        drawerItems.forEachIndexed { index, item ->
            TvTopNavItem(
                item = item,
                selected = selectedDrawerRoute == item.route,
                focusRequester = drawerItemFocusRequesters.getValue(item.route),
                onFocused = { onItemFocused(index) },
                onClick = { onItemClick(item) }
            )
        }
    }
}

@Composable
private fun TvTopNavItem(
    item: DrawerItem,
    selected: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit = {},
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.12f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "tvTopNavItemScale"
    )
    val circleSize by animateDpAsState(
        targetValue = if (focused) 40.dp else 44.dp,
        animationSpec = tween(durationMillis = 160),
        label = "tvTopNavCircleSize"
    )
    val lit = selected || focused
    val circleColor by animateColorAsState(
        targetValue = if (lit) Color.White else Color.Transparent,
        animationSpec = tween(durationMillis = 160),
        label = "tvTopNavCircle"
    )
    val tint by animateColorAsState(
        targetValue = if (lit) Color.Black else Color.White.copy(alpha = 0.92f),
        animationSpec = tween(durationMillis = 160),
        label = "tvTopNavTint"
    )

    Box(
        modifier = Modifier
            .size(50.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin.Center
            }
            .focusRequester(focusRequester)
            .focusProperties { canFocus = true }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .tvKeyClick { onClick() }
            .clickable { onClick() }
            .semantics {
                contentDescription = item.label
                role = Role.Tab
                this.selected = selected
            },
        contentAlignment = Alignment.Center
    ) {
        if (focused) {
            Box(
                Modifier
                    .size(48.dp)
                    .border(3.5.dp, Color.White, CircleShape)
            )
        }
        Box(
            Modifier
                .size(circleSize)
                .background(circleColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            DrawerItemIcon(
                iconRes = item.iconRes,
                icon = item.icon,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
