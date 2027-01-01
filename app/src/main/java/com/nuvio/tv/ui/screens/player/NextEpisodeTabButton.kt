@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.ui.components.tvKeyClick
import androidx.compose.foundation.border
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.CinemaGlyphs
import com.nuvio.tv.ui.theme.CinemaTokens
import com.nuvio.tv.ui.theme.LocalCinemaStyle
import com.nuvio.tv.ui.theme.NuvioPrimitives
import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/**
 * Visibility rule for the next-episode tab: once the episode reaches the
 * trigger point it shows for the first 5 seconds, then only while the
 * control panel is visible (tap-to-show-controls brings it back).
 */
@Composable
internal fun rememberNextEpisodeTabVisible(
    reached: Boolean,
    controlsVisible: Boolean,
    episodeKey: String?
): Boolean {
    var timerVisible by remember(episodeKey) { mutableStateOf(false) }
    var windowDone by remember(episodeKey) { mutableStateOf(false) }
    LaunchedEffect(reached, episodeKey) {
        if (reached && !windowDone) {
            timerVisible = true
            delay(5_000)
            timerVisible = false
            windowDone = true
        }
    }
    return reached && (timerVisible || controlsVisible)
}

/**
 * Next-episode tab in the skip-intro pill's spot (TV surface): appears
 * from 90% of the episode, auto-hides after 5 seconds, and reappears
 * whenever the control panel is shown.
 */
@Composable
internal fun NextEpisodeTabButton(
    visible: Boolean,
    controlsVisible: Boolean,
    episodeKey: String?,
    suppressFocus: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shown = rememberNextEpisodeTabVisible(visible, controlsVisible, episodeKey)
    val cinema = LocalCinemaStyle.current
    val focusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }
    LaunchedEffect(shown, controlsVisible, suppressFocus) {
        if (shown && !controlsVisible && !suppressFocus) {
            runCatching { focusRequester.requestFocus() }
        }
    }
    AnimatedVisibility(
        visible = shown,
        enter = if (cinema) androidx.compose.animation.EnterTransition.None else scaleIn(tween(300), initialScale = 0.8f),
        exit = if (cinema) androidx.compose.animation.ExitTransition.None else scaleOut(tween(200), targetScale = 0.8f),
        modifier = modifier
    ) {
        Card(
            onClick = onClick,
            modifier = Modifier
                .focusRequester(focusRequester)
                .onFocusChanged { isFocused = it.isFocused },
            colors = CardDefaults.colors(
                containerColor = if (cinema) Color(0xD1202121) else NuvioPrimitives.neutral875.copy(alpha = 0.85f),
                focusedContainerColor = if (cinema) CinemaTokens.GlassFocused else NuvioTheme.colors.Secondary
            ),
            scale = if (cinema) CardDefaults.scale(focusedScale = 1.04f) else CardDefaults.scale(),
            shape = CardDefaults.shape(shape = RoundedCornerShape(if (cinema) 16.5.dp else NuvioTheme.radii.md))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = if (cinema) 8.dp else NuvioTheme.spacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!cinema) Icon(
                    imageVector = CinemaGlyphs.SkipNext,
                    contentDescription = null,
                    tint = if (isFocused) NuvioTheme.colors.OnSecondary else Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.player_next_episode_tab),
                    color = if (isFocused) NuvioTheme.colors.OnSecondary else Color.White,
                    fontSize = if (cinema) 13.sp else 14.sp,
                    fontWeight = if (cinema) FontWeight.SemiBold else null,
                    modifier = if (cinema) Modifier.padding(horizontal = 4.dp) else Modifier.padding(start = NuvioTheme.spacing.sm)
                )
            }
        }
    }
}

/** Touch variant of the next-episode tab (mirrors the touch skip pill). */
@Composable
internal fun NextEpisodeTouchTab(
    visible: Boolean,
    controlsVisible: Boolean,
    episodeKey: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onShownChange: (Boolean) -> Unit = {}
) {
    val shown = rememberNextEpisodeTabVisible(visible, controlsVisible, episodeKey)
    androidx.compose.runtime.SideEffect { onShownChange(shown) }
    if (!shown) return
    var focused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val tv = com.nuvio.tv.ui.mobile.isTvFlavorBuild
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.92f))
            .then(
                // With the controls hidden OK takes the offer, so it is outlined.
                if (tv && (focused || !controlsVisible)) Modifier.border(3.dp, Color.Black, RoundedCornerShape(10.dp))
                else Modifier
            )
            .onFocusChanged { focused = it.isFocused }
            .then(if (tv) Modifier.tvKeyClick(onClick = onClick) else Modifier)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Filled.SkipNext, null, tint = Color.Black, modifier = Modifier.size(18.dp))
            Text(
                stringResource(R.string.player_next_episode_tab),
                color = Color.Black,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
