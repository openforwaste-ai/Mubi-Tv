package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.ui.screens.player.secondaryaudio.SecondaryAudioState
import com.nuvio.tv.ui.screens.player.secondaryaudio.secondaryAudioLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.core.player.AUTO_PLAY_AUDIO_LANGUAGE_LABELS
import com.nuvio.tv.core.player.AUTO_PLAY_AUDIO_ORIGINAL_LABEL
import com.nuvio.tv.core.player.normalizeOriginalAudioLanguageCode
import com.nuvio.tv.ui.screens.stream.CinemaSource
import com.nuvio.tv.ui.screens.stream.cinemaSources
import java.util.Locale

/**
 * ClipBox-style centered popup cards for the touch player: audio
 * (in-file tracks first, then "More languages…"), quality, brightness
 * and subtitles. Rendered inside the player box, so they stay
 * confined to it even in the half-screen windowed player.
 */
internal enum class ClipPopup { None, Audio, Quality, Brightness, Subtitles }

private val ClipCardBg = PlayerFocusStyle.Panel
private val ClipMuted = Color.White.copy(alpha = 0.55f)

@Composable
internal fun ClipPopupScrim(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 560.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(ClipCardBg)
                .border(PlayerFocusStyle.EdgeWidth, PlayerFocusStyle.Edge, RoundedCornerShape(24.dp))
                .clickable { /* absorb taps so the card never dismisses itself */ }
                .padding(24.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun ClipRadioRow(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 13.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .border(
                    width = 2.dp,
                    color = Color.White.copy(alpha = if (selected) 1f else 0.45f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Box(
                    Modifier
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
        }
        Text(
            text = label,
            color = Color.White,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp)
        )
    }
}

@Composable
private fun ClipMenuRow(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            color = Color.White,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp)
        )
    }
}

private fun trackLanguageName(track: TrackInfo): Pair<String?, String?> {
    val code = normalizeOriginalAudioLanguageCode(track.language)
    val display = if (code != null) {
        Locale.forLanguageTag(code)
            .getDisplayLanguage(Locale.ENGLISH)
            ?.replaceFirstChar { it.titlecase(Locale.ENGLISH) }
            ?.takeIf { it.isNotBlank() }
    } else {
        null
    }
    return code to (display ?: track.language?.takeIf { it.isNotBlank() } ?: track.name)
}

private fun audioTrackLabel(track: TrackInfo, originalCode: String?, isSelected: Boolean): String {
    val (langCode, langName) = trackLanguageName(track)
    val channels = track.channelCount?.let { ch ->
        when (ch) {
            1 -> "1.0"
            2 -> "2.0"
            6 -> "5.1"
            8 -> "7.1"
            else -> "$ch ch"
        }
    }
    val codec = track.codec?.uppercase(Locale.US)?.takeIf { it.isNotBlank() }
    val base = listOfNotNull(langName, channels, codec).joinToString(" · ")
    val dubbed = langCode != null && originalCode != null && langCode != originalCode
    val label = if (dubbed) "$base · dubbed" else base
    return if (isSelected) label.uppercase(Locale.US) else label
}

