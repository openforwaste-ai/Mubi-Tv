package com.nuvio.tv.ui.screens.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.unit.dp

/**
 * The one look of the player: controls are bare at rest, and whatever the remote is on gets a
 * see-through circle or pill with a thin edge. Touch shows no highlight at all.
 */
internal object PlayerFocusStyle {
    /** Behind the focused control. */
    val Fill = Color.White.copy(alpha = 0.18f)

    /** Marks the chosen entry of a list; no edge, so it cannot pass for focus. */
    val Selected = Color.White.copy(alpha = 0.10f)

    /** Background of popups and side panels. */
    val Panel = Color.Black.copy(alpha = 0.88f)

    val Edge = Color.White.copy(alpha = 0.9f)
    val EdgeWidth = 1.dp
    val Stroke = BorderStroke(EdgeWidth, Edge)
    val Pill = RoundedCornerShape(50)
}

/** Draws the focus circle or pill behind the content while [focused]. */
internal fun Modifier.playerFocus(focused: Boolean, shape: Shape = CircleShape): Modifier =
    if (focused) {
        background(PlayerFocusStyle.Fill, shape).border(PlayerFocusStyle.EdgeWidth, PlayerFocusStyle.Edge, shape)
    } else {
        this
    }

/** Replaces ripples and press/focus tints for the controls drawn over the video. */
internal object NoPlayerIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {}

    override fun equals(other: Any?): Boolean = other === this

    override fun hashCode(): Int = -1
}
