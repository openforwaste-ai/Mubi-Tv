@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.player.indexOfPlayingSource
import com.nuvio.tv.ui.theme.LocalCinemaStyle
import com.nuvio.tv.ui.theme.CinemaTokens
import com.nuvio.tv.ui.util.isRtlLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import androidx.compose.ui.input.key.key
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.SourceChipStatus
import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.ui.util.localizeEpisodeTitle
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.ui.screens.stream.CinemaSource
import com.nuvio.tv.ui.screens.stream.ClipServerRow
import com.nuvio.tv.ui.screens.stream.ClipServerTabs
import com.nuvio.tv.ui.screens.stream.ServerTab
import com.nuvio.tv.ui.screens.stream.groupedByServerLanguage
import com.nuvio.tv.ui.screens.stream.isFastLoadConfident
import com.nuvio.tv.ui.screens.stream.isServerFastLoadReady
import com.nuvio.tv.ui.screens.stream.primaryServerLanguage
import com.nuvio.tv.ui.screens.stream.serverDescriptorFastLoad
import com.nuvio.tv.ui.screens.stream.serverDescriptorLanguage
import com.nuvio.tv.ui.screens.stream.serverDescriptorStandard
import com.nuvio.tv.ui.screens.stream.serverLanguageName
import com.nuvio.tv.ui.screens.stream.SourceFilterPills
import com.nuvio.tv.ui.screens.stream.SourceListFilters
import com.nuvio.tv.ui.screens.stream.applySourceFilters
import com.nuvio.tv.ui.screens.stream.cinemaSources
import com.nuvio.tv.ui.screens.stream.curateServers
import com.nuvio.tv.ui.screens.stream.MAX_STANDARD_SERVERS
import com.nuvio.tv.ui.screens.stream.ServerRowUi