@Composable
internal fun ClipAudioPopup(
    state: PlayerUiState,
    originalCode: String?,
    onSelectTrack: (Int) -> Unit,
    onSelectDesired: (String) -> Unit,
    onAdvanced: () -> Unit,
    secondary: SecondaryAudioState = SecondaryAudioState(),
    onSelectSecondary: (String) -> Unit = {}
) {
    var showLanguages by remember { mutableStateOf(false) }
    val tracks = state.serverAudioTracks.ifEmpty { state.audioTracks }
    val anySelected = tracks.any { it.isSelected }
    Column {
        Text(
            text = stringResource(R.string.player_pick_audio_title),
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(14.dp))
        Column(
            modifier = Modifier
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
        ) {
            tracks.forEach { track ->
                // While another stream's audio is heard, no track of this file is "on".
                val selected = secondary.activeCode == null && (track.isSelected ||
                    (!anySelected && track.index == state.selectedAudioTrackIndex))
                ClipRadioRow(
                    label = audioTrackLabel(track, originalCode, selected),
                    selected = selected
                ) { onSelectTrack(track.index) }
            }
            if (secondary.entries.isNotEmpty()) {
                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                Text(
                    text = "Audio from other streams",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 13.sp
                )
                secondary.entries.forEach { entry ->
                    val selected = entry.code == secondary.activeCode
                    ClipRadioRow(
                        label = secondaryAudioLabel(entry, secondary),
                        selected = selected
                    ) { onSelectSecondary(entry.code) }
                }
                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                Text(
                    text = "Desired audio (switches the whole stream)",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 13.sp
                )
            }
            val currentDesired = state.desiredAudioLanguages.firstOrNull()
            // Priority languages are always one tap away (not buried
            // under "More languages"): Original, Hindi, English,
            // Marathi -- the standing order. Tapping one selects the
            // track in place when this file carries it, otherwise
            // switches to the best stream that does (controller's
            // selectDesiredAudioLanguage), position preserved.
            val priorityLabels = listOf(
                AUTO_PLAY_AUDIO_ORIGINAL_LABEL,
                "Hindi", "English", "Marathi"
            )
            HorizontalDivider(
                color = Color.White.copy(alpha = 0.12f),
                modifier = Modifier.padding(vertical = 8.dp)
            )
            priorityLabels.forEach { label ->
                val selected = label.equals(currentDesired, ignoreCase = true) ||
                    tracks.any { track ->
                        track.isSelected &&
                            audioTrackLabel(track, originalCode, true)
                                .contains(label, ignoreCase = true)
                    }
                ClipRadioRow(label = label, selected = selected) {
                    onSelectDesired(label)
                }
            }
            if (!showLanguages) {
                ClipRadioRow(
                    label = stringResource(R.string.player_more_languages),
                    selected = false
                ) { showLanguages = true }
            } else {
                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                AUTO_PLAY_AUDIO_LANGUAGE_LABELS
                    .filter { label -> label !in priorityLabels }
                    .forEach { label ->
                        ClipRadioRow(
                            label = label,
                            selected = label.equals(currentDesired, ignoreCase = true)
                        ) { onSelectDesired(label) }
                    }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.player_audio_advanced),
            color = ClipMuted,
            fontSize = 14.sp,
            modifier = Modifier
                .clickable { onAdvanced() }
                .padding(vertical = 8.dp)
        )
    }
}

@Composable
internal fun ClipQualityPopup(
    state: PlayerUiState,
    mediaInfoLine1: String?,
    mediaInfoLine2: String?,
    currentQualityLabel: String?,
    onPickQuality: (Int?) -> Unit
) {
    val heights = remember(state.sourceAllStreams) {
        // Declared quality values plus heights parsed from release
        // names: many add-ons never set qualityValue, which left the
        // popup showing only "Auto" (screenshot evidence).
        val fromValues = state.sourceAllStreams.map { it.qualityValue }.filter { it > 0 }
        val fromNames = cinemaSources(state.sourceAllStreams, HashMap())
            .map { it.height }.filter { it > 0 }
        (fromValues + fromNames).distinct().sortedDescending()
    }
    Column {
        Text(
            text = stringResource(R.string.player_quality_title),
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold
        )
        if (!mediaInfoLine1.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = mediaInfoLine1, color = ClipMuted, fontSize = 13.sp, maxLines = 2)
        }
        if (!mediaInfoLine2.isNullOrBlank()) {
            Text(text = mediaInfoLine2, color = ClipMuted, fontSize = 13.sp, maxLines = 1)
        }
        Spacer(modifier = Modifier.height(14.dp))
        Column(
            modifier = Modifier
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
        ) {
            val autoLabel = stringResource(R.string.player_quality_auto)
            ClipRadioRow(
                label = if (currentQualityLabel != null) {
                    "$autoLabel ($currentQualityLabel)"
                } else {
                    autoLabel
                },
                selected = true
            ) { onPickQuality(null) }
            heights.forEach { height ->
                ClipRadioRow(
                    label = CinemaSource.heightLabel(height) ?: height.toString(),
                    selected = false
                ) { onPickQuality(height) }
            }
        }
    }
}

