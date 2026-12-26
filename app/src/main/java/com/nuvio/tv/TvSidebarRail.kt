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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

/**
 * The TV collapsed sidebar: one floating vertical pill (ClipBox-style) with
 * our own destinations and icons — no extra symbols, logos or buttons.
 * The current page sits in a white circle; the D-pad focused item gets the
 * same white circle plus a bold ring so both states stay readable.
 * Thin dividers separate Search (top group) and Settings (bottom item),
 * mirroring the reference rail's grouping.
 */
@Composable
internal fun TvFloatingPillRail(
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    drawerItemFocusRequesters: Map<String, FocusRequester>,
    onItemClick: (DrawerItem) -> Unit,
    onItemFocused: (Int) -> Unit = {},
    onFurtherLeft: (() -> Unit)? = null,
    isRtl: Boolean = false,
    hazeState: HazeState? = null,
    widthScale: Float = 1f,
    heightScale: Float = 1f,
    modifier: Modifier = Modifier
) {
    val wScale = widthScale.coerceIn(0.7f, 1.6f)
    val hScale = heightScale.coerceIn(0.7f, 1.6f)
    Column(
        modifier = modifier
            .clip(CircleShape)
            .then(
                if (hazeState != null) {
                    Modifier.hazeEffect(state = hazeState) {
                        blurRadius = 24.dp
                        inputScale = HazeInputScale.Fixed(0.66f)
                    }
                } else {
                    Modifier
                }
            )
            .background(Color(0xFF0D0F12).copy(alpha = 0.68f), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
            .then(
                if (onFurtherLeft != null) {
                    Modifier.onPreviewKeyEvent { event ->
                        // Further Left at the rail on TV this is unused — the pill is the only sidebar,
                        // like the phone app.
                        val openKey = if (isRtl) Key.DirectionRight else Key.DirectionLeft
                        if (event.type == KeyEventType.KeyDown && event.key == openKey) {
                            onFurtherLeft()
                            true
                        } else {
                            false
                        }
                    }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 10.dp * wScale, vertical = 12.dp * hScale),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp * hScale)
    ) {
        drawerItems.forEachIndexed { index, item ->
            if (index > 0 && (
                    item.route == Screen.Settings.route ||
                        drawerItems[index - 1].route == Screen.Search.route
                    )
            ) {
                Box(
                    Modifier
                        .width(26.dp * wScale)
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                )
            }
            TvRailItem(
                item = item,
                selected = selectedDrawerRoute == item.route,
                focusRequester = drawerItemFocusRequesters.getValue(item.route),
                onFocused = { onItemFocused(index) },
                onClick = { onItemClick(item) },
                widthScale = wScale,
                heightScale = hScale
            )
        }
    }
}

@Composable
private fun TvRailItem(
    item: DrawerItem,
    selected: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    widthScale: Float = 1f,
    heightScale: Float = 1f
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.08f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "tvRailScale"
    )
    val circleSize by animateDpAsState(
        targetValue = if (focused) 40.dp * heightScale else 44.dp * heightScale,
        animationSpec = tween(durationMillis = 160),
        label = "tvRailCircleSize"
    )
    val lit = selected || focused
    val circleColor by animateColorAsState(
        targetValue = if (lit) Color.White else Color.Transparent,
        animationSpec = tween(durationMillis = 160),
        label = "tvRailCircle"
    )
    val tint by animateColorAsState(
        targetValue = if (lit) Color.Black else Color.White.copy(alpha = 0.92f),
        animationSpec = tween(durationMillis = 160),
        label = "tvRailTint"
    )

    Box(
        modifier = Modifier
            .size(50.dp * widthScale, 50.dp * heightScale)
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
                    .size(48.dp * heightScale)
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
                modifier = Modifier.size(22.dp * heightScale)
            )
        }
    }
}
