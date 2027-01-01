package com.nuvio.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.Border
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.ui.screens.player.PlayerFocusStyle

/**
 * True for everything composed inside the player, dialogs included, so components shared with
 * other screens can take the player's look there and keep their own elsewhere.
 */
val LocalPlayerChrome = staticCompositionLocalOf { false }

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun playerDialogButtonColors(primary: Boolean = false) = ButtonDefaults.colors(
    containerColor = if (primary) PlayerFocusStyle.Selected else Color.Transparent,
    contentColor = Color.White,
    focusedContainerColor = PlayerFocusStyle.Fill,
    focusedContentColor = Color.White
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun playerDialogButtonBorder() = ButtonDefaults.border(
    focusedBorder = Border(PlayerFocusStyle.Stroke, shape = PlayerFocusStyle.Pill)
)
