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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.core.player.preferredDesiredAudioOptions
import com.nuvio.tv.core.player.allDesiredAudioLanguageOptions
import com.nuvio.tv.core.player.normalizeOriginalAudioLanguageCode
import com.nuvio.tv.domain.model.Subtitle
import java.util.Locale

/**
 * ClipBox-style centered popup cards for the touch player: audio
 * (available in-file tracks and desired languages side by side) and
 * subtitles (options root with Language / Appearance / Timing pages
 * inside the same popup window). Rendered inside the player box, so
 * they stay confined to it even in the half-screen windowed player;
 * tapping outside the card dismisses back to the control panel.
 *
 * The card width is capped per popup (see [ClipPopupScrim]) so it
 * never stretches across a wide landscape box; height wraps content.
 */
internal enum class ClipPopup { None, Audio, Subtitles }

internal enum class ClipSubPage { Root, Language, Appearance, Timing }

private val ClipCardBg = PlayerFocusStyle.Panel
private val ClipMuted = Color.White.copy(alpha = 0.55f)

@Composable
internal fun ClipPopupScrim(
    onDismiss: () -> Unit,
    maxWidth: Dp = 420.dp,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 240.dp, max = maxWidth)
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
private fun ClipOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 4.dp),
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
        Column(modifier = Modifier.padding(start = 16.dp)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = ClipMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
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

@Composable
private fun ClipPageHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Filled.ArrowBack,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .clickable { onBack() }
                .padding(2.dp)
        )
        Text(
            text = title,
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 10.dp)
        )
    }
}

@Composable
private fun ClipSectionLabel(text: String) {
    Text(
        text = text,
        color = ClipMuted,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)
    )
}

/** Language display name for a track (e.g. "Hindi"), code when known. */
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

/** Trimmed available-audio label: language only, e.g. "Hindi" / "Hindi dubbed". */
private fun trimmedAudioLabel(track: TrackInfo, originalCode: String?): String {
    val (langCode, langNameRaw) = trackLanguageName(track)
    val langName = langNameRaw ?: track.name
    val dubbed = langCode != null && originalCode != null && langCode != originalCode
    return if (dubbed) "$langName dubbed" else langName
}