@Composable
internal fun ClipBrightnessPopup(
    initialBrightness: Float,
    onBrightnessChange: (Float) -> Unit,
    onSystemBrightness: () -> Unit,
    onClose: () -> Unit
) {
    var value by remember(initialBrightness) { mutableFloatStateOf(initialBrightness) }
    Column {
        Text(
            text = stringResource(R.string.player_brightness_title),
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(18.dp))
        Slider(
            value = value,
            onValueChange = { newValue ->
                value = newValue
                onBrightnessChange(newValue)
            },
            valueRange = 0.05f..1f,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.35f)
            )
        )
        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable {
                        onSystemBrightness()
                        onClose()
                    }
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(
                    text = stringResource(R.string.player_use_system_brightness),
                    color = Color.White,
                    fontSize = 15.sp
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.14f))
                    .clickable { onClose() }
                    .padding(horizontal = 26.dp, vertical = 12.dp)
            ) {
                Text(
                    text = stringResource(R.string.player_ok),
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
internal fun ClipSubtitlesPopup(
    state: PlayerUiState,
    onToggleSubtitles: (Boolean) -> Unit,
    onOpenOverlay: () -> Unit,
    onOpenAutoSync: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenTiming: () -> Unit
) {
    val tracks = state.serverSubtitleTracks.ifEmpty { state.subtitleTracks }
    val subsOn = tracks.any { it.isSelected } ||
        (state.selectedSubtitleTrackIndex >= 0 && state.subtitleTracks.isNotEmpty())
    val selectedName = tracks.firstOrNull { it.isSelected }?.let { trackLanguageName(it).second }
        ?: state.subtitleTracks.getOrNull(state.selectedSubtitleTrackIndex)
            ?.let { trackLanguageName(it).second }
    val status = when {
        !selectedName.isNullOrBlank() -> selectedName
        state.isLoadingAddonSubtitles -> stringResource(R.string.player_subs_preparing)
        else -> stringResource(R.string.player_subs_off)
    }
    Column {
        Text(
            text = stringResource(R.string.player_btn_subtitles),
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.player_subtitles_options),
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Column(
            modifier = Modifier
                .heightIn(max = 400.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (tracks.isNotEmpty()) {
                ClipMenuRow(
                    icon = Icons.Filled.Subtitles,
                    label = stringResource(
                        if (subsOn) R.string.player_subtitles_turn_off
                        else R.string.player_subtitles_turn_on
                    )
                ) { onToggleSubtitles(!subsOn) }
            }
            ClipMenuRow(
                icon = Icons.Filled.Language,
                label = stringResource(R.string.player_subs_language)
            ) { onOpenOverlay() }
            ClipMenuRow(
                icon = Icons.Filled.AutoFixHigh,
                label = stringResource(R.string.player_subs_auto_sync)
            ) { onOpenAutoSync() }
            ClipMenuRow(
                icon = Icons.Filled.Search,
                label = stringResource(R.string.player_subs_find_online)
            ) { onOpenOverlay() }
            ClipMenuRow(
                icon = Icons.Filled.Palette,
                label = stringResource(R.string.player_subs_appearance)
            ) { onOpenAppearance() }
            ClipMenuRow(
                icon = Icons.Filled.Sync,
                label = stringResource(R.string.player_subs_timing)
            ) { onOpenTiming() }
        }
        HorizontalDivider(
            color = Color.White.copy(alpha = 0.12f),
            modifier = Modifier.padding(top = 10.dp)
        )
        Row(modifier = Modifier.padding(top = 12.dp)) {
            Text(
                text = stringResource(R.string.player_btn_subtitles),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = " · $status",
                color = ClipMuted,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
