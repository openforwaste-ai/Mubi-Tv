@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.ui.util.isRtlLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import com.nuvio.tv.ui.theme.CinemaTokens
import com.nuvio.tv.ui.theme.LocalCinemaStyle
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import com.nuvio.tv.core.streams.StreamBadgePlacement
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.ui.components.SourceChipItem
import com.nuvio.tv.ui.components.SourceChipStatus
import com.nuvio.tv.ui.components.SourceStatusFilterChip
import com.nuvio.tv.ui.components.StreamBadgeChips
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.toAbsoluteAlignment
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.launch as coroutineLaunch
import com.nuvio.tv.ui.components.RefreshFilterChip
import com.nuvio.tv.R

@Composable
internal fun StreamItem(
    stream: Stream,
    isCurrentStream: Boolean = false,
    showFileSizeBadges: Boolean = true,
    showAddonLogo: Boolean = true,
    badgePlacement: StreamBadgePlacement = StreamBadgePlacement.BOTTOM,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val cinema = LocalCinemaStyle.current
    val darkInk = false
    val unknownStreamLabel = stringResource(R.string.stream_unknown)
    val streamName = remember(stream, unknownStreamLabel) { stream.getDisplayNameOrNull() ?: unknownStreamLabel }
    val streamDescription = remember(stream) { stream.getDisplayDescription() }
    val hasBadges = stream.badges.isNotEmpty() || (showFileSizeBadges && stream.behaviorHints?.videoSize != null)
    // Pre-upscale: decode at 2× target pixels so the hardware compositor
    // has enough pixel data for smooth edges inside Card RenderNodes.
    val logoDecodeSize = remember(density) {
        with(density) { NuvioTheme.spacing.xxl.roundToPx() } * 2
    }
    val addonLogoModel = remember(context, stream.addonLogo, logoDecodeSize) {
        stream.addonLogo?.let { logo ->
            ImageRequest.Builder(context)
                .data(logo)
                .size(width = logoDecodeSize, height = logoDecodeSize)
                .memoryCacheKey("${logo}_${logoDecodeSize}x${logoDecodeSize}")
                .crossfade(true)
                .build()
        }
    }

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .focusProperties { canFocus = false },
        colors = CardDefaults.colors(
            containerColor = if (cinema) {
                if (isCurrentStream) CinemaTokens.GlassFillStrong else Color.Transparent
            } else NuvioTheme.colors.BackgroundElevated,
            focusedContainerColor = if (cinema) CinemaTokens.GlassFocused else NuvioTheme.colors.BackgroundElevated
        ),
        shape = CardDefaults.shape(shape = RoundedCornerShape(if (cinema) 18.dp else NuvioTheme.radii.md)),
        border = if (cinema) CardDefaults.border(border = Border.None, focusedBorder = Border.None) else CardDefaults.border(
            border = Border(
                border = BorderStroke(
                    NuvioTheme.spacing.hairline,
                    if (isCurrentStream) NuvioTheme.colors.Primary.copy(alpha = 0.65f) else Color.Transparent
                ),
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            ),
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(NuvioTheme.radii.md)
            )
        ),
        scale = CardDefaults.scale(focusedScale = if (cinema) 1.01f else 1.04f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(NuvioTheme.spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
            ) {
                if (hasBadges && badgePlacement == StreamBadgePlacement.TOP) {
                    StreamBadgeChips(
                        badges = stream.badges,
                        fileSizeBytes = stream.behaviorHints?.videoSize,
                        showFileSizeBadge = showFileSizeBadges
                    )
                    Spacer(modifier = Modifier.height(NuvioTheme.spacing.xxs))
                }

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        modifier = Modifier.align(streamName.contentTextDirection().toAbsoluteAlignment()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                    ) {
                        Text(
                            text = streamName,
                            style = MaterialTheme.typography.titleMedium.copy(
                                textDirection = streamName.contentTextDirection()
                            ),
                            modifier = Modifier.weight(1f, fill = false),
                            color = if (darkInk) CinemaTokens.TextOnLight else NuvioTheme.colors.TextPrimary
                        )

                        if (isCurrentStream) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(NuvioTheme.colors.Primary.copy(alpha = 0.2f))
                                    .padding(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xs)
                            ) {
                                Text(
                                    text = stringResource(R.string.sources_playing),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (darkInk) CinemaTokens.TextOnLight else NuvioTheme.colors.Primary
                                )
                            }
                        }
                    }
                }

                streamDescription?.let { description ->
                    if (description != streamName) {
                        Text(
                            text = description,
                            modifier = Modifier.align(description.contentTextDirection().toAbsoluteAlignment()),
                            style = MaterialTheme.typography.bodySmall.copy(
                                textDirection = description.contentTextDirection()
                            ),
                            color = if (darkInk) CinemaTokens.TextOnLight.copy(alpha = 0.78f) else NuvioTheme.extendedColors.textSecondary
                        )
                    }
                }

                if (hasBadges && badgePlacement == StreamBadgePlacement.BOTTOM) {
                    StreamBadgeChips(
                        badges = stream.badges,
                        fileSizeBytes = stream.behaviorHints?.videoSize,
                        showFileSizeBadge = showFileSizeBadges,
                        modifier = Modifier.padding(top = NuvioTheme.spacing.xxs)
                    )
                }
            }

            if (showAddonLogo) {
                Column(
                    horizontalAlignment = Alignment.End
                ) {
                    if (addonLogoModel != null) {
                        AsyncImage(
                            model = addonLogoModel,
                            // Decorative: the addon name is announced by the sibling Text below,
                            // so naming the logo too would duplicate it in the merged card.
                            contentDescription = null,
                            modifier = Modifier
                                .size(NuvioTheme.spacing.xxl)
                                .clip(RoundedCornerShape(NuvioTheme.radii.xs)),
                            contentScale = ContentScale.Fit
                        )
                    }

                    Spacer(modifier = Modifier.height(NuvioTheme.spacing.xs))

                    Text(
                        text = stream.addonName,
                        style = MaterialTheme.typography.labelSmall.copy(
                            textDirection = stream.addonName.contentTextDirection()
                        ),
                        color = if (darkInk) CinemaTokens.TextOnLight.copy(alpha = 0.65f) else NuvioTheme.extendedColors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Chips sit in a LazyRow, so a chip scrolled out of view has no focus node and
 * requestFocus() on it fails without moving focus. Scroll it into the row first.
 */
internal suspend fun LazyListState.focusChip(index: Int, chipFocusRequesters: List<FocusRequester>): Boolean {
    val requester = chipFocusRequesters.getOrNull(index) ?: return false
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) {
        scrollToItem(index)
        withFrameNanos {}
    }
    return runCatching { requester.requestFocus() }.getOrDefault(false)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun AddonFilterChips(
    addons: List<String>,
    sourceChips: List<SourceChipItem> = emptyList(),
    selectedAddon: String?,
    isStillFetching: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    onAddonSelected: (String?) -> Unit,
    chipListState: LazyListState = rememberLazyListState(),
    debugTag: String = "AddonFilterChips"
) {
    val chipMap = sourceChips.associateBy { it.name }
    val orderedNames = remember(addons, sourceChips) {
        buildList {
            addAll(addons)
            sourceChips.forEach { chip -> if (chip.name !in this) add(chip.name) }
        }
    }
    // When the selected add-on disappears, fall back to the last available one.
    LaunchedEffect(selectedAddon, orderedNames) {
        if (selectedAddon != null && selectedAddon !in orderedNames && orderedNames.isNotEmpty()) {
            onAddonSelected(orderedNames.last())
        }
    }

    LazyRow(
        state = chipListState,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg),
        contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.sm, vertical = NuvioTheme.spacing.xs)
    ) {
        if (onRefresh != null) {
            item {
                RefreshFilterChip(
                    onClick = onRefresh,
                    isLoading = isStillFetching,
                    modifier = Modifier.focusProperties { canFocus = false }
                )
            }
        }

        item {
            SourceStatusFilterChip(
                name = stringResource(R.string.stream_filter_all),
                isSelected = selectedAddon == null,
                status = SourceChipStatus.SUCCESS,
                isSelectable = true,
                onClick = { onAddonSelected(null) },
                modifier = Modifier.focusProperties { canFocus = false }
            )
        }

        items(orderedNames.size) { i ->
            val addon = orderedNames[i]
            val chipStatus = chipMap[addon]?.status ?: SourceChipStatus.SUCCESS
            val isSelectable = addon in addons && chipStatus == SourceChipStatus.SUCCESS
            SourceStatusFilterChip(
                name = addon,
                isSelected = selectedAddon == addon,
                status = chipStatus,
                isSelectable = isSelectable,
                onClick = { if (isSelectable) onAddonSelected(addon) },
                modifier = Modifier.focusProperties { canFocus = false }
            )
        }
    }
}