@Composable
internal fun ClipAudioPopup(
    state: PlayerUiState,
    originalCode: String?,
    onSelectTrack: (Int) -> Unit,
    onSelectDesired: (String) -> Unit,
    onHideAllLanguages: () -> Unit,
    onAdvanced: () -> Unit,
    secondary: SecondaryAudioState = SecondaryAudioState(),
    onSelectSecondary: (String) -> Unit = {}
) {
    val tracks = state.serverAudioTracks.ifEmpty { state.audioTracks }
    val anySelected = tracks.any { it.isSelected }
    // Desired audio: the short column (Original / Hindi / English /
    // More). More opens the full list. Tapping a language stops
    // playback at once and replays from the best matching stream;
    // once one plays, nothing checks the audio again.
    val showAllLanguages = state.showAllAudioLanguages
    val labels = if (showAllLanguages) {
        state.allAudioLanguageOptions.ifEmpty { allDesiredAudioLanguageOptions(originalCode) }
    } else {
        state.desiredAudioLanguageOptions.ifEmpty { preferredDesiredAudioOptions(originalCode) }
    }
    val desiredSelected = state.playingAudioLanguageLabel
    Column {
        Text(
            text = stringResource(R.string.player_pick_audio_title),
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(modifier = Modifier.width(196.dp)) {
                Text(
                    text = stringResource(R.string.player_audio_available),
                    color = ClipMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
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
                            label = trimmedAudioLabel(track, originalCode),
                            selected = selected
                        ) { onSelectTrack(track.index) }
                    }
                    secondary.entries.forEach { entry ->
                        ClipRadioRow(
                            label = secondaryAudioLabel(entry, secondary),
                            selected = entry.code == secondary.activeCode
                        ) { onSelectSecondary(entry.code) }
                    }
                }
            }
            Column(modifier = Modifier.width(196.dp)) {
                Text(
                    text = stringResource(R.string.player_audio_desired),
                    color = ClipMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (showAllLanguages) {
                        ClipRadioRow(
                            label = stringResource(R.string.audio_desired_back),
                            selected = false
                        ) { onHideAllLanguages() }
                    }
                    labels.forEach { label ->
                        ClipRadioRow(
                            label = label,
                            selected = label.equals(desiredSelected, ignoreCase = true)
                        ) { onSelectDesired(label) }
                    }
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
internal fun ClipSubtitlesPopup(
    state: PlayerUiState,
    page: ClipSubPage,
    onPageChange: (ClipSubPage) -> Unit,
    onToggleSubtitles: (Boolean) -> Unit,
    onOpenAutoSync: () -> Unit,
    onSelectInternal: (Int) -> Unit,
    onSelectAddon: (Subtitle) -> Unit,
    onDisableSubtitles: () -> Unit,
    onStyleEvent: (PlayerEvent) -> Unit,
    onAdjustDelay: (Int) -> Unit,
    onResetDelay: () -> Unit
) {
    when (page) {
        ClipSubPage.Root -> ClipSubtitlesRoot(
            state = state,
            onToggleSubtitles = onToggleSubtitles,
            onOpenLanguage = { onPageChange(ClipSubPage.Language) },
            onOpenAutoSync = onOpenAutoSync,
            onOpenAppearance = { onPageChange(ClipSubPage.Appearance) },
            onOpenTiming = { onPageChange(ClipSubPage.Timing) }
        )
        ClipSubPage.Language -> ClipSubtitlesLanguagePage(
            state = state,
            onBack = { onPageChange(ClipSubPage.Root) },
            onSelectInternal = { index ->
                onSelectInternal(index)
                onPageChange(ClipSubPage.Root)
            },
            onSelectAddon = { subtitle ->
                onSelectAddon(subtitle)
                onPageChange(ClipSubPage.Root)
            },
            onDisable = {
                onDisableSubtitles()
                onPageChange(ClipSubPage.Root)
            }
        )
        ClipSubPage.Appearance -> ClipSubtitlesAppearancePage(
            state = state,
            onBack = { onPageChange(ClipSubPage.Root) },
            onStyleEvent = onStyleEvent
        )
        ClipSubPage.Timing -> ClipSubtitlesTimingPage(
            state = state,
            onBack = { onPageChange(ClipSubPage.Root) },
            onAdjustDelay = onAdjustDelay,
            onResetDelay = onResetDelay
        )
    }
}

@Composable
private fun ClipSubtitlesRoot(
    state: PlayerUiState,
    onToggleSubtitles: (Boolean) -> Unit,
    onOpenLanguage: () -> Unit,
    onOpenAutoSync: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenTiming: () -> Unit
) {
    val tracks = state.serverSubtitleTracks.ifEmpty { state.subtitleTracks }
    val subsOn = state.selectedAddonSubtitle != null ||
        tracks.any { it.isSelected } ||
        (state.selectedSubtitleTrackIndex >= 0 && state.subtitleTracks.isNotEmpty())
    val selectedName = state.selectedAddonSubtitle?.getDisplayLanguage()?.takeIf { it.isNotBlank() }
        ?: tracks.firstOrNull { it.isSelected }?.let { trackLanguageName(it).second }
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
            // Enable/disable subtitles, always at the top of the list.
            ClipMenuRow(
                icon = Icons.Filled.Subtitles,
                label = stringResource(
                    if (subsOn) R.string.player_subtitles_turn_off
                    else R.string.player_subtitles_turn_on
                )
            ) { onToggleSubtitles(!subsOn) }
            ClipMenuRow(
                icon = Icons.Filled.Language,
                label = stringResource(R.string.player_subs_language)
            ) { onOpenLanguage() }
            ClipMenuRow(
                icon = Icons.Filled.AutoFixHigh,
                label = stringResource(R.string.player_subs_auto_sync)
            ) { onOpenAutoSync() }
            ClipMenuRow(
                icon = Icons.Filled.Search,
                label = stringResource(R.string.player_subs_find_online)
            ) { onOpenLanguage() }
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

@Composable
private fun ClipSubtitlesLanguagePage(
    state: PlayerUiState,
    onBack: () -> Unit,
    onSelectInternal: (Int) -> Unit,
    onSelectAddon: (Subtitle) -> Unit,
    onDisable: () -> Unit
) {
    val internalTracks = state.serverSubtitleTracks.ifEmpty { state.subtitleTracks }
    val selectedInternalIndex = if (state.serverSubtitleTracks.isEmpty()) {
        state.selectedSubtitleTrackIndex
    } else {
        internalTracks.firstOrNull { it.isSelected }?.index ?: -1
    }
    val currentKey = selectedSubtitleLanguageKey(
        internalTracks = internalTracks,
        selectedInternalIndex = selectedInternalIndex,
        selectedAddonSubtitle = state.selectedAddonSubtitle
    )
    val style = state.editableSubtitleStyle
    val noneLabel = stringResource(R.string.subtitle_none)
    val unknownLabel = stringResource(R.string.subtitle_language_unknown)
    val builtInLabel = stringResource(R.string.subtitle_built_in)
    val forcedLabel = stringResource(R.string.sub_forced_lang)
    val languageItems = remember(
        internalTracks,
        state.addonSubtitles,
        style.preferredLanguage,
        style.secondaryPreferredLanguage,
        style.showOnlyPreferredLanguages,
        currentKey
    ) {
        buildSubtitleLanguageRailItems(
            internalTracks = internalTracks,
            addonSubtitles = state.addonSubtitles,
            preferredLanguage = style.preferredLanguage,
            secondaryPreferredLanguage = style.secondaryPreferredLanguage,
            showOnlyPreferredLanguages = style.showOnlyPreferredLanguages,
            currentLanguageKey = currentKey,
            noneLabel = noneLabel,
            unknownLabel = unknownLabel
        )
    }
    var browsedKey by remember { mutableStateOf<String?>(null) }
    val displayKey = browsedKey?.takeIf { key -> languageItems.any { it.key == key } }
        ?: currentKey.takeIf { key -> languageItems.any { it.key == key } }
        ?: languageItems.firstOrNull { it.key != SubtitleOffLanguageKey }?.key
        ?: SubtitleOffLanguageKey
    val selectedOptionId = selectedSubtitleOptionId(
        internalTracks = internalTracks,
        selectedInternalIndex = selectedInternalIndex,
        selectedAddonSubtitle = state.selectedAddonSubtitle
    )
    val options = remember(
        displayKey,
        internalTracks,
        state.addonSubtitles,
        state.installedSubtitleAddonOrder,
        selectedOptionId
    ) {
        buildSubtitleOptionRailItems(
            selectedLanguageKey = displayKey,
            internalTracks = internalTracks,
            addonSubtitles = state.addonSubtitles,
            installedAddonOrder = state.installedSubtitleAddonOrder,
            selectedOptionId = selectedOptionId,
            builtInLabel = builtInLabel,
            forcedLabel = forcedLabel,
            unknownLabel = unknownLabel
        )
    }
    Column {
        ClipPageHeader(
            title = stringResource(R.string.player_subs_language),
            onBack = onBack
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .width(158.dp)
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                languageItems.forEach { item ->
                    ClipRadioRow(
                        label = item.label,
                        selected = item.key == displayKey
                    ) {
                        if (item.key == SubtitleOffLanguageKey) {
                            onDisable()
                        } else {
                            browsedKey = item.key
                        }
                    }
                }
            }
            Column(
                modifier = Modifier
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (state.isLoadingAddonSubtitles) {
                    Text(
                        text = stringResource(R.string.player_subtype_loading),
                        color = ClipMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                    )
                }
                options.forEach { option ->
                    val sub = listOfNotNull(
                        option.sourceLabel.takeIf { it.isNotBlank() },
                        option.meta,
                        option.formatBadge
                    ).joinToString(" · ").takeIf { it.isNotBlank() }
                    ClipOptionRow(
                        title = option.title,
                        subtitle = sub,
                        selected = option.isSelected
                    ) {
                        when (option.kind) {
                            SubtitleOptionKind.INTERNAL ->
                                option.internalTrackIndex?.let(onSelectInternal)
                            SubtitleOptionKind.ADDON ->
                                option.addonSubtitle?.let(onSelectAddon)
                        }
                    }
                }
                if (options.isEmpty() && !state.isLoadingAddonSubtitles &&
                    displayKey != SubtitleOffLanguageKey
                ) {
                    Text(
                        text = stringResource(R.string.player_subtype_no_tracks),
                        color = ClipMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ClipChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.08f))
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else Color.White,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ClipColorDot(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 3.dp else 0.dp,
                color = Color.White,
                shape = CircleShape
            )
            .clickable { onClick() }
    )
}

@Composable
private fun ClipToggleRow(label: String, on: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 15.sp
        )
        Text(
            text = stringResource(
                if (on) R.string.subtitle_style_on else R.string.subtitle_style_off
            ),
            color = if (on) Color.White else ClipMuted,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ClipSubtitlesAppearancePage(
    state: PlayerUiState,
    onBack: () -> Unit,
    onStyleEvent: (PlayerEvent) -> Unit
) {
    val style = state.editableSubtitleStyle
    val backgroundOn = Color(style.backgroundColor).alpha > 0f
    var showCustomColors by remember { mutableStateOf(false) }
    val customColors = remember {
        (SubtitleBackgroundColorPresets + SubtitleOutlineColorPresets)
            .distinctBy { it.toArgb() }
            .filter { extra -> SubtitleTextColorPresets.none { it.toArgb() == extra.toArgb() } }
    }
    val sizeOptions = listOf(
        stringResource(R.string.player_subtype_small) to 80,
        stringResource(R.string.player_subtype_normal) to 120,
        stringResource(R.string.player_subtype_large) to 160,
        stringResource(R.string.player_subtype_huge) to 200
    )
    val previewSp = (style.size * 0.14f).coerceIn(12f, 30f).sp
    Column(
        modifier = Modifier
            .heightIn(max = 520.dp)
            .verticalScroll(rememberScrollState())
    ) {
        ClipPageHeader(
            title = stringResource(R.string.player_subs_appearance),
            onBack = onBack
        )
        Spacer(modifier = Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    if (backgroundOn) Color(style.backgroundColor)
                    else Color(0xFF141416)
                )
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.player_subtype_preview),
                color = Color(style.textColor),
                fontSize = previewSp,
                fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        ClipSectionLabel(stringResource(R.string.subtitle_style_font_size))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            sizeOptions.forEach { (label, value) ->
                ClipChoiceChip(
                    label = label,
                    selected = style.size == value,
                    modifier = Modifier.weight(1f)
                ) { onStyleEvent(PlayerEvent.OnSetSubtitleSize(value)) }
            }
        }
        ClipSectionLabel(stringResource(R.string.player_subtype_position))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ClipChoiceChip(
                label = stringResource(R.string.player_subtype_lower),
                selected = false,
                modifier = Modifier.weight(1f)
            ) {
                onStyleEvent(
                    PlayerEvent.OnSetSubtitleVerticalOffset(style.verticalOffset - 5)
                )
            }
            ClipChoiceChip(
                label = stringResource(R.string.player_subtype_higher),
                selected = false,
                modifier = Modifier.weight(1f)
            ) {
                onStyleEvent(
                    PlayerEvent.OnSetSubtitleVerticalOffset(style.verticalOffset + 5)
                )
            }
        }
        ClipSectionLabel(stringResource(R.string.subtitle_style_text_color))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SubtitleTextColorPresets.forEach { preset ->
                ClipColorDot(
                    color = preset,
                    selected = preset.toArgb() == style.textColor
                ) { onStyleEvent(PlayerEvent.OnSetSubtitleTextColor(preset.toArgb())) }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.player_subtype_custom_color),
            color = Color.White,
            fontSize = 14.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable { showCustomColors = !showCustomColors }
                .padding(vertical = 8.dp, horizontal = 4.dp)
        )
        if (showCustomColors) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                customColors.forEach { preset ->
                    ClipColorDot(
                        color = preset,
                        selected = preset.toArgb() == style.textColor
                    ) { onStyleEvent(PlayerEvent.OnSetSubtitleTextColor(preset.toArgb())) }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        ClipToggleRow(
            label = stringResource(R.string.subtitle_style_bold),
            on = style.bold
        ) { onStyleEvent(PlayerEvent.OnSetSubtitleBold(!style.bold)) }
        ClipToggleRow(
            label = stringResource(R.string.player_subtype_background),
            on = backgroundOn
        ) {
            onStyleEvent(
                PlayerEvent.OnSetSubtitleBackgroundColor(
                    if (backgroundOn) 0
                    else subtitleBackgroundColorFor(Color.Black, style.backgroundColor)
                )
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.subtitle_style_reset),
                color = ClipMuted,
                fontSize = 14.sp,
                modifier = Modifier
                    .clickable { onStyleEvent(PlayerEvent.OnResetSubtitleDefaults) }
                    .padding(vertical = 10.dp, horizontal = 4.dp)
            )
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .clickable { onBack() }
                    .padding(horizontal = 22.dp, vertical = 10.dp)
            ) {
                Text(
                    text = stringResource(R.string.player_subtype_done),
                    color = Color.Black,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

private fun formatClipDelay(ms: Int): String {
    val sign = when {
        ms > 0 -> "+"
        ms < 0 -> "-"
        else -> ""
    }
    val abs = kotlin.math.abs(ms)
    val whole = abs / 1000
    val frac = (abs % 1000).toString().padStart(3, '0').trimEnd('0')
    return if (frac.isEmpty()) "$sign${whole}s" else "$sign$whole.${frac}s"
}

@Composable
private fun ClipSubtitlesTimingPage(
    state: PlayerUiState,
    onBack: () -> Unit,
    onAdjustDelay: (Int) -> Unit,
    onResetDelay: () -> Unit
) {
    val delayMs = state.subtitleDelayMs
    Column {
        ClipPageHeader(
            title = stringResource(R.string.player_subs_timing),
            onBack = onBack
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = formatClipDelay(delayMs),
            color = Color.White,
            fontSize = 30.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(-500, -100, 100, 500).forEach { delta ->
                ClipChoiceChip(
                    label = formatClipDelay(delta),
                    selected = false,
                    modifier = Modifier.weight(1f)
                ) { onAdjustDelay(delta) }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ClipChoiceChip(
                label = stringResource(R.string.player_subtype_delay_earlier),
                selected = false,
                modifier = Modifier.weight(1f)
            ) { onAdjustDelay(-100) }
            ClipChoiceChip(
                label = stringResource(R.string.player_subtype_delay_later),
                selected = false,
                modifier = Modifier.weight(1f)
            ) { onAdjustDelay(100) }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.subtitle_style_reset),
                color = ClipMuted,
                fontSize = 14.sp,
                modifier = Modifier
                    .clickable { onResetDelay() }
                    .padding(vertical = 10.dp, horizontal = 4.dp)
            )
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .clickable { onBack() }
                    .padding(horizontal = 22.dp, vertical = 10.dp)
            ) {
                Text(
                    text = stringResource(R.string.player_subtype_done),
                    color = Color.Black,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