@Composable
internal fun StreamSourcesSidePanel(
    uiState: PlayerUiState,
    currentFilename: String?,
    onClose: () -> Unit,
    onReload: () -> Unit,
    onAddonFilterSelected: (String?) -> Unit,
    onStreamSelected: (Stream) -> Unit,
    onExpandStreams: () -> Unit = {},
    onPlayNextBestSource: (() -> Unit)? = null,
    showServerTabs: Boolean = false,
    originalLanguageCode: String? = null,
    expectedRuntimeMinutes: Int? = null,
    modifier: Modifier = Modifier
) {
    val isRtl = isRtlLayout()
    val streamListState = rememberLazyListState()
    // Panel filters always start from "All" so opening the panel shows
    // every loaded stream; persisted filter picks must never silently
    // trim this list (refresh keeps them, which read as broken loading).
    var sourceFilters by remember { mutableStateOf(SourceListFilters()) }
    val knownPanelSources = remember { HashMap<Stream, CinemaSource>() }
    val allPanelSources = remember(uiState.sourceFilteredStreams) {
        cinemaSources(uiState.sourceFilteredStreams, knownPanelSources)
    }
    // ClipBox-style server tabs (touch builds): FastLoad / Standard /
    // More languages. Null = follow availability (FastLoad once any
    // server is ready, Standard until then).
    var serverTab by remember { mutableStateOf<ServerTab?>(null) }
    // The curated server lists: mirrors of one underlying source
    // collapse to a single server (FastLoad <= 10 believed-instant,
    // Standard <= 25 fastest-first, More-languages verified-only in
    // per-language groups). Off (classic player) the raw pool keeps
    // its user filters.
    // Warming verdicts can land without a pool emission, so re-curate
    // periodically while the panel is open or newly warmed servers
    // would never promote into FastLoad here.
    var curationTick by remember { mutableStateOf(0) }
    LaunchedEffect(uiState.showSourcesPanel) {
        if (uiState.showSourcesPanel) {
            while (true) {
                kotlinx.coroutines.delay(3_000)
                curationTick++
            }
        }
    }
    val curation = remember(allPanelSources, uiState.warmedTorrentHashes, uiState.title, curationTick) {
        if (showServerTabs) {
            curateServers(
                allPanelSources,
                uiState.warmedTorrentHashes,
                uiState.title,
                originalLanguageCode,
                expectedRuntimeMinutes
            )
        } else {
            null
        }
    }
    val effectiveServerTab = serverTab ?: if (
        curation?.fastLoad?.isNotEmpty() == true
    ) {
        ServerTab.FASTLOAD
    } else {
        ServerTab.STANDARD
    }
    // Visible rows with stable numbers: Standard numbers the curated
    // order; More-languages numbers within each language group (a
    // server on several languages keeps its index per group).
    val curatedRows = remember(curation, showServerTabs, effectiveServerTab) {
        if (!showServerTabs || curation == null) {
            allPanelSources.mapIndexed { index, source ->
                ServerRowUi(source, index + 1, null)
            }
        } else {
            when (effectiveServerTab) {
                ServerTab.FASTLOAD ->
                    // Numbered within this tab (1..10), like More-languages
                    // numbers within its groups: gaps (1, 8, 13...) read as
                    // the old 1000+ pool. The player pill keeps the main
                    // (Standard) number for the same server.
                    curation.fastLoad.mapIndexed { index, source ->
                        ServerRowUi(source, index + 1, null)
                    }
                ServerTab.STANDARD ->
                    curation.ordered.take(MAX_STANDARD_SERVERS).map { source ->
                        ServerRowUi(source, curation.numberByKey[source.key] ?: 1, null)
                    }
                ServerTab.MORE_LANGUAGES ->
                    curation.languageGroups.flatMap { (language, group) ->
                        group.mapIndexed { index, source ->
                            ServerRowUi(source, index + 1, language)
                        }
                    }
            }
        }
    }
    // The stream playing now is always listed, and listed first.
    val playingSource = uiState.playingSource?.takeIf { it.addonName == uiState.currentStreamAddonName }
    val serverRows = remember(
        curatedRows, showServerTabs, playingSource,
        uiState.currentStreamUrl, uiState.currentStreamInfoHash, uiState.currentStreamName
    ) {
        if (!showServerTabs) return@remember curatedRows
        val streams = curatedRows.map { it.source.stream }
        var index = playingSource?.let { indexOfPlayingSource(streams, it) } ?: -1
        if (index < 0) {
            index = findCurrentStreamIndex(
                streams = streams,
                currentStreamInfoHash = uiState.currentStreamInfoHash,
                currentStreamFileIdx = uiState.currentStreamFileIdx,
                currentStreamAddonName = uiState.currentStreamAddonName,
                currentStreamUrl = uiState.currentStreamUrl,
                currentStreamName = uiState.currentStreamName,
                currentStreamDescription = uiState.currentStreamDescription,
                currentFilename = currentFilename
            )
        }
        if (index >= 0) {
            return@remember listOf(curatedRows[index]) + curatedRows.filterIndexed { i, _ -> i != index }
        }
        // Not in this tab: take it from the full list.
        val source = playingSource?.let { playing ->
            allPanelSources.getOrNull(indexOfPlayingSource(allPanelSources.map { it.stream }, playing))
                ?: cinemaSources(listOf(playing), knownPanelSources).first()
        } ?: return@remember curatedRows
        val number = curation?.numberByKey?.get(source.key) ?: ((curation?.ordered?.size ?: 0) + 1)
        listOf(ServerRowUi(source, number, source.primaryServerLanguage())) + curatedRows
    }
    val displayedPanelSources = remember(
        serverRows, sourceFilters, showServerTabs, playingSource,
        uiState.currentStreamUrl, uiState.currentStreamInfoHash, uiState.currentStreamName
    ) {
        if (showServerTabs) return@remember serverRows.map { it.source }
        val filtered = allPanelSources.applySourceFilters(sourceFilters)
        val streams = filtered.map { it.stream }
        var index = playingSource?.let { indexOfPlayingSource(streams, it) } ?: -1
        if (index < 0) {
            index = findCurrentStreamIndex(
                streams = streams,
                currentStreamInfoHash = uiState.currentStreamInfoHash,
                currentStreamFileIdx = uiState.currentStreamFileIdx,
                currentStreamAddonName = uiState.currentStreamAddonName,
                currentStreamUrl = uiState.currentStreamUrl,
                currentStreamName = uiState.currentStreamName,
                currentStreamDescription = uiState.currentStreamDescription,
                currentFilename = currentFilename
            )
        }
        val addonFilter = uiState.sourceSelectedAddonFilter
        when {
            index >= 0 -> listOf(filtered[index]) + filtered.filterIndexed { i, _ -> i != index }
            playingSource != null && (addonFilter == null || addonFilter == playingSource.addonName) ->
                cinemaSources(listOf(playingSource) + streams, knownPanelSources)
            else -> filtered
        }
    }
    val displayedStreams = remember(displayedPanelSources) {
        displayedPanelSources.map { it.stream }
    }

    val streamKeys = remember(displayedPanelSources, serverRows, showServerTabs) {
        val seen = mutableMapOf<String, Int>()
        // A server shown under several languages still needs a unique
        // LazyColumn key per appearance.
        if (showServerTabs) {
            serverRows.map { row ->
                val base = row.source.key + "#" + (row.language ?: "")
                val count = seen.getOrDefault(base, 0)
                seen[base] = count + 1
                "$base#$count"
            }
        } else {
            displayedStreams.map { stream ->
                val base = stream.stableKey(0)
                val count = seen.getOrDefault(base, 0)
                seen[base] = count + 1
                stream.stableKey(count)
            }
        }
    }
    val currentStreamIndex = remember(
        displayedStreams,
        uiState.currentStreamInfoHash,
        uiState.currentStreamFileIdx,
        uiState.currentStreamAddonName,
        uiState.currentStreamUrl,
        uiState.currentStreamName,
        uiState.currentStreamDescription,
        currentFilename
    ) {
        if (playingSource != null) {
            val pinned = indexOfPlayingSource(displayedStreams, playingSource)
            if (pinned >= 0) return@remember pinned
        }
        findCurrentStreamIndex(
            streams = displayedStreams,
            currentStreamInfoHash = uiState.currentStreamInfoHash,
            currentStreamFileIdx = uiState.currentStreamFileIdx,
            currentStreamAddonName = uiState.currentStreamAddonName,
            currentStreamUrl = uiState.currentStreamUrl,
            currentStreamName = uiState.currentStreamName,
            currentStreamDescription = uiState.currentStreamDescription,
            currentFilename = currentFilename
        )
    }
    // Reset scroll position to top when addon filter changes
    LaunchedEffect(uiState.sourceSelectedAddonFilter) {
        streamListState.scrollToItem(0)
    }

    Box(
        modifier = modifier.playerSideSheet()
    ) {
        Column(modifier = Modifier.padding(NuvioTheme.spacing.xl)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.sources_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = NuvioTheme.colors.TextPrimary
                )

                DialogButton(
                    text = stringResource(R.string.sources_close),
                    onClick = onClose,
                    isPrimary = false
                )
            }

            Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))

            // Current content info
            val context = LocalContext.current
            val seasonEpisodeCode = if (uiState.currentSeason != null && uiState.currentEpisode != null) {
                stringResource(
                    R.string.season_episode_format,
                    uiState.currentSeason,
                    uiState.currentEpisode
                )
            } else {
                null
            }
            val localizedEpisodeTitle = uiState.currentEpisodeTitle
                ?.takeIf { it.isNotBlank() }
                ?.localizeEpisodeTitle(context)
            val contentInfoText = when {
                seasonEpisodeCode != null && localizedEpisodeTitle != null -> "$seasonEpisodeCode • $localizedEpisodeTitle"
                seasonEpisodeCode != null -> seasonEpisodeCode
                else -> uiState.title
            }
            Text(
                text = contentInfoText,
                style = MaterialTheme.typography.bodyLarge,
                color = NuvioTheme.extendedColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))

            AnimatedVisibility(
                visible = !showServerTabs &&
                    (uiState.sourceChips.isNotEmpty() || uiState.sourceAvailableAddons.isNotEmpty()),
                enter = fadeIn(animationSpec = tween(200)),
                exit = fadeOut(animationSpec = tween(120))
            ) {
                AddonFilterChips(
                    addons = uiState.sourceAvailableAddons,
                    sourceChips = uiState.sourceChips,
                    selectedAddon = uiState.sourceSelectedAddonFilter,
                    isStillFetching = uiState.isLoadingSourceStreams ||
                        uiState.sourceChips.any { it.status == SourceChipStatus.LOADING },
                    onRefresh = { onReload() },
                    onAddonSelected = { onAddonFilterSelected(it) },
                    debugTag = "SourcesSidePanel"
                )
            }

            Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))

            if (showServerTabs) {
                ClipServerTabs(
                    selected = effectiveServerTab,
                    onSelected = { serverTab = it }
                )
                if (effectiveServerTab == ServerTab.MORE_LANGUAGES && uiState.isLoadingSourceStreams) {
                    val totalChips = uiState.sourceChips.size
                    val checkedChips = uiState.sourceChips.count { it.status != SourceChipStatus.LOADING }
                    Row(
                        modifier = Modifier.padding(top = NuvioTheme.spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                    ) {
                        Box(modifier = Modifier.size(18.dp)) {
                            LoadingIndicator()
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.server_finding_languages),
                                style = MaterialTheme.typography.bodyMedium,
                                color = NuvioTheme.colors.TextPrimary
                            )
                            if (totalChips > 0) {
                                Text(
                                    text = stringResource(
                                        R.string.server_found_checked,
                                        allPanelSources.size,
                                        checkedChips,
                                        totalChips
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NuvioTheme.extendedColors.textSecondary
                                )
                            }
                        }
                    }
                }
            } else {
                SourceFilterPills(
                    filters = sourceFilters,
                    onFilters = { sourceFilters = it },
                    sources = allPanelSources,
                    maxSizeMb = uiState.sourceMaxSizeMb,
                    onPlayNextBestSource = onPlayNextBestSource
                )
            }

            Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))

            when {
                uiState.sourceStreamsError != null -> {
                    Text(
                        text = uiState.sourceStreamsError,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }

                uiState.sourceFilteredStreams.isEmpty() && uiState.isLoadingSourceStreams -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = NuvioTheme.spacing.xl),
                        contentAlignment = Alignment.Center
                    ) {
                        LoadingIndicator()
                    }
                }

                uiState.sourceFilteredStreams.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.sources_no_streams),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                }

                displayedStreams.isEmpty() -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                    ) {
                        Text(
                            text = stringResource(
                                if (showServerTabs) {
                                    R.string.server_no_fast
                                } else {
                                    R.string.sources_no_streams_matching_filters
                                }
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(NuvioTheme.radii.md))
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable {
                                    if (showServerTabs) {
                                        serverTab = ServerTab.STANDARD
                                    } else {
                                        sourceFilters = SourceListFilters()
                                    }
                                }
                                .padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.md)
                        ) {
                            Text(
                                text = stringResource(
                                    if (showServerTabs) R.string.server_show_all
                                    else R.string.sources_clear_filters
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White
                            )
                        }
                    }
                }

                else -> {

                    val lastVisibleIndex = remember(streamListState) {
                        androidx.compose.runtime.derivedStateOf {
                            streamListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        }
                    }
                    LaunchedEffect(lastVisibleIndex.value, uiState.sourceFilteredStreams.size) {
                        if (lastVisibleIndex.value >= uiState.sourceFilteredStreams.size - 20) {
                            onExpandStreams()
                        }
                    }

                    LazyColumn(
                        state = streamListState,
                        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                        contentPadding = PaddingValues(
                            start = NuvioTheme.spacing.sm,
                            top = 14.dp,
                            end = NuvioTheme.spacing.sm,
                            bottom = NuvioTheme.spacing.sm
                        ),
                        modifier = Modifier
                            .fillMaxHeight()

                    ) {
                        itemsIndexed(displayedStreams, key = { index, _ ->
                            streamKeys[index]
                        }) { index, stream ->
                            if (showServerTabs) {
                                val row = serverRows[index]
                                val source = row.source
                                val number = row.number
                                val language = row.language ?: "en"
                                ClipServerRow(
                                    number = number,
                                    title = if (effectiveServerTab == ServerTab.MORE_LANGUAGES) {
                                        serverLanguageName(language)
                                    } else {
                                        stringResource(R.string.server_n, number)
                                    },
                                    descriptor = when (effectiveServerTab) {
                                        ServerTab.FASTLOAD -> serverDescriptorFastLoad(
                                            isCurrent = index == currentStreamIndex
                                        )
                                        ServerTab.STANDARD -> serverDescriptorStandard(
                                            source,
                                            source.isFastLoadConfident(uiState.warmedTorrentHashes)
                                        )
                                        ServerTab.MORE_LANGUAGES -> serverDescriptorLanguage(
                                            source,
                                            number,
                                            serverLanguageName(language),
                                            source.isFastLoadConfident(uiState.warmedTorrentHashes)
                                        )
                                    },
                                    qualityBadge = source.heightLabel,
                                    isCurrent = index == currentStreamIndex,
                                    onClick = { onStreamSelected(stream) }
                                )
                            } else {
                            StreamItem(
                                stream = stream,
                                isCurrentStream = index == currentStreamIndex,
                                showFileSizeBadges = uiState.showFileSizeBadges,
                                showAddonLogo = uiState.showAddonLogo,
                                badgePlacement = uiState.streamBadgePlacement,
                                onClick = { onStreamSelected(stream) }
                            )
                            }
                        }
                        if (uiState.isLoadingSourceStreams) {
                            item(key = "loading-more") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = NuvioTheme.spacing.lg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    LoadingIndicator()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun findCurrentStreamIndex(
    streams: List<Stream>,
    currentStreamInfoHash: String?,
    currentStreamFileIdx: Int?,
    currentStreamAddonName: String?,
    currentStreamUrl: String?,
    currentStreamName: String?,
    currentStreamDescription: String?,
    currentFilename: String?
): Int {
    if (streams.isEmpty()) return -1

    // Strategy 1: match by infoHash + fileIdx + addonName (most precise for debrid streams)
    if (!currentStreamInfoHash.isNullOrBlank()) {
        val hashMatch = streams.indexOfFirst { stream ->
            val streamInfoHash = stream.infoHash ?: stream.clientResolve?.infoHash
            val streamFileIdx = stream.fileIdx ?: stream.clientResolve?.fileIdx
            streamInfoHash.equals(currentStreamInfoHash, ignoreCase = true) &&
                (currentStreamFileIdx == null || streamFileIdx == currentStreamFileIdx) &&
                (currentStreamAddonName == null || stream.addonName == currentStreamAddonName)
        }
        if (hashMatch >= 0) return hashMatch
    }

    // Strategy 2: match by addon + URL (works for non-debrid HTTP streams)
    if (!currentStreamUrl.isNullOrBlank() && !currentStreamAddonName.isNullOrBlank()) {
        val urlMatch = streams.indexOfFirst { stream ->
            stream.addonName == currentStreamAddonName &&
                stream.getStreamUrl() == currentStreamUrl
        }
        if (urlMatch >= 0) return urlMatch
    }

    // Fallback: match by URL only (without addon filter)
    if (!currentStreamUrl.isNullOrBlank()) {
        val urlMatch = streams.indexOfFirst { stream ->
            stream.getStreamUrl() == currentStreamUrl
        }
        if (urlMatch >= 0) return urlMatch
    }

    // Addons may issue a new URL per request, so match what identifies the release instead.
    // Filenames and templates can repeat across streams, so only trust a single result.
    if (!currentFilename.isNullOrBlank()) {
        val filenameMatches = streams.indices.filter { index ->
            val stream = streams[index]
            (stream.behaviorHints?.filename ?: stream.clientResolve?.filename) == currentFilename &&
                (currentStreamAddonName == null || stream.addonName == currentStreamAddonName)
        }
        filenameMatches.singleOrNull()?.let { return it }
    }

    if (!currentStreamName.isNullOrBlank()) {
        val nameMatches = streams.indices.filter { index ->
            val stream = streams[index]
            (stream.name ?: stream.addonName) == currentStreamName &&
                (currentStreamAddonName == null || stream.addonName == currentStreamAddonName) &&
                (currentStreamDescription == null || stream.description == currentStreamDescription)
        }
        nameMatches.singleOrNull()?.let { return it }
    }

    return -1
}
