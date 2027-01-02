package com.nuvio.tv.ui.screens.player.secondaryaudio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun secondaryAudioLabel(entry: SecondaryAudioEntry, state: SecondaryAudioState): String {
    val detail = if (entry.code == state.activeCode) {
        if (state.buffering) "loading..." else syncText(state)
    } else {
        when (entry.status) {
            DonorStatus.SEARCHING -> "searching..."
            DonorStatus.AVAILABLE -> "tap to load"
            DonorStatus.LOADING -> "loading..."
            DonorStatus.READY -> "ready, ${entry.loadedSeconds} s loaded"
            DonorStatus.NOT_FOUND -> "not found (${entry.note}), tap to retry"
        }
    }
    return "${entry.label}  \u00B7  $detail"
}

private fun syncText(state: SecondaryAudioState): String = when (state.sync) {
    SyncStatus.MATCHING -> "matching sound..."
    SyncStatus.SYNCED -> "auto-synced"
    SyncStatus.UNSYNCED -> "not synced, use Sync audio"
    SyncStatus.MANUAL -> "manual sync"
}

/** Small card at the top, so that lips stay visible while adjusting. */
@Composable
internal fun SecondaryAudioSyncPanel(
    state: SecondaryAudioState,
    onAdjust: (Long) -> Unit,
    onAuto: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(top = 12.dp, start = 8.dp, end = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.78f))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Total shift of the sound: positive is later than the picture's own timeline.
        val shiftMs = state.userDelayMs - state.autoOffsetMs
        Text(
            text = "Sync audio: ${if (shiftMs > 0) "+" else ""}${shiftMs / 1000.0} s (${syncText(state)})",
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(-1_000L to "-1s", -100L to "-0.1s", 100L to "+0.1s", 1_000L to "+1s").forEach { (step, label) ->
                SyncButton(label) { onAdjust(step) }
            }
        }
        Text(
            text = "+ if the voice comes too early, - if it comes too late",
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 12.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SyncButton("Auto sync", onAuto)
            SyncButton("Done", onClose)
        }
    }
}

@Composable
private fun SyncButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.16f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}
