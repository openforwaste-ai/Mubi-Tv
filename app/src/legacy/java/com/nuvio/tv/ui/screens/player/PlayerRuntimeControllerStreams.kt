package com.nuvio.tv.ui.screens.player

import java.util.Locale

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.media3.common.util.UnstableApi
import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import com.nuvio.tv.core.network.NetworkResult
import android.widget.Toast
import com.nuvio.tv.R
import com.nuvio.tv.core.player.AUTO_PLAY_AUDIO_LANGUAGE_CODES
import com.nuvio.tv.core.player.AUTO_PLAY_AUDIO_MULTI_LABEL
import com.nuvio.tv.core.player.StreamAutoPlaySelector
import com.nuvio.tv.core.player.audioLanguageScore
import com.nuvio.tv.core.player.autoPlaySearchableText
import com.nuvio.tv.core.player.normalizeOriginalAudioLanguageCode
import com.nuvio.tv.core.streams.StreamRankingFacts
import com.nuvio.tv.core.player.matchesAutoPlayRegex
import com.nuvio.tv.core.player.filterByStreamConstraints
import com.nuvio.tv.core.player.filterOutBelowQualitySizeFloors
import com.nuvio.tv.core.player.filterOutDisallowedAudioLanguages
import com.nuvio.tv.core.player.AUTO_PLAY_OTHERS_LABEL
import com.nuvio.tv.core.player.AUTO_PLAY_AUDIO_ORIGINAL_LABEL
import com.nuvio.tv.core.player.audioLanguageLabelForCode
import com.nuvio.tv.core.player.matchesStreamConstraints
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamAutoPlaySource
import com.nuvio.tv.data.local.toTrackPreference
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.flattenInSearchOrder
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.ui.screens.stream.SourceListFilters
import com.nuvio.tv.ui.screens.stream.applySourceFilters
import com.nuvio.tv.ui.screens.stream.cinemaSources
import com.nuvio.tv.ui.screens.stream.isSupportAsk
import com.nuvio.tv.domain.model.scraperIdFromPluginBingeGroup
import com.nuvio.tv.domain.model.StreamDebridCacheState
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.ui.components.SourceChipItem
import com.nuvio.tv.ui.components.SourceChipStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Hard ceiling for next-episode stream search to prevent hanging forever. */
private const val NEXT_EPISODE_HARD_TIMEOUT_MS = 120_000L
private const val CLOUD_LIBRARY_AUTO_NEXT_TIMEOUT_MS = 65_000L

/**
 * Schedules incremental badge matching for source streams in the background.
 * Only processes addon groups not yet badged, emits UI update every 5 streams.
 */
internal fun PlayerRuntimeController.scheduleSourceBadgeApplication() {
    val state = _uiState.value
    val newAddons = state.sourceAvailableAddons.filter { it !in sourceBadgedAddonNames }
    if (newAddons.isEmpty()) return

    sourceBadgeJob = scope.launch(kotlinx.coroutines.Dispatchers.Default) {
        val allNewStreams = newAddons.flatMap { addonName ->
            _uiState.value.sourceAllStreams.filter { it.addonGroupName == addonName }
        }
        if (allNewStreams.isEmpty() || !streamBadgePresentation.hasActiveFilters()) {
            sourceBadgedAddonNames = sourceBadgedAddonNames + newAddons.toSet()
            return@launch
        }
        val chunks = allNewStreams.chunked(5)
        for (chunk in chunks) {
            val chunkGroup = com.nuvio.tv.domain.model.AddonStreams(addonName = "", addonLogo = null, streams = chunk)
            val badgedChunk = streamBadgePresentation.apply(listOf(chunkGroup))
                .firstOrNull()?.streams ?: chunk
            val badgedByKey = badgedChunk.associateBy { it.sourceBadgeMergeKey() }
            _uiState.update { current ->
                val updatedAll = current.sourceAllStreams.map { s ->
                    badgedByKey[s.sourceBadgeMergeKey()] ?: s
                }
                val selectedAddon = current.sourceSelectedAddonFilter
                val fullFiltered = withCurrentStreamIncluded(
                    updatedAll,
                    filterWithinAutoPlayCaps(updatedAll.filterByAddon(selectedAddon))
                )
                sourceFilterFullList = fullFiltered
                val pageEnd = current.sourceFilteredStreams.size.coerceAtMost(fullFiltered.size)
                    .coerceAtLeast(SOURCE_FILTER_PAGE_SIZE.coerceAtMost(fullFiltered.size))
                current.copy(
                    sourceMaxSizeMb = currentPlayerSettingsForReport.streamAutoPlayMaxSizeMb,
                    sourceAllStreams = updatedAll,
                    sourceFilteredStreams = if (pageEnd >= fullFiltered.size) fullFiltered
                        else fullFiltered.subList(0, pageEnd)
                )
            }
            val coveredAddons = chunk.map { it.addonGroupName }.toSet()
            sourceBadgedAddonNames = sourceBadgedAddonNames + coveredAddons
        }
    }
}

/**
 * Schedules badge matching for episode streams in the background.
 */
internal fun PlayerRuntimeController.scheduleEpisodeBadgeApplication() {
    episodeBadgeJob?.cancel()
    episodeBadgeJob = scope.launch(kotlinx.coroutines.Dispatchers.Default) {
        val streams = _uiState.value.episodeAllStreams
        if (streams.isEmpty()) return@launch
        val group = com.nuvio.tv.domain.model.AddonStreams(addonName = "", addonLogo = null, streams = streams)
        val badged = streamBadgePresentation.apply(listOf(group))
        val badgedStreams = badged.flatMap { it.streams }
        if (badgedStreams == streams) return@launch
        _uiState.update { current ->
            val selectedAddon = current.episodeSelectedAddonFilter
            current.copy(
                episodeAllStreams = badgedStreams,
                episodeFilteredStreams = withCurrentStreamIncluded(badgedStreams, badgedStreams.filterByAddon(selectedAddon))
            )
        }
    }
}

private fun Stream.sourceBadgeMergeKey(): String {
    infoHash?.lowercase()?.let { return "$addonName|$it:${fileIdx ?: ""}" }
    val playableUrl = url ?: clientResolve?.let { resolve ->
        resolve.stream?.raw?.filename ?: resolve.infoHash
    }
    if (playableUrl != null) return "$addonName|$playableUrl"
    return "$addonName|${name}:${title}:${description?.hashCode() ?: 0}"
}

internal fun PlayerRuntimeController.showEpisodesPanel() {
    _uiState.update {
        it.copy(
            showEpisodesPanel = true,
            showControls = true,
            showAudioOverlay = false,
            showSubtitleOverlay = false,
            showSubtitleStylePanel = false,
            showSubtitleTimingDialog = false,
            showSpeedDialog = false,
            showMoreDialog = false
        )
    }

    val desiredSeason = currentSeason ?: _uiState.value.episodesSelectedSeason
    if (_uiState.value.episodesAll.isNotEmpty() && desiredSeason != null) {
        selectEpisodesSeason(desiredSeason)
    } else {
        loadEpisodesIfNeeded()
    }
}

private fun Stream.isReadyForDebridPreparation(): Boolean =
    getStreamUrl().isNullOrBlank() &&
        (isDirectDebrid() || (needsLocalDebridResolve() && debridCacheStatus?.state == StreamDebridCacheState.CACHED))

internal fun PlayerRuntimeController.showSourcesPanel() {
    _uiState.update {
        it.copy(
            showSourcesPanel = true,
            showControls = true,
            showAudioOverlay = false,
            showSubtitleOverlay = false,
            showSubtitleStylePanel = false,
            showSubtitleTimingDialog = false,
            showSpeedDialog = false,
            showMoreDialog = false,
            showEpisodesPanel = false,
            showEpisodeStreams = false
        )
    }
    loadSourceStreams(forceRefresh = false)
}

internal fun PlayerRuntimeController.buildSourceRequestKey(type: String, videoId: String, season: Int?, episode: Int?): String {
    return "$type|$videoId|${season ?: -1}|${episode ?: -1}"
}

private data class SourceStreamsRequest(
    val type: String,
    val videoId: String,
    val season: Int?,
    val episode: Int?
)

private fun PlayerRuntimeController.currentSourceStreamsRequest(): SourceStreamsRequest? =
    if (contentType in listOf("series", "tv") && currentSeason != null && currentEpisode != null) {
        SourceStreamsRequest(
            type = contentType ?: return null,
            videoId = currentVideoId ?: contentId ?: return null,
            season = currentSeason,
            episode = currentEpisode
        )
    } else {
        SourceStreamsRequest(
            type = contentType ?: "movie",
            videoId = contentId ?: return null,
            season = null,
            episode = null
        )
    }

internal fun PlayerRuntimeController.loadSourceStreams(forceRefresh: Boolean) {
    streamRepository.setLocalPluginSearchPaused(false)
    val request = currentSourceStreamsRequest() ?: return
    val type = request.type
    val vid = request.videoId
    val seasonArg = request.season
    val episodeArg = request.episode

    val requestKey = buildSourceRequestKey(type = type, videoId = vid, season = seasonArg, episode = episodeArg)
    val state = _uiState.value
    val hasCachedPayload = state.sourceAllStreams.isNotEmpty() || state.sourceStreamsError != null

    // Fully completed cache hit — nothing to do
    if (!forceRefresh && requestKey == sourceStreamsCacheRequestKey && hasCachedPayload && sourceStreamsFetchCompleted) {
        return
    }
    // Already loading the same request — don't restart
    if (!forceRefresh && state.isLoadingSourceStreams && requestKey == sourceStreamsCacheRequestKey) {
        return
    }

    val targetChanged = requestKey != sourceStreamsCacheRequestKey
    val isResume = !forceRefresh && !targetChanged && requestKey == sourceStreamsCacheRequestKey && hasCachedPayload && !sourceStreamsFetchCompleted
    sourceStreamsScope?.cancel()
    sourceStreamsJob = null
    val newScope = kotlinx.coroutines.CoroutineScope(scope.coroutineContext + kotlinx.coroutines.SupervisorJob())
    sourceStreamsScope = newScope
    sourceChipErrorDismissJob?.cancel()
    sourceStreamsJob = newScope.launch {
        sourceStreamsCacheRequestKey = requestKey
        sourceStreamsFetchCompleted = false
        if (forceRefresh || targetChanged) sourceBadgedAddonNames = emptySet()
        _uiState.update {
            it.copy(
                isLoadingSourceStreams = true,
                sourceStreamsError = null,
                sourceAllStreams = if (forceRefresh || targetChanged) emptyList() else it.sourceAllStreams,
                sourceSelectedAddonFilter = if (forceRefresh || targetChanged) null else it.sourceSelectedAddonFilter,
                sourceFilteredStreams = if (forceRefresh || targetChanged) emptyList() else it.sourceFilteredStreams,
                sourceAvailableAddons = if (forceRefresh || targetChanged) emptyList() else it.sourceAvailableAddons,
                sourceChips = if (forceRefresh || targetChanged) emptyList() else it.sourceChips
            )
        }

        val installedAddons = streamAddonsFor(vid)
        val installedAddonOrder = installedAddons.map { it.displayName }
        val sourceOrder = streamSourceOrder(installedAddons)
        val installedAddonNames = installedAddonOrder.toSet()
        val preferredServerNames = serverStreams.preferredSourceNames(type, vid)
        var debridPreparationLaunched = false

        // On resume, skip chip reset — keep existing chip statuses
        if (!isResume) {
            updateSourceChipsForFetchStart(type, vid, installedAddons)
        }

        streamRepository.getStreamsFromAllAddons(
            type = type,
            videoId = vid,
            season = seasonArg,
            episode = episodeArg,
            forceRefresh = forceRefresh,
            priorityBingeGroup = currentStreamBingeGroup,
            contentId = contentId
        ).collect { result ->
            when (result) {
                is NetworkResult.Success -> {
                    val addonStreams = StreamAutoPlaySelector.orderAddonStreams(result.data, sourceOrder, preferredServerNames)
                    val allStreams = addonStreams.flattenInSearchOrder()
                    val availableAddons = addonStreams.map { it.addonName }
                    _uiState.update {
                        // On resume, merge fresh results with any previously cached streams
                        val mergedAllStreams = if (isResume && it.sourceAllStreams.isNotEmpty()) {
                            val cached = if (allStreams.any { stream -> stream.builtInUsenetRank != null }) {
                                it.sourceAllStreams.filter { stream -> stream.builtInUsenetRank == null }
                            } else {
                                it.sourceAllStreams
                            }
                            mergeSourceStreams(cached, allStreams)
                        } else {
                            allStreams
                        }
                        // Preserve badges already computed by prior badge jobs
                        val existingBadged = it.sourceAllStreams
                            .filter { s -> s.badges.isNotEmpty() }
                            .associateBy { s -> s.sourceBadgeMergeKey() }
                        val badgePreserved = if (existingBadged.isEmpty()) {
                            mergedAllStreams
                        } else {
                            mergedAllStreams.map { s ->
                                val existing = existingBadged[s.sourceBadgeMergeKey()]
                                if (existing != null && s.badges.isEmpty()) s.copy(badges = existing.badges) else s
                            }
                        }
                        val mergedAvailableAddons = if (isResume && it.sourceAvailableAddons.isNotEmpty()) {
                            val retainedAddons = mergedAllStreams.mapTo(mutableSetOf()) { stream -> stream.addonGroupName }
                            (it.sourceAvailableAddons.filter { name -> name in retainedAddons } + availableAddons).distinct()
                        } else {
                            availableAddons
                        }
                        // Never drop the user's addon filter because a
                        // still-arriving batch has no such addon yet --
                        // keep it so the list settles filtered (top
                        // filter and Lang pill then compose).
                        val selectedAddon = it.sourceSelectedAddonFilter
                        val filteredStreams = withCurrentStreamIncluded(
                            badgePreserved,
                            filterWithinAutoPlayCaps(badgePreserved.filterByAddon(selectedAddon))
                        )
                        sourceFilterFullList = filteredStreams
                        val paginatedStreams = if (filteredStreams.size > SOURCE_FILTER_PAGE_SIZE) {
                            filteredStreams.subList(0, SOURCE_FILTER_PAGE_SIZE)
                        } else {
                            filteredStreams
                        }
                        it.copy(
                            isLoadingSourceStreams = true,
                            sourceMaxSizeMb = currentPlayerSettingsForReport.streamAutoPlayMaxSizeMb,
                            sourceAllStreams = badgePreserved,
                            sourceFilteredStreams = paginatedStreams,
                            sourceSelectedAddonFilter = selectedAddon,
                            sourceAvailableAddons = mergedAvailableAddons,
                            sourceChips = mergeSourceChipStatuses(
                                existing = it.sourceChips,
                                succeededNames = mergedAvailableAddons
                            ),
                            sourceStreamsError = null
                        )
                    }
                    launchSourceDebridPreparationIfNeeded(
                        launched = debridPreparationLaunched,
                        streams = allStreams,
                        season = seasonArg,
                        episode = episodeArg,
                        installedAddonNames = installedAddonNames,
                    ) { debridPreparationLaunched = true }
                    scheduleSourceBadgeApplication()
                }

                is NetworkResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoadingSourceStreams = false,
                            sourceStreamsError = result.message
                        )
                    }
                }

                NetworkResult.Loading -> {
                    _uiState.update { it.copy(isLoadingSourceStreams = true) }
                }
            }
        }
        sourceStreamsFetchCompleted = true
        _uiState.update { it.copy(isLoadingSourceStreams = false) }
        markRemainingSourceChipsAsError()
    }
}

/**
 * Merge fresh stream results with previously cached streams.
 * Newer entries for the same stream (matched by addon + url/infoHash) replace older ones.
 */
private fun mergeSourceStreams(cached: List<Stream>, fresh: List<Stream>): List<Stream> {
    val merged = LinkedHashMap<String, Stream>()
    cached.forEach { stream -> merged[stream.mergeKey()] = stream }
    fresh.forEach { stream -> merged[stream.mergeKey()] = stream }
    return merged.values.toList()
}

private fun Stream.mergeKey(): String =
    infoHash?.lowercase()?.let { hash -> "$addonName|$hash:${fileIdx ?: ""}" }
        ?: "$addonName|${nzbUrl ?: getStreamUrl() ?: externalUrl ?: ytId ?: "${name}:${title}"}"

private fun PlayerRuntimeController.launchSourceDebridPreparationIfNeeded(
    launched: Boolean,
    streams: List<Stream>,
    season: Int?,
    episode: Int?,
    installedAddonNames: Set<String>,
    markLaunched: () -> Unit
) {
    if (launched || streams.none { it.isReadyForDebridPreparation() }) {
        return
    }
    markLaunched()
    // Off the main thread, like the stream screen: each prepared link rewrites the stream list.
    scope.launch(kotlinx.coroutines.Dispatchers.Default) {
        val playerSettings = playerSettingsDataStore.playerSettings.first()
        directDebridStreamPreparer.prepare(
            streams = streams,
            season = season,
            episode = episode,
            playerSettings = playerSettings,
            installedAddonNames = installedAddonNames
        ) { original, prepared ->
            replacePreparedSourceStream(original, prepared)
        }
    }
}

private fun PlayerRuntimeController.replacePreparedSourceStream(
    original: Stream,
    prepared: Stream
) {
    _uiState.update { state ->
        val updatedStreams = replacePreparedFlatStreams(
            streams = state.sourceAllStreams,
            original = original,
            prepared = prepared
        )
        if (updatedStreams == state.sourceAllStreams) {
            state
        } else {
            val selectedAddon = state.sourceSelectedAddonFilter
            val fullFiltered = withCurrentStreamIncluded(
                updatedStreams,
                filterWithinAutoPlayCaps(updatedStreams.filterByAddon(selectedAddon))
            )
            sourceFilterFullList = fullFiltered
            val pageEnd = state.sourceFilteredStreams.size.coerceAtMost(fullFiltered.size)
                .coerceAtLeast(SOURCE_FILTER_PAGE_SIZE.coerceAtMost(fullFiltered.size))
            state.copy(
                sourceAllStreams = updatedStreams,
                sourceFilteredStreams = if (pageEnd >= fullFiltered.size) fullFiltered
                    else fullFiltered.subList(0, pageEnd)
            )
        }
    }
}

internal fun PlayerRuntimeController.dismissSourcesPanel() {
    sourceStreamsScope?.cancel()
    sourceStreamsScope = null
    sourceStreamsJob = null
    sourceChipErrorDismissJob?.cancel()
    streamRepository.setLocalPluginSearchPaused(true)
    _uiState.update {
        it.copy(
            showSourcesPanel = false,
            isLoadingSourceStreams = false
        )
    }
    scheduleHideControls()
}

internal fun PlayerRuntimeController.filterSourceStreamsByAddon(addonName: String?) {
    val allStreams = _uiState.value.sourceAllStreams
    val fullFiltered = withCurrentStreamIncluded(
        allStreams,
        filterWithinAutoPlayCaps(allStreams.filterByAddon(addonName))
    )
    sourceFilterFullList = fullFiltered
    val paginatedStreams = if (fullFiltered.size > SOURCE_FILTER_PAGE_SIZE) {
        fullFiltered.subList(0, SOURCE_FILTER_PAGE_SIZE)
    } else {
        fullFiltered
    }
    _uiState.update {
        it.copy(
            sourceSelectedAddonFilter = addonName,
            sourceFilteredStreams = paginatedStreams
        )
    }
}

internal fun PlayerRuntimeController.expandSourceFilteredStreamsIfNeeded() {
    val current = _uiState.value.sourceFilteredStreams
    val full = sourceFilterFullList
    if (current.size >= full.size) return
    val nextEnd = (current.size + SOURCE_FILTER_PAGE_SIZE).coerceAtMost(full.size)
    _uiState.update {
        it.copy(sourceFilteredStreams = full.subList(0, nextEnd))
    }
}

private const val SOURCE_FILTER_PAGE_SIZE = 100

private suspend fun PlayerRuntimeController.updateSourceChipsForFetchStart(
    type: String,
    videoId: String,
    installedAddons: List<com.nuvio.tv.domain.model.Addon>
) {
    val addonNames = installedAddons
        .filter { it.supportsStreamResourceForChip(type, videoId) }
        .map { it.displayName }

    val pluginNames = try {
        if (!serverStreams.isNativeRequest(videoId) && pluginManager.pluginsEnabled.first()) {
            val mediaType = when (type.lowercase()) {
                "series", "tv", "show" -> "tv"
                else -> type.lowercase()
            }
            val groupByRepository = pluginManager.groupStreamsByRepository.first()
            val scrapers = pluginManager.enabledScrapers.first()
                .filter { it.supportsType(mediaType) }
            if (groupByRepository) {
                val repositoriesById = pluginManager.repositories.first().associateBy { it.id }
                scrapers
                    .map { scraper ->
                        repositoriesById[scraper.repositoryId]?.name?.takeIf { it.isNotBlank() } ?: scraper.name
                    }
                    .distinct()
            } else {
                scrapers
                    .map { it.name }
                    .distinct()
            }
        } else {
            emptyList()
        }
    } catch (_: Exception) {
        emptyList()
    }

    val ordered = (serverSourceNames(type, videoId) + addonNames + pluginNames).distinct()
    _uiState.update {
        it.copy(
            sourceChips = ordered.map { name -> SourceChipItem(name, SourceChipStatus.LOADING) }
        )
    }
}

private fun PlayerRuntimeController.mergeSourceChipStatuses(
    existing: List<SourceChipItem>,
    succeededNames: List<String>
): List<SourceChipItem> {
    if (existing.isEmpty()) {
        return succeededNames.distinct().map { SourceChipItem(it, SourceChipStatus.SUCCESS) }
    }

    val successSet = succeededNames.toSet()
    val updated = existing.filter { it.status != SourceChipStatus.SUCCESS || it.name in successSet }
        .map { chip -> if (chip.name in successSet) chip.copy(status = SourceChipStatus.SUCCESS) else chip }
        .toMutableList()

    val known = updated.map { it.name }.toSet()
    succeededNames.forEach { name ->
        if (name !in known) updated += SourceChipItem(name, SourceChipStatus.SUCCESS)
    }
    return updated
}

private fun PlayerRuntimeController.markRemainingSourceChipsAsError() {
    var markedAnyError = false
    _uiState.update { state ->
        if (!state.sourceChips.any { it.status == SourceChipStatus.LOADING }) return@update state
        markedAnyError = true
        state.copy(
            sourceChips = state.sourceChips.map { chip ->
                if (chip.status == SourceChipStatus.LOADING) {
                    chip.copy(status = SourceChipStatus.ERROR)
                } else {
                    chip
                }
            }
        )
    }
    if (!markedAnyError) return

    sourceChipErrorDismissJob?.cancel()
    sourceChipErrorDismissJob = scope.launch {
        delay(1600L)
        _uiState.update { state ->
            state.copy(
                sourceChips = state.sourceChips.filterNot { it.status == SourceChipStatus.ERROR }
            )
        }
    }
}

private suspend fun PlayerRuntimeController.updateEpisodeSourceChipsForFetchStart(
    type: String,
    videoId: String,
    installedAddons: List<com.nuvio.tv.domain.model.Addon>
) {
    val addonNames = installedAddons
        .filter { it.supportsStreamResourceForChip(type, videoId) }
        .map { it.displayName }

    val pluginNames = try {
        if (!serverStreams.isNativeRequest(videoId) && pluginManager.pluginsEnabled.first()) {
            val mediaType = when (type.lowercase()) {
                "series", "tv", "show" -> "tv"
                else -> type.lowercase()
            }
            val groupByRepository = pluginManager.groupStreamsByRepository.first()
            val scrapers = pluginManager.enabledScrapers.first()
                .filter { it.supportsType(mediaType) }
            if (groupByRepository) {
                val repositoriesById = pluginManager.repositories.first().associateBy { it.id }
                scrapers
                    .map { scraper ->
                        repositoriesById[scraper.repositoryId]?.name?.takeIf { it.isNotBlank() } ?: scraper.name
                    }
                    .distinct()
            } else {
                scrapers
                    .map { it.name }
                    .distinct()
            }
        } else {
            emptyList()
        }
    } catch (_: Exception) {
        emptyList()
    }

    val ordered = buildList {
        addAll(serverSourceNames(type, videoId))
        addAll(addonNames)
        addAll(pluginNames)
    }.distinct()
    _uiState.update {
        it.copy(
            episodeSourceChips = ordered.map { name -> SourceChipItem(name, SourceChipStatus.LOADING) }
        )
    }
}

private fun PlayerRuntimeController.markRemainingEpisodeSourceChipsAsError() {
    var markedAnyError = false
    _uiState.update { state ->
        if (!state.episodeSourceChips.any { it.status == SourceChipStatus.LOADING }) return@update state
        markedAnyError = true
        state.copy(
            episodeSourceChips = state.episodeSourceChips.map { chip ->
                if (chip.status == SourceChipStatus.LOADING) {
                    chip.copy(status = SourceChipStatus.ERROR)
                } else {
                    chip
                }
            }
        )
    }
    if (!markedAnyError) return

    scope.launch {
        delay(1600L)
        _uiState.update { state ->
            state.copy(
                episodeSourceChips = state.episodeSourceChips.filterNot { it.status == SourceChipStatus.ERROR }
            )
        }
    }
}

private fun com.nuvio.tv.domain.model.Addon.supportsStreamResourceForChip(type: String, videoId: String): Boolean {
    return resources.any { resource ->
        resource.name == "stream" &&
            (resource.types.isEmpty() || resource.types.any { it.equals(type, ignoreCase = true) }) &&
            run {
                val prefixes = resource.idPrefixes?.takeIf { it.isNotEmpty() }
                    ?: idPrefixes.takeIf { it.isNotEmpty() }
                prefixes == null || prefixes.any { prefix -> videoId.startsWith(prefix) }
            }
    }
}

// The launch stream's filename belongs to that stream only, so a newly selected stream without a
// filename hint falls back to its own url rather than inheriting it.
internal fun streamFilenameFromUrl(url: String): String? =
    url.substringBefore('?').substringAfterLast('/', "")
        .takeIf { it.isNotBlank() && it.contains('.') }

private fun PlayerRuntimeController.applySelectedStreamState(
    stream: Stream,
    url: String,
    headers: Map<String, String>
) {
    val playbackRequest = PlayerMediaSourceFactory.normalizePlaybackRequest(url, headers)
    currentStreamUrl = playbackRequest.url
    currentHeaders = playbackRequest.headers
    currentClearKeys = stream.behaviorHints?.clearKeys
    currentFilename = stream.behaviorHints?.filename ?: streamFilenameFromUrl(playbackRequest.url)
    currentStreamResponseHeaders = stream.behaviorHints?.proxyHeaders?.response.orEmpty()
    currentStreamMimeType = PlayerMediaSourceFactory.inferMimeType(
        url = playbackRequest.url,
        filename = currentFilename,
        responseHeaders = currentStreamResponseHeaders,
        declaredType = stream.declaredType
    )
    // A source switch mints a new debrid link for the same file, and without a file index a
    // multi-file torrent could hand one file's bytes to another, so that case keys on the url.
    val fileIdx = stream.getEffectiveFileIdx()
    currentStreamCacheKey = stream.getEffectiveInfoHash()?.lowercase()?.takeIf { fileIdx != null }?.let { hash ->
        "$hash:$fileIdx"
    }
    parsingErrorProbeAttempted = false
    currentStreamBluray = null
    clipPlaylistProbedUrl = null
    resetDiscTitles()
    applyStreamMetadata(stream)
}

/**
 * Registry key tying this playback to its continue-watching entry: the parent content id for a
 * movie, or the parent plus season/episode for an episode, mirroring the progress keys.
 */
internal fun PlayerRuntimeController.vodCacheContentKey(): String? {
    val id = contentId?.takeIf { it.isNotBlank() } ?: return null
    val season = currentSeason
    val episode = currentEpisode
    return if (season != null && episode != null) "${id}_s${season}e${episode}" else id
}

/**
 * Apply stream metadata that is common to both HTTP and torrent paths.
 * Ensures binge-group, addon info, and video hints are always set regardless
 * of stream type — critical for next-episode binge matching.
 */
internal fun PlayerRuntimeController.recordDistinctPluginPlay(
    bingeGroup: String?,
    playbackIdentity: String
) {
    val group = bingeGroup?.trim().orEmpty()
    if (scraperIdFromPluginBingeGroup(group) == null) return
    val identity = playbackIdentity.trim().ifEmpty { "$contentId|${currentSeason}|${currentEpisode}" }
    val key = "$group|$identity"
    if (key == recordedPluginPlayIdentity) return
    recordedPluginPlayIdentity = key
    pluginManager.recordPluginProviderPlay(group)
}

private fun PlayerRuntimeController.applyStreamMetadata(stream: Stream) {
    currentStreamBingeGroup = stream.behaviorHints?.bingeGroup
    applyStreamAudioDelay(stream.behaviorHints?.audioDelayMs, stream.behaviorHints?.audioDelayLanguage)
    currentVideoHash = stream.behaviorHints?.videoHash
    currentVideoSize = stream.behaviorHints?.videoSize
    streamSubtitles = stream.subtitles
    currentAddonName = stream.addonName
    currentAddonLogo = stream.addonLogo
    currentStreamDescription = stream.description
    currentVideoCodec = null
    currentVideoWidth = null
    currentVideoHeight = null
    currentVideoBitrate = null
    lastPlayedResolution = parseStreamResolution(stream.name) ?: parseStreamResolution(stream.description)
    lastPlayedStreamTokens = bracketTokensOf(stream.name) + bracketTokensOf(stream.description)
    persistBingeGroup(stream.behaviorHints?.bingeGroup, com.nuvio.tv.core.player.FilenameEpisodeMatcher.streamFilename(stream), stream.infoHash, stream.addonName)
    rememberStreamObject(stream)
}

// Persist binge group per content so subsequent episode plays
// (from CW, Details, or next-episode) can reuse the same source group.
private fun PlayerRuntimeController.persistBingeGroup(
    bingeGroup: String?,
    filename: String? = null,
    infoHash: String? = null,
    addonName: String? = null
) {
    val cid = contentId
    if (cid != null) {
        scope.launch(kotlinx.coroutines.NonCancellable) {
            bingeGroupCacheDataStore.replace(cid, bingeGroup, filename, infoHash, addonName)
        }
    }
}

/**
 * Moves the stream metadata onto the release an addon redirected playback to.
 *
 * Some addons fail over by redirecting the player to the next stream they listed, and the player
 * follows that silently, so without this the stream info, the filename hints and the saved link
 * keep describing the stream that never opened. The target is looked up
 * only among streams already in memory: a search started here would compete with playback.
 */
internal fun PlayerRuntimeController.handleStreamRedirect(requestedUrl: String, resolvedUrl: String) {
    scope.launch {
        if (requestedUrl != currentStreamUrl) return@launch
        val addonName = currentAddonName
        val target = findRedirectTargetStream(_uiState.value.sourceAllStreams, addonName, requestedUrl, resolvedUrl)
            ?: currentSourceStreamsRequest()?.let { request ->
                streamRepository.getCachedStreamsFromAllAddons(
                    type = request.type,
                    videoId = request.videoId,
                    season = request.season,
                    episode = request.episode
                )?.let { cached ->
                    findRedirectTargetStream(cached.flatMap { it.streams }, addonName, requestedUrl, resolvedUrl)
                }
            }
        if (target == null) {
            Log.d(PlayerRuntimeController.TAG, "Stream redirect matched no listed stream")
            return@launch
        }
        // The lookup suspends, so the user may have switched streams meanwhile.
        if (requestedUrl != currentStreamUrl) return@launch
        Log.i(
            PlayerRuntimeController.TAG,
            "Stream redirected to another listed release, now showing ${target.name ?: target.addonName}"
        )
        currentFilename = com.nuvio.tv.core.player.FilenameEpisodeMatcher.streamFilename(target)
        currentVideoHash = target.behaviorHints?.videoHash
        currentVideoSize = target.behaviorHints?.videoSize
        currentStreamBingeGroup = target.behaviorHints?.bingeGroup
        currentAddonName = target.addonName
        currentAddonLogo = target.addonLogo
        currentStreamDescription = target.description
        persistBingeGroup(currentStreamBingeGroup)
        _uiState.update {
            it.copy(
                currentStreamName = target.name ?: target.addonName,
                currentStreamAddonName = target.addonName,
                currentStreamDescription = target.description
            )
        }
        // The saved link points at the release that played, so a resume goes straight to it.
        val targetRequest = PlayerMediaSourceFactory.normalizePlaybackRequest(
            target.getStreamUrl() ?: resolvedUrl,
            currentHeaders
        )
        persistSelectedStreamForReuse(stream = target, url = targetRequest.url, headers = targetRequest.headers)
    }
}

private fun PlayerRuntimeController.persistSelectedStreamForReuse(
    stream: Stream,
    url: String,
    headers: Map<String, String>
) {
    if (!streamReuseLastLinkEnabled || stream.serverTarget != null) return

    val key = streamCacheKey ?: return
    val streamName = (stream.name?.takeIf { it.isNotBlank() } ?: stream.addonName)?.takeIf { it.isNotBlank() }
        ?: title

    scope.launch {
        streamLinkCacheDataStore.save(
            contentKey = key,
            url = url,
            streamName = streamName,
            headers = headers,
            filename = currentFilename,
            videoHash = currentVideoHash,
            videoSize = currentVideoSize,
            infoHash = stream.getEffectiveInfoHash(),
            fileIdx = stream.getEffectiveFileIdx(),
            bingeGroup = stream.behaviorHints?.bingeGroup,
            contentLanguage = contentLanguage,
            year = year,
            audioDelayMs = stream.behaviorHints?.audioDelayMs,
            audioDelayLanguage = stream.behaviorHints?.audioDelayLanguage,
            clearKeys = stream.behaviorHints?.clearKeys,
            addonName = stream.addonName,
            addonLogo = stream.addonLogo,
            streamDescription = stream.description
        )
    }
}

private fun PlayerRuntimeController.persistTorrentStreamForReuse(stream: Stream) {
    if (!streamReuseLastLinkEnabled) return

    val key = streamCacheKey ?: return
    val infoHash = stream.getEffectiveInfoHash() ?: return
    val streamName = (stream.name?.takeIf { it.isNotBlank() } ?: stream.addonName)?.takeIf { it.isNotBlank() }
        ?: title

    scope.launch {
        streamLinkCacheDataStore.save(
            contentKey = key,
            url = "",
            streamName = streamName,
            headers = emptyMap(),
            filename = stream.behaviorHints?.filename,
            videoHash = stream.behaviorHints?.videoHash,
            videoSize = stream.behaviorHints?.videoSize,
            infoHash = infoHash,
            fileIdx = stream.getEffectiveFileIdx(),
            sources = stream.sources,
            bingeGroup = stream.behaviorHints?.bingeGroup,
            contentLanguage = contentLanguage,
            year = year,
            audioDelayMs = stream.behaviorHints?.audioDelayMs,
            audioDelayLanguage = stream.behaviorHints?.audioDelayLanguage,
            clearKeys = stream.behaviorHints?.clearKeys,
            addonName = stream.addonName,
            addonLogo = stream.addonLogo,
            streamDescription = stream.description
        )
    }
}

private fun PlayerRuntimeController.openExternalStreamInBrowser(
    stream: Stream,
    fromEpisodePanel: Boolean
): Boolean {
    if (!stream.isExternal()) return false

    val externalUrl = stream.getStreamUrl()
    if (externalUrl.isNullOrBlank()) {
        _uiState.update {
            if (fromEpisodePanel) {
                it.finishEpisodeAutoPlaySearch(showStreamPicker = true).copy(
                    episodeStreamsError = context.getString(com.nuvio.tv.R.string.player_stream_error_invalid_external_url)
                )
            } else {
                it.copy(sourceStreamsError = context.getString(com.nuvio.tv.R.string.player_stream_error_invalid_external_url))
            }
        }
        return true
    }

    if (!openExternalStreamsInBrowserSetting) {
        // External-only entries (addon info/donation links) must never
        // hijack playback into the browser unless the user opted in.
        _uiState.update {
            if (fromEpisodePanel) {
                it.finishEpisodeAutoPlaySearch(showStreamPicker = true).copy(
                    episodeStreamsError = context.getString(com.nuvio.tv.R.string.player_stream_error_external_browser_disabled)
                )
            } else {
                it.copy(sourceStreamsError = context.getString(com.nuvio.tv.R.string.player_stream_error_external_browser_disabled))
            }
        }
        return true
    }

    val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(externalUrl))
        .addCategory(Intent.CATEGORY_BROWSABLE)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    runCatching {
        context.startActivity(browserIntent)
    }.onSuccess {
        _uiState.update {
            if (fromEpisodePanel) {
                it.copy(
                    showEpisodesPanel = false,
                    showEpisodeStreams = false,
                    isLoadingEpisodeStreams = false,
                    isEpisodeAutoPlaySearching = false,
                    episodeStreamsError = null
                )
            } else {
                it.copy(
                    showSourcesPanel = false,
                    isLoadingSourceStreams = false,
                    sourceStreamsError = null
                )
            }
        }
    }.onFailure { error ->
        _uiState.update {
            if (fromEpisodePanel) {
                it.finishEpisodeAutoPlaySearch(showStreamPicker = true).copy(
                    episodeStreamsError = error.message ?: context.getString(com.nuvio.tv.R.string.player_stream_error_open_external_link_failed)
                )
            } else {
                it.copy(sourceStreamsError = error.message ?: context.getString(com.nuvio.tv.R.string.player_stream_error_open_external_link_failed))
            }
        }
    }

    return true
}

/**
 * Test-build desired-audio selection (ClipBox-style): the audio menu
 * offers languages to *get*, not just this file's tracks. Tapping a
 * language (1) keeps it as the ranked autoplay preference, so future
 * plays, next episodes and source fallbacks prefer that language or
 * dual/multi audio, and player track preference follows the same
 * ranked list; (2) plays it now -- selects the matching track if the
 * current file has one, otherwise switches to the best matching
 * stream from the loaded sources pool (loading the pool first if
 * needed) and selects its matching track once tracks arrive.
 * Position is preserved by the normal source-switch path.
 */

/**
 * The currently playing audio language as a popup label: the selected
 * in-file track's detected language, else the label of its language
 * tag/name, else the original-language name, else null.
 */
internal fun PlayerRuntimeController.currentAudioLanguageLabel(): String? {
    val state = _uiState.value
    val tracks = state.serverAudioTracks.ifEmpty { state.audioTracks }
    val selected = tracks.firstOrNull { it.index == state.selectedAudioTrackIndex }
        ?: tracks.firstOrNull()
    val originalCode = normalizeOriginalAudioLanguageCode(contentLanguage)
    // The Desired pane only knows Original / Hindi / English / Others:
    // a playing language outside those (Tamil on a Telugu film,
    // undetermined tags, ...) collapses to Others, while the
    // Available side keeps showing the file's real track names.
    fun paneLabelForCode(code: String): String? {
        val normalized = normalizeOriginalAudioLanguageCode(code) ?: return null
        return when {
            normalized == "hi" -> "Hindi"
            normalized == "en" -> "English"
            originalCode != null && normalized == originalCode ->
                audioLanguageLabelForCode(originalCode) ?: AUTO_PLAY_AUDIO_ORIGINAL_LABEL
            else -> AUTO_PLAY_OTHERS_LABEL
        }
    }
    fun TrackInfo.detectedCode(): String? =
        normalizeOriginalAudioLanguageCode(language)
            ?: AUTO_PLAY_AUDIO_LANGUAGE_CODES.entries
                .firstOrNull { entry -> name.contains(entry.key, ignoreCase = true) }?.value
    val fromTrack = selected?.detectedCode()?.let { paneLabelForCode(it) }
    if (fromTrack != null) return fromTrack
    // Fall back to the playing stream's declared languages (first
    // one, Multi/dual markers dropped when a specific code exists).
    val declared = StreamRankingFacts.parse(
        buildString {
            append(state.currentStreamName.orEmpty()).append(' ')
            append(state.currentStreamDescription.orEmpty())
        }
    ).languages
    val specific = declared.firstOrNull { it != "multi" && it != "dual" } ?: declared.firstOrNull()
    val specificLabel = specific?.let { paneLabelForCode(it) }
    if (specificLabel != null) return specificLabel
    // Nothing recognised anywhere: the playing stream sits in Others.
    return if (declared.isEmpty()) AUTO_PLAY_OTHERS_LABEL else null
}

private fun rawLanguageCodeMatch(text: String, desiredLabels: List<String>): Boolean {
    val lower = text.lowercase(Locale.getDefault())
    return desiredLabels.any { label ->
        val code = AUTO_PLAY_AUDIO_LANGUAGE_CODES[label] ?: return@any false
        val three = when (code) {
            "en" -> "eng"; "de" -> "ger|deu"; "fr" -> "fre|fra"; "es" -> "spa"
            "pt" -> "por"; "zh" -> "chi|zho"; "ja" -> "jpn"; "ko" -> "kor"
            "hi" -> "hin"; "nl" -> "nld"; "it" -> "ita"; "ru" -> "rus"
            "ar" -> "ara"; "tr" -> "tur"; "pl" -> "pol"; "he" -> "heb"
            "uk" -> "ukr"; "ta" -> "tam"; "te" -> "tel"; "ml" -> "mal"
            "kn" -> "kan"; "bn" -> "ben"; "mr" -> "mar"; "pa" -> "pan"
            "ur" -> "urd"; "id" -> "ind"
            else -> code
        }
        Regex("(?:^|[^a-z0-9])(?:$code|$three)(?:[^a-z0-9]|$)")
            .containsMatchIn(lower) ||
            Regex("(?:^|[^a-z0-9])(?:$code|$three)(?:[^a-z0-9]|$)")
                .containsMatchIn(lower.replace('-', ' '))
    }
}

private fun PlayerRuntimeController.reconcileDesiredAudioAfterFailure(
    actualLabel: String?,
    requestedLabel: String
) {
    val target = actualLabel?.takeIf { it.isNotBlank() } ?: requestedLabel
    _uiState.update { it.copy(desiredAudioLanguages = listOf(target)) }
}

internal fun PlayerRuntimeController.selectDesiredAudioLanguage(languageLabel: String) {
    desiredAudioLanguageJob?.cancel()
    desiredAudioLanguageJob = scope.launch {
        val isMulti = languageLabel.equals(AUTO_PLAY_AUDIO_MULTI_LABEL, ignoreCase = true)
        val isOthers = languageLabel.equals(AUTO_PLAY_OTHERS_LABEL, ignoreCase = true)
        val ranked = when {
            isOthers -> listOf(languageLabel)
            isMulti -> listOf(AUTO_PLAY_AUDIO_MULTI_LABEL)
            else -> listOf(languageLabel, AUTO_PLAY_AUDIO_MULTI_LABEL)
        }
        playerSettingsDataStore.setStreamAutoPlayAudioLanguages(ranked)
        _uiState.update {
            it.copy(showAudioOverlay = false, desiredAudioLanguages = ranked)
        }
        // "Original" -- and its display name, e.g. "Korean" -- resolves
        // to the content's TMDB original language. "Others" has no
        // code: it targets streams with no recognised audio language.
        val originalCode = normalizeOriginalAudioLanguageCode(contentLanguage)
        val desiredCode = when {
            isOthers -> null
            languageLabel.equals(AUTO_PLAY_AUDIO_ORIGINAL_LABEL, ignoreCase = true) -> originalCode
            else -> AUTO_PLAY_AUDIO_LANGUAGE_CODES[languageLabel]
                ?: originalCode?.takeIf { code ->
                    languageLabel.equals(audioLanguageLabelForCode(code), ignoreCase = true)
                }
        }

        fun TrackInfo.matchesDesiredAudio(): Boolean {
            if (desiredCode == null) return false
            val code = normalizeOriginalAudioLanguageCode(language)
            // A known language tag wins over the display name: plenty
            // of rips are *named* "Hindi" while the audio inside is
            // really English, and the name alone must not count.
            return if (code != null) code == desiredCode
            else name.contains(languageLabel, ignoreCase = true)
        }

        fun selectTrack(index: Int) {
            if (_uiState.value.serverAudioTracks.isNotEmpty()) {
                selectServerAudio(index)
            } else {
                rememberAudioSelection(index)
                selectAudioTrack(index)
            }
        }

        // Start fetching servers right away -- the tap must never wait
        // for the audio popup to reopen. The panel pool loader runs in
        // the background and unpauses plugin search too (enabled
        // plugins are part of the pool, not just addons).
        streamRepository.setLocalPluginSearchPaused(false)
        loadSourceStreams(forceRefresh = false)

        // Already in this file? Select its matching track and done.
        val currentTracks = _uiState.value.serverAudioTracks.ifEmpty { _uiState.value.audioTracks }
        if (desiredCode != null) {
            val match = currentTracks.firstOrNull { it.matchesDesiredAudio() }
            if (match != null) {
                selectTrack(match.index)
                return@launch
            }
        } else if (isOthers && currentTracks.isNotEmpty()) {
            // Already playing an unrecognised-language stream.
            return@launch
        } else if (isMulti && currentTracks.size >= 2) {
            return@launch
        }

        // Otherwise switch to the best matching stream. Use the
        // sources-panel pool when it is already loaded; otherwise
        // search this title directly instead of depending on the
        // panel loader having populated state (which is how every
        // language tap used to end in the no-match toast).
        // Wait briefly for the background pool load (kicked above) to
        // land, so the candidate list comes from the panel pipeline --
        // same floors and same prioritisation as a manual pick.
        var pool = _uiState.value.sourceAllStreams
        if (pool.isEmpty()) {
            withTimeoutOrNull(25_000L) {
                while (isActive && _uiState.value.sourceAllStreams.isEmpty()) {
                    delay(250L)
                }
            }
            pool = _uiState.value.sourceAllStreams
        }
        if (pool.isEmpty()) {
            reconcileDesiredAudioAfterFailure(currentAudioLanguageLabel(), languageLabel)
            Toast.makeText(
                context,
                context.getString(R.string.audio_desired_no_match, languageLabel),
                Toast.LENGTH_SHORT
            ).show()
            return@launch
        }
        val stateNow = _uiState.value
        fun Stream.isCurrentStream(): Boolean =
            addonName == stateNow.currentStreamAddonName &&
                (name ?: addonName) == stateNow.currentStreamName &&
                getEffectiveInfoHash().equals(stateNow.currentStreamInfoHash, ignoreCase = true)
        // An explicit language tap overrides the size/quality/regex
        // caps, but only streams that actually carry the desired
        // audio count. Untagged streams count as English: most
        // files never label their (English) audio in the name.
        val matching = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            pool.filter { stream ->
            if (stream.isCurrentStream()) {
                false
            } else {
                val languages = StreamRankingFacts.parse(stream.autoPlaySearchableText()).languages
                audioLanguageScore(languages, ranked, contentLanguage) > 0 ||
                    (desiredCode == "en" && (languages.isEmpty() || "en" in languages)) ||
                    // Plugin/server filenames use tag-style codes the
                    // token patterns miss ("- hi", "eng-hi"): check the
                    // raw text for the ISO code or its 3-letter form.
                    rawLanguageCodeMatch(stream.autoPlaySearchableText(), ranked)
            }
            }
        }
        fun Stream.sameStreamAs(other: Stream): Boolean =
            addonName == other.addonName &&
                (name ?: addonName) == (other.name ?: other.addonName) &&
                getEffectiveInfoHash().equals(other.getEffectiveInfoHash(), ignoreCase = true)

        fun TrackInfo.detectedAudioLabel(): String? =
            normalizeOriginalAudioLanguageCode(language)?.let { code ->
                AUTO_PLAY_AUDIO_LANGUAGE_CODES.entries
                    .firstOrNull { it.value == code }?.key
                    ?: Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)
                        ?.replaceFirstChar { it.titlecase(Locale.ENGLISH) }
                        ?.takeIf { it.isNotBlank() }
            }

        fun pickFromMatching(candidates: List<Stream>): Stream? =
            StreamAutoPlaySelector.selectAutoPlayStream(
                streams = candidates,
                mode = StreamAutoPlayMode.REGEX_MATCH,
                regexPattern = "",
                source = StreamAutoPlaySource.ALL_SOURCES,
                installedAddonNames = emptySet(),
                selectedAddons = emptySet(),
                selectedPlugins = emptySet(),
                maxQuality = "ANY",
                maxSizeMb = 0L,
                audioLanguages = ranked,
                originalAudioLanguage = contentLanguage,
                warmedInfoHashes = torrentService.warmedInfoHashesSnapshot(),
                preferDirectOverTorrentOnly = true
            )

        val filterCode = desiredCode ?: when { isMulti -> "multi"; isOthers -> "others"; else -> null }
        if (filterCode == null) {
            val legacyPick = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                pickFromMatching(matching)
            }
            if (legacyPick == null) {
                reconcileDesiredAudioAfterFailure(currentAudioLanguageLabel(), languageLabel)
                Toast.makeText(
                    context,
                    context.getString(R.string.audio_desired_no_match, languageLabel),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            beginStreamFallbackSession(legacyPick, pool)
            switchToSourceStream(legacyPick)
            return@launch
        }

        // Background equivalent of the manual Sources-panel flow:
        // apply the Language filter to the full pool (same filtered
        // list, same order the panel shows) and try only those
        // streams, in order, until one really plays the requested
        // language. The player never leaves the current screen.
        val poolRanked = desiredCandidatesFromPool()
        val orderedCandidates: List<Stream> =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val panelFiltered = cinemaSources(poolRanked, mutableMapOf())
                    .applySourceFilters(SourceListFilters(languages = setOf(filterCode)))
                    .map { it.stream }
                    .filterNot { it.isCurrentStream() }
                if (panelFiltered.isNotEmpty()) {
                    panelFiltered
                } else {
                    // No stream advertises the language by name. Try
                    // ranked streams carrying no audio-language signal
                    // (plugins/servers often don't label audio; only
                    // opening one tells -- verified below, bounded to
                    // the top few, best ranked), then multi/dual ones.
                    val untagged = poolRanked.filter { stream ->
                        !stream.isCurrentStream() &&
                            StreamRankingFacts.parse(stream.autoPlaySearchableText()).languages.isEmpty()
                    }.take(3)
                    val multiTagged = poolRanked.filter { stream ->
                        !stream.isCurrentStream() &&
                            StreamRankingFacts.parse(stream.autoPlaySearchableText()).languages
                                .any { it == "multi" || it == "dual" }
                    }.take(2)
                    untagged + multiTagged
                }
            }
        if (orderedCandidates.isEmpty()) {
            reconcileDesiredAudioAfterFailure(currentAudioLanguageLabel(), languageLabel)
            Toast.makeText(
                context,
                context.getString(R.string.audio_desired_no_match, languageLabel),
                Toast.LENGTH_SHORT
            ).show()
            return@launch
        }

        var lastActualLabel: String? = null
        var verified = false
        var inconclusive = false
        for (candidate in orderedCandidates.take(4)) {
            if (verified || inconclusive) break
            if (!isActive) return@launch
            val baseSignature = _uiState.value.serverAudioTracks
                .ifEmpty { _uiState.value.audioTracks }
                .map { "${it.index}|${it.name}|${it.language}" }
            val candidateKey = "${candidate.addonName}|${candidate.name ?: candidate.addonName}|${candidate.getEffectiveInfoHash()?.lowercase()}"
            beginStreamFallbackSession(candidate, pool)
            switchToSourceStream(candidate)
            // Verify the stream that ends up playing (normally this
            // candidate; if an error fallback intervened, whichever
            // stream replaced it). A verdict is only reached once
            // the track list has arrived AND stopped changing --
            // tracks frequently trickle in over several seconds on
            // torrent streams, and reading a half-arrived list as
            // "language missing" is what caused switch thrashing.
            // Candidates come from the panel-filtered list in panel
            // order (best quality first); the first one that
            // verifies wins and switching stops for good.
            var waits = 0
            var stablePolls = 0
            var lastSignature: List<String>? = null
            var changedEver = false
            var adoptedKey: String? = null
            var failedStable = false
            while (waits < 96 && !verified && !failedStable) {
                if (!isActive) return@launch
                val nowState = _uiState.value
                val tracks = nowState.serverAudioTracks.ifEmpty { nowState.audioTracks }
                val signature = tracks.map { "${it.index}|${it.name}|${it.language}" }
                if (tracks.isNotEmpty() && signature != baseSignature) changedEver = true
                // Another stream took over underneath us (error
                // fallback): adopt it as the stream under test and
                // restart stability counting for its track list.
                val identityKey = "${nowState.currentStreamAddonName}|${nowState.currentStreamName}|${nowState.currentStreamInfoHash?.lowercase()}"
                if (identityKey != candidateKey && identityKey != adoptedKey &&
                    !nowState.currentStreamName.isNullOrBlank()
                ) {
                    adoptedKey = identityKey
                    lastSignature = null
                    stablePolls = 0
                }
                val match = if (isMulti || isOthers) {
                    // Multi wants 2+ tracks; Others accepts whatever
                    // the unrecognised stream actually carries.
                    if (changedEver && (!isMulti || tracks.size >= 2)) tracks.firstOrNull() else null
                } else {
                    tracks.firstOrNull { it.matchesDesiredAudio() }
                }
                if (match != null && changedEver) {
                    if (!isMulti && !isOthers) {
                        val selected = tracks.firstOrNull { it.isSelected }?.index
                            ?: nowState.selectedAudioTrackIndex
                        if (match.index != selected) selectTrack(match.index)
                    }
                    verified = true
                    break
                }
                if (signature == lastSignature && tracks.isNotEmpty()) {
                    stablePolls++
                } else {
                    stablePolls = 0
                    lastSignature = signature
                }
                if (changedEver && stablePolls >= 10) {
                    // Track list arrived and settled without the
                    // wanted language: this stream only claims it.
                    val playing = tracks.firstOrNull { it.isSelected }
                        ?: tracks.firstOrNull { it.index == nowState.selectedAudioTrackIndex }
                        ?: tracks.firstOrNull()
                    playing?.detectedAudioLabel()?.let { lastActualLabel = it }
                    failedStable = true
                    break
                }
                delay(250)
                waits++
            }
            if (!verified && !failedStable) {
                // Nothing conclusive within ~24s (slow metadata /
                // connection): leave the current stream loading
                // instead of hopping to the next candidate.
                inconclusive = true
            }
        }
        if (verified && isOthers) {
            // The opened stream turned out to carry a recognised
            // language: show that on the Desired side too.
            val actual = currentAudioLanguageLabel()
            _uiState.update {
                it.copy(desiredAudioLanguages = listOf(actual ?: AUTO_PLAY_OTHERS_LABEL))
            }
        }
        if (inconclusive && !verified) {
            // Left the stream loading without a verdict: the panes
            // must still agree with whatever ends up playing.
            reconcileDesiredAudioAfterFailure(currentAudioLanguageLabel(), languageLabel)
        }
        if (!verified && !inconclusive) {
            // Every filtered stream lacked the requested language in
            // its actual audio: point the selection at what is really
            // playing instead of leaving the requested language lit.
            val actual = lastActualLabel
            if (actual != null && !actual.equals(languageLabel, ignoreCase = true)) {
                val corrected = listOf(actual, AUTO_PLAY_AUDIO_MULTI_LABEL)
                playerSettingsDataStore.setStreamAutoPlayAudioLanguages(corrected)
                _uiState.update { it.copy(desiredAudioLanguages = corrected) }
            } else {
                Toast.makeText(
                    context,
                    context.getString(R.string.audio_desired_no_match, languageLabel),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
}

private suspend fun PlayerRuntimeController.desiredCandidatesFromPool(): List<Stream> {
    val pool = _uiState.value.sourceAllStreams
    if (pool.isEmpty()) return emptyList()
    val installedAddonNames = streamAddonsFor(currentVideoId ?: contentId ?: "").map { it.displayName }.toSet()
    // Parsing/ranking hundreds of streams on the main thread freezes
    // the UI past Android's ANR window: taps queue up, even dismissing
    // the popup stops responding, and the system kills the app.
    return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        desiredCandidatesFromPoolBlocking(pool, installedAddonNames)
    }
}

private fun PlayerRuntimeController.desiredCandidatesFromPoolBlocking(
    pool: List<Stream>,
    installedAddonNames: Set<String>
): List<Stream> {
    val isEpisode = contentType in listOf("series", "tv")
    val settings = currentPlayerSettingsForReport
    val known = mutableMapOf<Stream, com.nuvio.tv.ui.screens.stream.CinemaSource>()
    val panelFiltered = try {
        cinemaSources(pool, known).filter { !it.isSupportAsk }.map { it.stream }
            .filterOutBelowQualitySizeFloors(isEpisode)
            .filterOutDisallowedAudioLanguages(contentLanguage)
    } catch (_: Exception) {
        pool.filterOutBelowQualitySizeFloors(isEpisode)
            .filterOutDisallowedAudioLanguages(contentLanguage)
    }
    val rankedIds = java.util.IdentityHashMap<Stream, Int>()
    val rankList = StreamAutoPlaySelector.rankedAutoPlayCandidates(
        streams = panelFiltered,
        mode = settings.streamAutoPlayMode,
        regexPattern = settings.streamAutoPlayRegex,
        source = settings.streamAutoPlaySource,
        installedAddonNames = installedAddonNames,
        selectedAddons = settings.streamAutoPlaySelectedAddons,
        selectedPlugins = settings.streamAutoPlaySelectedPlugins,
        maxQuality = settings.streamAutoPlayMaxQuality,
        maxSizeMb = settings.streamAutoPlayMaxSizeMb,
        originalAudioLanguage = contentLanguage,
        preferDirectOverTorrentOnly = true
    )
    rankList.forEachIndexed { index, stream -> rankedIds[stream] = index }
    return panelFiltered.sortedWith(compareBy<Stream> { rankedIds[it] ?: Int.MAX_VALUE }
        .thenBy { rankList.indexOf(it) })
}

private fun PlayerRuntimeController.recordDetectedAudioLanguagesFromStreams(streams: List<Stream>) {
    if (streams.isEmpty()) return
    val counts = linkedMapOf<String, Int>()
    streams.forEach { stream ->
        StreamAutoPlaySelector.detectedAudioLanguageLabels(stream).forEach { label ->
            counts[label] = (counts[label] ?: 0) + 1
        }
    }
    if (counts.isEmpty()) return
    val ordered = counts.entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .map { it.key }
    com.nuvio.tv.core.player.StreamAudioLanguagePool.record(currentVideoId, ordered)
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun PlayerRuntimeController.switchToSourceStream(
    stream: Stream,
    // Source fallback keeps the sources panel open across attempts so the
    // user can watch which source is being tried (auto-scrolled into view).
    keepSourcesPanel: Boolean = false
) {
    if (resolveUsenetForSwitch(stream, fromEpisodePanel = false)) return
    sourceStreamsScope?.cancel()
    sourceStreamsScope = null
    sourceStreamsJob = null
    streamRepository.setLocalPluginSearchPaused(true)
    if (openExternalStreamInBrowser(stream = stream, fromEpisodePanel = false)) {
        return
    }

    if (stream.serverTarget != null && stream.getStreamUrl().isNullOrBlank()) {
        debridResolveJob?.cancel()
        _uiState.update { it.copy(isLoadingSourceStreams = true, sourceStreamsError = null) }
        debridResolveJob = scope.launch {
            val prepared = prepareServerStream(stream)
            debridResolveJob = null
            if (prepared != null) {
                switchToSourceStream(prepared, keepSourcesPanel = keepSourcesPanel)
            } else {
                _uiState.update { it.copy(isLoadingSourceStreams = false) }
            }
        }
        return
    }

    if (stream.youTubeIdToResolve() != null) {
        debridResolveJob?.cancel()
        _uiState.update { it.copy(isLoadingSourceStreams = true, sourceStreamsError = null) }
        debridResolveJob = scope.launch {
            val resolved = resolveYouTubeStream(stream)
            debridResolveJob = null
            if (resolved != null) {
                switchToSourceStream(resolved, keepSourcesPanel = keepSourcesPanel)
            } else {
                _uiState.update {
                    it.copy(
                        isLoadingSourceStreams = false,
                        sourceStreamsError = context.getString(com.nuvio.tv.R.string.youtube_resolution_failed)
                    )
                }
            }
        }
        return
    }

    if (stream.isTorrent()) {
        debridResolveJob?.cancel()
        _uiState.update { it.copy(isLoadingSourceStreams = true, sourceStreamsError = null) }
        debridResolveJob = scope.launch {
            val resolved = resolveDirectDebridStreamIfNeeded(stream, currentSeason, currentEpisode)
            debridResolveJob = null
            if (resolved != null && !resolved.getStreamUrl().isNullOrBlank()) {
                switchToSourceStream(resolved, keepSourcesPanel = keepSourcesPanel)
            } else if (resolved != null) {
                switchToTorrentSourceStream(resolved)
            } else {
                _uiState.update {
                    it.copy(
                        isLoadingSourceStreams = false,
                        sourceStreamsError = context.getString(com.nuvio.tv.R.string.player_stream_error_invalid_url)
                    )
                }
            }
        }
        return
    }

    val url = stream.getStreamUrl()
    if (url.isNullOrBlank()) {
        if (stream.isDirectDebrid()) {
            debridResolveJob?.cancel()
            _uiState.update { it.copy(isLoadingSourceStreams = true, sourceStreamsError = null) }
            debridResolveJob = scope.launch {
                val resolved = resolveDirectDebridStreamIfNeeded(stream, currentSeason, currentEpisode)
                if (resolved != null && !resolved.getStreamUrl().isNullOrBlank()) {
                    debridResolveJob = null
                    switchToSourceStream(resolved, keepSourcesPanel = keepSourcesPanel)
                } else {
                    debridResolveJob = null
                    _uiState.update {
                        it.copy(
                            isLoadingSourceStreams = false,
                            sourceStreamsError = context.getString(com.nuvio.tv.R.string.player_stream_error_invalid_url)
                        )
                    }
                }
            }
            return
        }
        _uiState.update { it.copy(sourceStreamsError = context.getString(com.nuvio.tv.R.string.player_stream_error_invalid_url)) }
        return
    }

    com.nuvio.tv.core.usenet.UsenetSidecar.peek()?.releaseIfDifferent(url)
    // Stop any active torrent before switching to HTTP stream
    stopTorrentStream()

    nextEpisodeAutoPlayJob?.cancel()
    nextEpisodeAutoPlayJob = null

    val resumePositionMs = currentPlaybackPositionMs()?.coerceAtLeast(0L) ?: 0L
    flushPlaybackSnapshotForSwitchOrExit()

    val newHeaders = PlayerMediaSourceFactory.sanitizeHeaders(
        stream.behaviorHints?.proxyHeaders?.request
    )

    resetLoadingOverlayForNewStream()
    releasePlayer(flushPlaybackState = false)

    applySelectedStreamState(
        stream = stream,
        url = url,
        headers = newHeaders
    )
    val playbackUrl = currentStreamUrl
    val playbackHeaders = currentHeaders
    persistSelectedStreamForReuse(stream = stream, url = playbackUrl, headers = playbackHeaders)
    persistStreamRouteState(stream, isTorrent = false)

    // Reset stream-state error flags for the new stream.
    hasRetriedCurrentStreamAfter416 = false
    resetErrorRetryState()
    hasRetriedCurrentStreamAfterUnexpectedNpe = false
    hasRetriedCurrentStreamAfterMediaPeriodHolderCrash = false
    subtitleDisabledByPersistedPreference = false
    subtitleAddonRestoredByPersistedPreference = false
    pendingRestoredAddonSubtitle = null
    lastSavedPosition = 0L
    _exoPlayer?.stop()
    resetLoadingOverlayForNewStream()

    _uiState.update {
        it.clearFrameRateDetection().copy(
            isBuffering = true,
            error = null,
            currentStreamName = stream.name ?: stream.addonName,
            currentStreamUrl = playbackUrl,
            currentStreamInfoHash = stream.infoHash ?: stream.clientResolve?.infoHash,
            currentStreamFileIdx = stream.clientResolve?.fileIdx,
            currentStreamAddonName = stream.addonName,
            currentStreamDescription = stream.description,
            audioTracks = emptyList(),
            subtitleTracks = emptyList(),
            selectedAudioTrackIndex = -1,
            selectedSubtitleTrackIndex = -1,
            chapters = emptyList(),
            showChaptersPanel = false,
            showSourcesPanel = if (keepSourcesPanel) it.showSourcesPanel else false,
            isLoadingSourceStreams = false,
            sourceStreamsError = null,
            isTorrentStream = false
        )
    }
    if (resumePositionMs > 0L) {
        pendingResumeProgress = null
        _uiState.update { it.copy(pendingSeekPosition = resumePositionMs) }
    }
    clearChapterSkipState()
    recomputeMergedSkipIntervals()
    showStreamSourceIndicator(stream)
    resetPostPlayOverlayState(clearEpisode = false)

    _exoPlayer?.let { player ->
        scope.launch {
            try {
                val playerSettings = playerSettingsDataStore.playerSettings.first()
                runAfrPreflightIfEnabled(
                    url = playbackUrl,
                    headers = playbackHeaders,
                    frameRateMatchingMode = playerSettings.frameRateMatchingMode,
                    resolutionMatchingEnabled = playerSettings.resolutionMatchingEnabled,
                    mimeType = currentStreamMimeType
                )
                player.setMediaSource(
                    mediaSourceFactory.createMediaSource(
                        context = context,
                        url = playbackUrl,
                        headers = playbackHeaders,
                        filename = currentFilename,
                        responseHeaders = currentStreamResponseHeaders,
                        mimeTypeOverride = currentStreamMimeType,
                        audioDelayUsProvider = audioDelayUs::get,
                        cacheKey = currentStreamCacheKey,
                        cacheContentKey = vodCacheContentKey(),
                        bluray = currentStreamBluray,
                        clearKeys = currentClearKeys
                    )
                )
                player.playWhenReady = true
                com.nuvio.tv.core.usenet.UsenetStartupDiagnostics.mark(playbackUrl, "prepare")
                player.prepare()
                recordDistinctPluginPlay(
                    bingeGroup = stream.behaviorHints?.bingeGroup,
                    playbackIdentity = stream.getEffectiveInfoHash() ?: playbackUrl
                )
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: context.getString(com.nuvio.tv.R.string.player_error_play_stream_failed)) }
            }
        }
    } ?: run {
        val fallbackPosition = streamFallbackResumePosition
        if (fallbackPosition != null) {
            pendingResumeProgress = null
            _uiState.update { it.copy(pendingSeekPosition = fallbackPosition) }
        }
        initializePlayer(playbackUrl, playbackHeaders, startPaused = fallbackPosition != null && streamFallbackStartPaused)
        if (playbackUrl.isNotEmpty()) {
            recordDistinctPluginPlay(
                bingeGroup = stream.behaviorHints?.bingeGroup,
                playbackIdentity = stream.getEffectiveInfoHash() ?: playbackUrl
            )
        }
    }

    if (streamFallbackResumePosition == null) loadSavedProgressFor(currentSeason, currentEpisode)
}

internal fun PlayerRuntimeController.dismissEpisodesPanel() {
    episodeStreamsScope?.cancel()
    episodeStreamsScope = null
    episodeStreamsJob = null
    if (_uiState.value.isEpisodeAutoPlaySearching) {
        debridResolveJob?.cancel()
        debridResolveJob = null
    }
    streamRepository.setLocalPluginSearchPaused(true)
    _uiState.update {
        it.copy(
            showEpisodesPanel = false,
            showEpisodeStreams = false,
            isLoadingEpisodeStreams = false,
            isEpisodeAutoPlaySearching = false
        )
    }
    scheduleHideControls()
}

internal fun PlayerRuntimeController.selectEpisodesSeason(season: Int) {
    val all = _uiState.value.episodesAll
    if (all.isEmpty()) return

    val seasons = _uiState.value.episodesAvailableSeasons
    if (seasons.isNotEmpty() && season !in seasons) return

    val episodesForSeason = all
        .filter { (it.season ?: -1) == season }
        .sortedWith(compareBy<Video> { it.episode ?: Int.MAX_VALUE }.thenBy { it.title })

    _uiState.update {
        it.copy(
            episodesSelectedSeason = season,
            episodes = episodesForSeason
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun PlayerRuntimeController.switchToTorrentSourceStream(
    stream: Stream
) {
    val infoHash = stream.getEffectiveInfoHash() ?: return
    sourceStreamsScope?.cancel()
    sourceStreamsScope = null
    sourceStreamsJob = null
    stopTorrentStream()
    nextEpisodeAutoPlayJob?.cancel()
    nextEpisodeAutoPlayJob = null
    flushPlaybackSnapshotForSwitchOrExit()
    resetLoadingOverlayForNewStream()
    releasePlayer(flushPlaybackState = false)
    hasRetriedCurrentStreamAfter416 = false
    errorRetryCount = 0
    subtitleDisabledByPersistedPreference = false
    subtitleAddonRestoredByPersistedPreference = false
    pendingRestoredAddonSubtitle = null
    lastSavedPosition = 0L
    _uiState.update {
        it.clearFrameRateDetection().copy(
            isBuffering = true,
            error = null,
            currentStreamName = stream.name ?: stream.addonName,
            currentStreamUrl = "",
            currentStreamInfoHash = stream.infoHash ?: stream.clientResolve?.infoHash,
            currentStreamFileIdx = stream.clientResolve?.fileIdx,
            currentStreamAddonName = stream.addonName,
            currentStreamDescription = stream.description,
            audioTracks = emptyList(),
            subtitleTracks = emptyList(),
            selectedAudioTrackIndex = -1,
            selectedSubtitleTrackIndex = -1,
            chapters = emptyList(),
            showChaptersPanel = false,
            showSourcesPanel = false,
            isLoadingSourceStreams = false,
            sourceStreamsError = null,
            isTorrentStream = true
        )
    }
    clearChapterSkipState()
    recomputeMergedSkipIntervals()
    applyStreamMetadata(stream)
    currentFilename = com.nuvio.tv.core.player.FilenameEpisodeMatcher.streamFilename(stream)
    showStreamSourceIndicator(stream)
    resetPostPlayOverlayState(clearEpisode = false)
    launchTorrentSourceStream(stream, infoHash, loadSavedProgress = true)
    persistTorrentStreamForReuse(stream)
    persistStreamRouteState(stream, isTorrent = true)
}

private fun PlayerRuntimeController.switchToTorrentEpisodeStream(
    stream: Stream,
    forcedTargetVideo: Video?,
    isAutoPlay: Boolean
) {
    val infoHash = stream.getEffectiveInfoHash()
    if (infoHash == null) {
        _uiState.update {
            it.finishEpisodeAutoPlaySearch(showStreamPicker = true).copy(
                isLoadingEpisodeStreams = false,
                episodeStreamsError = context.getString(com.nuvio.tv.R.string.player_stream_error_invalid_url)
            )
        }
        return
    }
    consecutiveAutoPlayCount = nextConsecutiveAutoPlayCount(
        currentCount = consecutiveAutoPlayCount,
        isAutoPlay = isAutoPlay
    )
    stopTorrentStream()
    switchToEpisodeStreamCommon(stream, forcedTargetVideo, showSourceIndicator = !isAutoPlay)
    // A torrent source never falls back, so the episode starts with nothing to fall back from.
    restartSourceFallback(playbackUrl = "", autoSelection = null)
    launchTorrentSourceStream(stream, infoHash, loadSavedProgress = true)
    persistTorrentStreamForReuse(stream)
    persistStreamRouteState(stream, isTorrent = true)
}

internal fun PlayerRuntimeController.loadEpisodesIfNeeded() {
    val type = contentType
    val id = contentId
    if (type.isNullOrBlank() || id.isNullOrBlank()) return
    if (type !in listOf("series", "tv")) return
    if (_uiState.value.episodesAll.isNotEmpty() || _uiState.value.isLoadingEpisodes) return

    scope.launch {
        _uiState.update { it.copy(isLoadingEpisodes = true, episodesError = null) }

        when (
            val result = metaRepository.getMetaFromAllAddons(type = type, id = id)
                .first { it !is NetworkResult.Loading }
        ) {
            is NetworkResult.Success -> {
                val allEpisodes = result.data.videos
                    .sortedWith(
                        compareBy<Video> { it.season ?: Int.MAX_VALUE }
                            .thenBy { it.episode ?: Int.MAX_VALUE }
                            .thenBy { it.title }
                    )

                applyMetaDetails(result.data)

                val seasons = allEpisodes
                    .mapNotNull { it.season }
                    .distinct()
                    .sorted()

                val preferredSeason = when {
                    currentSeason != null && seasons.contains(currentSeason) -> currentSeason
                    initialSeason != null && seasons.contains(initialSeason) -> initialSeason
                    else -> seasons.firstOrNull { it > 0 } ?: seasons.firstOrNull() ?: 1
                }

                val selectedSeason = preferredSeason ?: 1
                val episodesForSeason = allEpisodes
                    .filter { (it.season ?: -1) == selectedSeason }
                    .sortedWith(compareBy<Video> { it.episode ?: Int.MAX_VALUE }.thenBy { it.title })

                _uiState.update {
                    it.copy(
                        isLoadingEpisodes = false,
                        episodesAll = allEpisodes,
                        episodesAvailableSeasons = seasons,
                        episodesSelectedSeason = selectedSeason,
                        episodes = episodesForSeason,
                        episodesError = null
                    )
                }
            }

            is NetworkResult.Error -> {
                _uiState.update { it.copy(isLoadingEpisodes = false, episodesError = result.message) }
            }

            NetworkResult.Loading -> {
            }
        }
    }
}

internal fun PlayerRuntimeController.loadStreamsForEpisode(video: Video) {
    loadStreamsForEpisode(video = video, forceRefresh = false, manualSelection = false)
}

internal fun PlayerRuntimeController.buildEpisodeRequestKey(type: String, video: Video): String {
    return "$type|${video.id}|${video.season ?: -1}|${video.episode ?: -1}"
}

internal fun PlayerRuntimeController.loadStreamsForEpisode(video: Video, forceRefresh: Boolean) {
    loadStreamsForEpisode(video, forceRefresh, manualSelection = true)
}

/**
 * Below-player panel episode tap (AniLife-style): continue on the same
 * server/addon that is playing the current episode instead of exiting the
 * player and re-searching every source. Falls back to the stream picker
 * when that server has no stream for the requested episode.
 */
internal fun PlayerRuntimeController.playEpisodeWithCurrentServer(video: Video) {
    loadStreamsForEpisode(
        video = video,
        forceRefresh = false,
        manualSelection = false,
        preferredAddonName = _uiState.value.currentStreamAddonName
    )
}

private fun bracketTokensOf(text: String?): Set<String> =
    Regex("\\[([^\\]]+)]").findAll(text.orEmpty())
        .map { it.groupValues[1].trim().lowercase() }
        .toSet()

private fun parseStreamResolution(text: String?): Int? {
    if (text.isNullOrBlank()) return null
    val lower = text.lowercase()
    Regex("(\\d{3,4})\\s?p\\b").find(lower)?.groupValues?.get(1)?.toIntOrNull()
        ?.takeIf { it in 144..4320 }?.let { return it }
    return when {
        "2160" in lower || "4k" in lower -> 2160
        "1080" in lower -> 1080
        "720" in lower -> 720
        "480" in lower -> 480
        "360" in lower -> 360
        else -> null
    }
}

private fun Stream.parsedResolution(): Int? =
    parseStreamResolution(name) ?: parseStreamResolution(description)

/**
 * Pick the stream from [preferredAddonName] (falling back to the current
 * binge group), preferring the same server tag (e.g. [Pixeldrain]) as the
 * stream that is currently playing, then list order (addons order their
 * streams best-first, and the caller already sorted by source order).
 *
 * When [settings] carries an auto mode, the pool is first constrained
 * exactly like the general autoplay selector: quality/size caps always,
 * the user's regex in regex mode. A server version that breaks them
 * (4K, oversized) must never win just because its server loaded first;
 * when nothing in the pool fits, the full pool is used — the same
 * fallback the selector applies. The constrained pool is then ranked
 * with the shared best-match ranking.
 */
private fun PlayerRuntimeController.selectPreferredServerStream(
    streams: List<Stream>,
    preferredAddonName: String,
    settings: PlayerSettings? = null
): Stream? {
    if (streams.isEmpty() || preferredAddonName.isBlank()) return null
    val state = _uiState.value
    val currentTokens = lastPlayedStreamTokens.ifEmpty {
        bracketTokensOf(state.currentStreamName) + bracketTokensOf(state.currentStreamDescription)
    }
    val currentResolution = lastPlayedResolution
        ?: parseStreamResolution(state.currentStreamName)
        ?: parseStreamResolution(state.currentStreamDescription)
    val sameAddon = streams.filter { it.addonName.equals(preferredAddonName, ignoreCase = true) }
    val bingeGroup = currentStreamBingeGroup
    val pool = sameAddon.ifEmpty {
        if (bingeGroup.isNullOrBlank()) {
            emptyList()
        } else {
            streams.filter { it.behaviorHints?.bingeGroup == bingeGroup }
        }
    }.filterOutDisallowedAudioLanguages(contentLanguage)
    if (pool.isEmpty()) return null
    val autoSettings = settings?.takeIf { it.streamAutoPlayMode != StreamAutoPlayMode.MANUAL }
    val constrainedPool = autoSettings?.let { s ->
        var filtered = pool.filter {
            it.matchesStreamConstraints(s.streamAutoPlayMaxQuality, s.streamAutoPlayMaxSizeMb)
        }
        if (s.streamAutoPlayMode == StreamAutoPlayMode.REGEX_MATCH) {
            filtered = filtered.filter { matchesAutoPlayRegex(it, s.streamAutoPlayRegex) }
        }
        filtered
    } ?: pool
    if (constrainedPool.isEmpty()) return null
    if (autoSettings != null) {
        StreamAutoPlaySelector.selectBestMatch(constrainedPool, contentLanguage)?.let { return it }
    }
    // Same flavour as the episode that is playing: strongest bracket-token
    // overlap ([1080p], [DUB], codec...), then the rendition closest to the
    // current resolution (exact, then nearest above, then nearest below) --
    // never silently drop to the lowest quality on the next episode.
    fun resolutionPenalty(stream: Stream): Int {
        val res = stream.parsedResolution() ?: return 100_000
        val target = currentResolution ?: return 0
        return when {
            res == target -> 0
            res > target -> (res - target) / 10
            else -> target - res
        }
    }
    return constrainedPool.sortedWith(
        compareByDescending<Stream> { stream ->
            (bracketTokensOf(stream.name) + bracketTokensOf(stream.description)).count { it in currentTokens }
        }.thenBy { resolutionPenalty(it) }
    ).firstOrNull() ?: constrainedPool.first()
}

/**
 * AniLife-style instant episode switch: stop the current video on the spot
 * (full player teardown, exactly like switchToEpisodeStreamCommon does) and
 * show the loading screen while the next episode's stream is being found,
 * instead of letting the current episode keep playing in the background.
 * The snapshot is flushed here, while the position is still valid; the
 * switch path skips its own flush via flushedAtCutUrl. If the user cancels
 * (stream picker dismissed), restoreStreamAfterCancelledSwitch restarts
 * the episode that was playing.
 */
internal fun PlayerRuntimeController.beginInstantEpisodeSwitch(targetVideo: Video? = null) {
    if (flushedAtCutUrl == null && currentStreamUrl.isNotBlank()) {
        flushPlaybackSnapshotForSwitchOrExit()
        flushedAtCutUrl = currentStreamUrl
    }
    if (cutRestoreUrl.isNullOrBlank() && currentStreamUrl.isNotBlank()) {
        cutRestoreUrl = currentStreamUrl
        cutRestorePositionMs = currentPlaybackPositionMs() ?: 0L
        cutRestoreVideoId = currentVideoId
        cutRestoreSeason = currentSeason
        cutRestoreEpisode = currentEpisode
        cutRestoreEpisodeTitle = currentEpisodeTitle
    }
    if (targetVideo != null && targetVideo.id != currentVideoId) {
        // Move the panel identity to the tapped episode right away, so the
        // below-player list highlight and header update on tap instead of
        // only once the new stream actually starts seconds later.
        currentVideoId = targetVideo.id
        currentSeason = targetVideo.season ?: currentSeason
        currentEpisode = targetVideo.episode ?: currentEpisode
        currentEpisodeTitle = targetVideo.title
        refreshScrobbleItem()
    }
    releasePlayer(flushPlaybackState = false)
    _uiState.update {
        it.copy(
            showLoadingOverlay = true,
            isEpisodeAutoPlaySearching = true,
            showPlayerLoadingStatus = true,
            loadingMessage = context.getString(com.nuvio.tv.R.string.player_loading_preparing),
            loadingProgress = null,
            error = null,
            currentVideoId = currentVideoId,
            currentSeason = currentSeason,
            currentEpisode = currentEpisode,
            currentEpisodeTitle = currentEpisodeTitle
        )
    }
}

internal fun PlayerRuntimeController.restoreStreamAfterCancelledSwitch() {
    val url = cutRestoreUrl ?: return
    val position = cutRestorePositionMs
    val prevVideoId = cutRestoreVideoId
    val prevSeason = cutRestoreSeason
    val prevEpisode = cutRestoreEpisode
    val prevEpisodeTitle = cutRestoreEpisodeTitle
    cutRestoreUrl = null
    flushedAtCutUrl = null
    cutRestoreVideoId = null
    cutRestoreSeason = null
    cutRestoreEpisode = null
    cutRestoreEpisodeTitle = null
    if (currentStreamUrl != url) return
    if (prevVideoId != null && prevVideoId != currentVideoId) {
        currentVideoId = prevVideoId
        currentSeason = prevSeason
        currentEpisode = prevEpisode
        currentEpisodeTitle = prevEpisodeTitle
        refreshScrobbleItem()
    }
    _uiState.update {
        it.copy(
            showLoadingOverlay = true,
            isEpisodeAutoPlaySearching = false,
            loadingMessage = context.getString(com.nuvio.tv.R.string.player_loading_preparing),
            error = null,
            currentVideoId = currentVideoId,
            currentSeason = currentSeason,
            currentEpisode = currentEpisode,
            currentEpisodeTitle = currentEpisodeTitle
        )
    }
    scheduleDeferredPlayerReinitialize(fromPositionMs = position)
}

internal fun PlayerRuntimeController.loadStreamsForEpisode(
    video: Video,
    forceRefresh: Boolean,
    manualSelection: Boolean,
    preferredAddonName: String? = null
) {
    streamRepository.setLocalPluginSearchPaused(false)
    val type = contentType
    if (type.isNullOrBlank()) {
        _uiState.update { it.copy(episodeStreamsError = context.getString(com.nuvio.tv.R.string.player_stream_error_missing_content_type)) }
        return
    }

    if (video.id != currentVideoId) {
        beginInstantEpisodeSwitch(video)
    }
    val requestKey = buildEpisodeRequestKey(type = type, video = video)
    episodeStreamsScope?.cancel()
    episodeStreamsScope = null
    episodeStreamsJob = null
    if (_uiState.value.isEpisodeAutoPlaySearching) {
        debridResolveJob?.cancel()
        debridResolveJob = null
    }
    _uiState.update { it.finishEpisodeAutoPlaySearch() }
    val newScope = kotlinx.coroutines.CoroutineScope(scope.coroutineContext + kotlinx.coroutines.SupervisorJob())
    episodeStreamsScope = newScope
    episodeStreamsJob = newScope.launch {
        val rawPlayerSettings = when {
            hasObservedPlayerSettings -> currentPlayerSettingsForReport
            else -> playerSettingsDataStore.playerSettings.first()
        }
        val playerSettings = if (manualSelection) null else rawPlayerSettings
        val autoPlaySettings = playerSettings?.takeIf { it.streamAutoPlayMode != StreamAutoPlayMode.MANUAL }
        _uiState.update { it.copy(isEpisodeAutoPlaySearching = autoPlaySettings != null) }
        val state = _uiState.value
        val hasCachedPayload = state.episodeAllStreams.isNotEmpty() || state.episodeStreamsError != null
        if (!forceRefresh && requestKey == episodeStreamsCacheRequestKey && hasCachedPayload) {
            if (preferredAddonName != null) {
                val preferredStream = selectPreferredServerStream(
                    state.episodeAllStreams, preferredAddonName, rawPlayerSettings
                )
                if (preferredStream != null) {
                    switchToEpisodeStream(
                        stream = preferredStream,
                        forcedTargetVideo = video,
                        isAutoPlay = true,
                        autoSelection = SourceFallbackHandoff.TriedSources.None
                    )
                    return@launch
                }
            }
            if (autoPlaySettings != null) {
                val selectedStream = selectEpisodeAutoPlayStream(
                    video = video,
                    settings = autoPlaySettings,
                    streams = state.episodeAllStreams
                )
                if (selectedStream != null) {
                    switchToEpisodeStream(
                        stream = selectedStream,
                        forcedTargetVideo = video,
                        isAutoPlay = true,
                        autoSelection = SourceFallbackHandoff.TriedSources.None
                    )
                    return@launch
                }
            }
            _uiState.update {
                it.copy(
                    showEpisodeStreams = true,
                    isLoadingEpisodeStreams = false,
                    isEpisodeAutoPlaySearching = false,
                    episodeStreamsForVideoId = video.id,
                    episodeStreamsSeason = video.season,
                    episodeStreamsEpisode = video.episode,
                    episodeStreamsTitle = video.title
                )
            }
            return@launch
        }

        val targetChanged = requestKey != episodeStreamsCacheRequestKey
        episodeStreamsCacheRequestKey = requestKey
        val previousAddonFilter = _uiState.value.episodeSelectedAddonFilter
        _uiState.update {
            it.copy(
                showEpisodeStreams = autoPlaySettings == null,
                isLoadingEpisodeStreams = true,
                episodeStreamsError = null,
                episodeAllStreams = if (forceRefresh || targetChanged) emptyList() else it.episodeAllStreams,
                episodeSelectedAddonFilter = if (forceRefresh || targetChanged) null else it.episodeSelectedAddonFilter,
                episodeFilteredStreams = if (forceRefresh || targetChanged) emptyList() else it.episodeFilteredStreams,
                episodeAvailableAddons = if (forceRefresh || targetChanged) emptyList() else it.episodeAvailableAddons,
                episodeSourceChips = if (forceRefresh || targetChanged) emptyList() else it.episodeSourceChips,
                episodeStreamsForVideoId = video.id,
                episodeStreamsSeason = video.season,
                episodeStreamsEpisode = video.episode,
                episodeStreamsTitle = video.title
            )
        }

        val installedAddons = streamAddonsFor(video.id)
        val installedAddonOrder = installedAddons.map { it.displayName }
        val sourceOrder = streamSourceOrder(installedAddons)
        val installedAddonNames = installedAddonOrder.toSet()
        val preferredServerNames = serverStreams.preferredSourceNames(type, video.id)
        var debridPreparationLaunched = false
        var switchedToEpisodeStream = false
        val prioritySources = playerSettings?.priorityStreamSources?.toSet() ?: emptySet()

        // The episode list and the fallback picker search every source. Plugin-only
        // continuation stays on automatic next-episode playback and prefetch.
        updateEpisodeSourceChipsForFetchStart(
            type,
            video.id,
            installedAddons
        )

        streamRepository.getStreamsFromAllAddons(
            type = type,
            videoId = video.id,
            season = video.season,
            episode = video.episode,
            forceRefresh = forceRefresh,
            priorityBingeGroup = currentStreamBingeGroup,
            contentId = contentId
        ).collect { result ->
            when (result) {
                is NetworkResult.Success -> {
                    val addonStreams = StreamAutoPlaySelector.orderAddonStreams(result.data, sourceOrder, preferredServerNames)
                    val allStreams = addonStreams.flattenInSearchOrder()
                    val availableAddons = addonStreams.map { it.addonName }
                    val currentFilter = _uiState.value.episodeSelectedAddonFilter?.takeIf { it in availableAddons }
                    val filteredStreams = withCurrentStreamIncluded(allStreams, allStreams.filterByAddon(currentFilter))
                    _uiState.update {
                        it.copy(
                            isLoadingEpisodeStreams = false,
                            episodeAllStreams = allStreams,
                            episodeFilteredStreams = filteredStreams,
                            episodeSelectedAddonFilter = currentFilter,
                            episodeAvailableAddons = availableAddons,
                            episodeSourceChips = mergeSourceChipStatuses(
                                existing = it.episodeSourceChips,
                                succeededNames = addonStreams.map { group -> group.addonName }
                            ),
                            episodeStreamsError = null
                        )
                    }
                    launchEpisodeDebridPreparationIfNeeded(
                        launched = debridPreparationLaunched,
                        streams = allStreams,
                        season = video.season,
                        episode = video.episode,
                        installedAddonNames = installedAddonNames,
                    ) { debridPreparationLaunched = true }
                    scheduleEpisodeBadgeApplication()
                    // Act on partial results (AniLife-style): as soon as the
                    // current server's streams for this episode arrive, switch
                    // to them instead of waiting for the slowest source.
                    if (!switchedToEpisodeStream) {
                        val earlyStream = when {
                            preferredAddonName != null ->
                                selectPreferredServerStream(allStreams, preferredAddonName, rawPlayerSettings)
                            autoPlaySettings != null && (
                                prioritySources.isEmpty() ||
                                    addonStreams.any { it.addonName in prioritySources }
                                ) ->
                                selectEpisodeAutoPlayStream(video, autoPlaySettings, allStreams)
                            else -> null
                        }
                        if (earlyStream != null) {
                            switchedToEpisodeStream = true
                            switchToEpisodeStream(
                                stream = earlyStream,
                                forcedTargetVideo = video,
                                isAutoPlay = true,
                                autoSelection = SourceFallbackHandoff.TriedSources.None
                            )
                            episodeStreamsJob?.cancel()
                        }
                    }
                }

                is NetworkResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoadingEpisodeStreams = false,
                            episodeStreamsError = result.message
                        )
                    }
                }

                NetworkResult.Loading -> {
                    _uiState.update { it.copy(isLoadingEpisodeStreams = true) }
                }
            }
        }
        if (!switchedToEpisodeStream) {
        markRemainingEpisodeSourceChipsAsError()
        val preferredStream = preferredAddonName?.let {
            selectPreferredServerStream(_uiState.value.episodeAllStreams, it, rawPlayerSettings)
        }
        if (preferredStream != null) {
            switchToEpisodeStream(
                stream = preferredStream,
                forcedTargetVideo = video,
                isAutoPlay = true,
                autoSelection = SourceFallbackHandoff.TriedSources.None
            )
        } else if (autoPlaySettings != null) {
            val selectedStream = selectEpisodeAutoPlayStream(
                video = video,
                settings = autoPlaySettings,
                streams = _uiState.value.episodeAllStreams
            )
            if (selectedStream != null) {
                switchToEpisodeStream(
                    stream = selectedStream,
                    forcedTargetVideo = video,
                    isAutoPlay = true,
                    autoSelection = SourceFallbackHandoff.TriedSources.None
                )
            } else {
                _uiState.update {
                    it.finishEpisodeAutoPlaySearch(showStreamPicker = true).copy(
                        showEpisodeStreams = true,
                        isLoadingEpisodeStreams = false
                    )
                }
            }
        } else if (preferredAddonName != null) {
            // The current server has no stream for this episode: fall back to
            // the picker so the user can choose another source.
            _uiState.update {
                it.finishEpisodeAutoPlaySearch(showStreamPicker = true).copy(
                    showEpisodeStreams = true,
                    showEpisodesPanel = true,
                    isLoadingEpisodeStreams = false
                )
            }
        }
        }
    }
}

private suspend fun PlayerRuntimeController.selectEpisodeAutoPlayStream(
    video: Video,
    settings: PlayerSettings,
    streams: List<Stream>
): Stream? {
    // In-player episode autoplay (series page / episodes panel): replay
    // the exact source last used for this episode when it is still listed.
    val rememberedEpisodeStream = contentId?.takeIf { it.isNotBlank() }?.let { cid ->
        runCatching { lastPlayedStreamStore.load(cid, video.id) }.getOrNull()
    }
    StreamAutoPlaySelector.selectRememberedStream(
        streams,
        rememberedEpisodeStream,
        settings.streamAutoPlayMaxQuality,
        settings.streamAutoPlayMaxSizeMb,
        contentLanguage
    )?.let { return it }
    val installedAddonNames = streamAddonsFor(video.id).map { it.displayName }.toSet()
    return StreamAutoPlaySelector.selectAutoPlayStream(
        streams = streams,
        mode = settings.streamAutoPlayMode,
        regexPattern = settings.streamAutoPlayRegex,
        source = settings.streamAutoPlaySource,
        installedAddonNames = installedAddonNames,
        selectedAddons = settings.streamAutoPlaySelectedAddons,
        selectedPlugins = settings.streamAutoPlaySelectedPlugins,
        maxQuality = settings.streamAutoPlayMaxQuality,
        maxSizeMb = settings.streamAutoPlayMaxSizeMb,
        originalAudioLanguage = contentLanguage,
        preferDirectOverTorrentOnly = true
    )
}

private fun PlayerRuntimeController.launchEpisodeDebridPreparationIfNeeded(
    launched: Boolean,
    streams: List<Stream>,
    season: Int?,
    episode: Int?,
    installedAddonNames: Set<String>,
    markLaunched: () -> Unit
) {
    if (launched || streams.none { it.isReadyForDebridPreparation() }) {
        return
    }
    markLaunched()
    // Off the main thread, like the stream screen: each prepared link rewrites the stream list.
    scope.launch(kotlinx.coroutines.Dispatchers.Default) {
        val playerSettings = playerSettingsDataStore.playerSettings.first()
        directDebridStreamPreparer.prepare(
            streams = streams,
            season = season,
            episode = episode,
            playerSettings = playerSettings,
            installedAddonNames = installedAddonNames
        ) { original, prepared ->
            replacePreparedEpisodeStream(original, prepared)
        }
    }
}

private fun PlayerRuntimeController.replacePreparedEpisodeStream(
    original: Stream,
    prepared: Stream
) {
    _uiState.update { state ->
        val updatedStreams = replacePreparedFlatStreams(
            streams = state.episodeAllStreams,
            original = original,
            prepared = prepared
        )
        if (updatedStreams == state.episodeAllStreams) {
            state
        } else {
            val selectedAddon = state.episodeSelectedAddonFilter
            state.copy(
                episodeAllStreams = updatedStreams,
                episodeFilteredStreams = withCurrentStreamIncluded(updatedStreams, updatedStreams.filterByAddon(selectedAddon))
            )
        }
    }
}

private fun PlayerRuntimeController.replacePreparedFlatStreams(
    streams: List<Stream>,
    original: Stream,
    prepared: Stream
): List<Stream> {
    if (streams.isEmpty()) return streams
    return directDebridStreamPreparer.replacePreparedStream(
        groups = listOf(
            AddonStreams(
                addonName = "",
                addonLogo = null,
                streams = streams
            )
        ),
        original = original,
        prepared = prepared
    ).firstOrNull()?.streams ?: streams
}

internal fun List<Stream>.filterByAddon(addonName: String?): List<Stream> =
    if (addonName == null) {
        this
    } else {
        filter { it.addonGroupName == addonName }
    }

/**
 * Display lists must never hide the stream playing right now: addon
 * filters (and formerly the autoplay caps) trimmed it out, leaving the
 * panel showing an "incorrect" current stream. Prepend it when the
 * active filter excluded it.
 */
/**
     * Sources-panel list view of the autoplay quality/size caps (same
     * hard filter the stream screen applies): streams over the user's
     * Maximum size / quality are not shown as playable sources. The
     * currently playing stream is still prepended by
     * [withCurrentStreamIncluded] so it stays identifiable.
     */
private fun PlayerRuntimeController.filterWithinAutoPlayCaps(streams: List<Stream>): List<Stream> {
    val settings = currentPlayerSettingsForReport
    return streams
        .filterOutBelowQualitySizeFloors(isEpisode = contentType in listOf("series", "tv"))
        .filterOutDisallowedAudioLanguages(contentLanguage)
        .filterByStreamConstraints(
        settings.streamAutoPlayMaxQuality,
        settings.streamAutoPlayMaxSizeMb
    )
}

internal fun PlayerRuntimeController.withCurrentStreamIncluded(
    allStreams: List<Stream>,
    filtered: List<Stream>
): List<Stream> {
    if (filtered.size >= allStreams.size) return filtered
    val state = _uiState.value
    val currentIndex = findCurrentStreamIndex(
        streams = allStreams,
        currentStreamInfoHash = state.currentStreamInfoHash,
        currentStreamFileIdx = state.currentStreamFileIdx,
        currentStreamAddonName = state.currentStreamAddonName,
        currentStreamUrl = state.currentStreamUrl,
        currentStreamName = state.currentStreamName,
        currentStreamDescription = state.currentStreamDescription,
        currentFilename = null
    )
    if (currentIndex < 0) return filtered
    val current = allStreams[currentIndex]
    if (current in filtered) return filtered
    return listOf(current) + filtered
}

internal fun PlayerRuntimeController.reloadEpisodeStreams() {
    val state = _uiState.value
    val targetVideoId = state.episodeStreamsForVideoId
    val targetVideo = sequenceOf(
        state.episodes.firstOrNull { it.id == targetVideoId },
        state.episodesAll.firstOrNull { it.id == targetVideoId },
        state.episodes.firstOrNull {
            it.season == state.episodeStreamsSeason && it.episode == state.episodeStreamsEpisode
        },
        state.episodesAll.firstOrNull {
            it.season == state.episodeStreamsSeason && it.episode == state.episodeStreamsEpisode
        }
    ).firstOrNull { it != null }

    if (targetVideo != null) {
        loadStreamsForEpisode(video = targetVideo, forceRefresh = true)
    }
}

/**
 * @param autoSelection non-null when auto source selection picked [stream]: the sources it tried
 * before it, so the fallback to the next matching source goes on from them.
 */
internal fun PlayerRuntimeController.switchToEpisodeStream(
    stream: Stream,
    forcedTargetVideo: Video? = null,
    isAutoPlay: Boolean = false,
    continuingSelection: Boolean = false,
    fallbackStreams: List<Stream>? = null,
    autoSelection: SourceFallbackHandoff.TriedSources? = null
) {
    if (!continuingSelection) {
        beginStreamFallbackSession(stream, fallbackStreams ?: _uiState.value.episodeFilteredStreams.ifEmpty { _uiState.value.episodeAllStreams })
    }
    if (resolveUsenetForSwitch(stream, fromEpisodePanel = true, forcedTargetVideo, isAutoPlay)) return
    if (openExternalStreamInBrowser(stream = stream, fromEpisodePanel = true)) {
        return
    }

    if (stream.serverTarget != null && stream.getStreamUrl().isNullOrBlank()) {
        debridResolveJob?.cancel()
        _uiState.update { it.copy(isLoadingEpisodeStreams = true, episodeStreamsError = null) }
        debridResolveJob = scope.launch {
            val prepared = prepareServerStream(stream)
            debridResolveJob = null
            if (prepared != null) {
                switchToEpisodeStream(prepared, forcedTargetVideo, isAutoPlay, autoSelection = autoSelection)
            } else {
                _uiState.update {
                    it.finishEpisodeAutoPlaySearch(showStreamPicker = true).copy(isLoadingEpisodeStreams = false)
                }
            }
        }
        return
    }

    if (stream.youTubeIdToResolve() != null) {
        debridResolveJob?.cancel()
        _uiState.update { it.copy(isLoadingEpisodeStreams = true, episodeStreamsError = null) }
        debridResolveJob = scope.launch {
            val resolved = resolveYouTubeStream(stream)
            debridResolveJob = null
            if (resolved != null) {
                switchToEpisodeStream(resolved, forcedTargetVideo, isAutoPlay, autoSelection = autoSelection)
            } else {
                _uiState.update {
                    it.finishEpisodeAutoPlaySearch(showStreamPicker = true).copy(
                        isLoadingEpisodeStreams = false,
                        episodeStreamsError = context.getString(com.nuvio.tv.R.string.youtube_resolution_failed)
                    )
                }
            }
        }
        return
    }

    if (stream.isTorrent()) {
        val resolveSeason = forcedTargetVideo?.season ?: _uiState.value.episodeStreamsSeason ?: currentSeason
        val resolveEpisode = forcedTargetVideo?.episode ?: _uiState.value.episodeStreamsEpisode ?: currentEpisode
        debridResolveJob?.cancel()
        _uiState.update { it.copy(isLoadingEpisodeStreams = true, episodeStreamsError = null) }
        debridResolveJob = scope.launch {
            val resolved = resolveDirectDebridStreamIfNeeded(stream, resolveSeason, resolveEpisode)
            debridResolveJob = null
            if (resolved != null && !resolved.getStreamUrl().isNullOrBlank()) {
                switchToEpisodeStream(resolved, forcedTargetVideo, isAutoPlay, continuingSelection = true, autoSelection = autoSelection)
            } else if (resolved != null) {
                switchToTorrentEpisodeStream(resolved, forcedTargetVideo, isAutoPlay)
            } else {
                _uiState.update {
                    it.finishEpisodeAutoPlaySearch(showStreamPicker = true).copy(
                        isLoadingEpisodeStreams = false,
                        episodeStreamsError = context.getString(com.nuvio.tv.R.string.player_stream_error_invalid_url)
                    )
                }
            }
        }
        return
    }

    val url = stream.getStreamUrl()
    if (url.isNullOrBlank()) {
        if (stream.isDirectDebrid()) {
            val resolveSeason = forcedTargetVideo?.season ?: _uiState.value.episodeStreamsSeason ?: currentSeason
            val resolveEpisode = forcedTargetVideo?.episode ?: _uiState.value.episodeStreamsEpisode ?: currentEpisode
            debridResolveJob?.cancel()
            _uiState.update { it.copy(isLoadingEpisodeStreams = true, episodeStreamsError = null) }
            debridResolveJob = scope.launch {
                val resolved = resolveDirectDebridStreamIfNeeded(stream, resolveSeason, resolveEpisode)
                if (resolved != null && !resolved.getStreamUrl().isNullOrBlank()) {
                    debridResolveJob = null
                    switchToEpisodeStream(resolved, forcedTargetVideo, isAutoPlay, continuingSelection = true, autoSelection = autoSelection)
                } else {
                    debridResolveJob = null
                    _uiState.update {
                        it.finishEpisodeAutoPlaySearch(showStreamPicker = true).copy(
                            isLoadingEpisodeStreams = false,
                            episodeStreamsError = context.getString(com.nuvio.tv.R.string.player_stream_error_invalid_url)
                        )
                    }
                }
            }
            return
        }
        _uiState.update {
            it.finishEpisodeAutoPlaySearch(showStreamPicker = true).copy(
                episodeStreamsError = context.getString(com.nuvio.tv.R.string.player_stream_error_invalid_url)
            )
        }
        return
    }

    consecutiveAutoPlayCount = nextConsecutiveAutoPlayCount(
        currentCount = consecutiveAutoPlayCount,
        isAutoPlay = isAutoPlay,
    )

    com.nuvio.tv.core.usenet.UsenetSidecar.peek()?.releaseIfDifferent(url)
    // Stop any active torrent before switching to HTTP stream
    stopTorrentStream()

    nextEpisodeAutoPlayJob?.cancel()
    nextEpisodeAutoPlayJob = null
    stillWatchingPromptJob?.cancel()
    stillWatchingPromptJob = null

    flushPlaybackSnapshotForSwitchOrExit()

    // Pause current playback immediately so the old stream doesn't continue
    // playing audio/video in the background while the new episode is being prepared.
    _exoPlayer?.stop()
    cancelAfrPreflight()

    val newHeaders = PlayerMediaSourceFactory.sanitizeHeaders(
        stream.behaviorHints?.proxyHeaders?.request
    )
    val targetVideo = forcedTargetVideo
        ?: _uiState.value.episodes.firstOrNull { it.id == _uiState.value.episodeStreamsForVideoId }

    currentStreamBingeGroup = stream.behaviorHints?.bingeGroup
    currentVideoHash = stream.behaviorHints?.videoHash
    currentVideoSize = stream.behaviorHints?.videoSize
    pendingAddonSubtitleLanguage = null
    pendingAddonSubtitleTrackId = null
    pendingAudioSelectionAfterSubtitleRefresh = null
    attachedAddonSubtitleKeys = emptySet()

    applySelectedStreamState(
        stream = stream,
        url = url,
        headers = newHeaders
    )
    val playbackUrl = currentStreamUrl
    val playbackHeaders = currentHeaders
    restartSourceFallback(playbackUrl, autoSelection)
    val targetVideoId = targetVideo?.id ?: _uiState.value.episodeStreamsForVideoId ?: currentVideoId
    // Do not persist an episode switch under the outgoing episode's reuse key.
    if (targetVideoId == currentVideoId) {
        persistSelectedStreamForReuse(stream = stream, url = playbackUrl, headers = playbackHeaders)
    }
    persistedTrackPreference = null
    subtitleDisabledByPersistedPreference = false
    subtitleAddonRestoredByPersistedPreference = false
    pendingRestoredAddonSubtitle = null
    hasRetriedCurrentStreamAfter416 = false
    resetErrorRetryState()
    currentVideoId = targetVideoId
    currentSeason = targetVideo?.season ?: _uiState.value.episodeStreamsSeason ?: currentSeason
    currentEpisode = targetVideo?.episode ?: _uiState.value.episodeStreamsEpisode ?: currentEpisode
    currentEpisodeTitle = targetVideo?.title ?: _uiState.value.episodeStreamsTitle ?: currentEpisodeTitle
    persistStreamRouteState(stream, isTorrent = false)
    // Until the new file loads, MPV keeps reporting the old one, which is often at its end.
    hasRenderedFirstFrame = false
    mpvView?.markMediaRequested(playbackUrl)
    endDetectionArmed = false
    mpvEofSeenClear = false
    exoEndOverrunHandled = false
    currentTraktEpisodeMapping = null
    currentTraktEpisodeMappingKey = null
    lastSavedPosition = 0L
    resetPlaybackTimeline()

    _uiState.update {
        it.clearFrameRateDetection().copy(
            isBuffering = true,
            error = null,
            currentSeason = currentSeason,
            currentEpisode = currentEpisode,
            currentVideoId = currentVideoId,
            currentEpisodeTitle = currentEpisodeTitle,
            currentStreamName = stream.name ?: stream.addonName,
            currentStreamUrl = playbackUrl,
            currentStreamInfoHash = stream.infoHash ?: stream.clientResolve?.infoHash,
            currentStreamFileIdx = stream.clientResolve?.fileIdx,
            currentStreamAddonName = stream.addonName,
            currentStreamDescription = stream.description,
            audioTracks = emptyList(),
            subtitleTracks = emptyList(),
            selectedAudioTrackIndex = -1,
            selectedSubtitleTrackIndex = -1,
            chapters = emptyList(),
            showChaptersPanel = false,
            showEpisodesPanel = false,
            showEpisodeStreams = false,
            isLoadingEpisodeStreams = false,
            episodeStreamsError = null,
            isTorrentStream = false,

            parentalWarnings = emptyList(),
            showParentalGuide = false,
            parentalGuideHasShown = false,

            activeSkipInterval = null,
            skipIntervalDismissed = false,
            postPlayMode = null,
            postPlayDismissedForCurrentEpisode = true,
            playbackEnded = false,
            isNextEpisodeMetadataResolved = false,
        )
    }
    if (!isAutoPlay) showStreamSourceIndicator(stream)
    recomputeNextEpisode(resetVisibility = true)

    updateEpisodeDescription()

    playbackStartedForParentalGuide = false
    skipIntervals = emptyList()
    apiSkipIntervals = emptyList()
    clearChapterSkipState()
    skipIntroFetchedKey = null
    lastActiveSkipType = null
    autoSkippedIntervalKeys.clear()

    fetchParentalGuide(contentId, contentType, currentSeason, currentEpisode)
    fetchSkipIntervals(contentId, currentSeason, currentEpisode)

    queuePlaybackRawEventLine(
        "LINK_SELECTED: source=in_player_source host=${playbackUrl.safeStreamTraceHost()} " +
            "streamName=${stream.name} addon=${stream.addonName} " +
            "contentId=${contentId ?: "n/a"} videoId=${currentVideoId ?: "n/a"} " +
            "S${currentSeason ?: "-"}E${currentEpisode ?: "-"} torrent=false"
    )
    preparePlaybackBeforeStart(
        url = playbackUrl,
        headers = playbackHeaders,
        loadSavedProgress = true
    )
    recordDistinctPluginPlay(
        bingeGroup = stream.behaviorHints?.bingeGroup,
        playbackIdentity = stream.getEffectiveInfoHash() ?: playbackUrl
    )
}

private fun String.safeStreamTraceHost(): String {
    return runCatching {
        Uri.parse(this).host ?: substringBefore("://").takeIf { it.isNotBlank() } ?: "unknown"
    }.getOrDefault("unknown")
}

/**
 * Shared episode stream setup used by both torrent and HTTP episode switching.
 */
private fun PlayerRuntimeController.switchToEpisodeStreamCommon(
    stream: Stream,
    forcedTargetVideo: Video? = null,
    showSourceIndicator: Boolean
) {
    episodeStreamsScope?.cancel()
    episodeStreamsScope = null
    episodeStreamsJob = null
    nextEpisodeAutoPlayJob?.cancel()
    nextEpisodeAutoPlayJob = null
    stillWatchingPromptJob?.cancel()
    stillWatchingPromptJob = null
    streamRepository.setLocalPluginSearchPaused(true)
    val alreadyFlushedAtCut = flushedAtCutUrl != null && flushedAtCutUrl == currentStreamUrl
    flushedAtCutUrl = null
    cutRestoreUrl = null
    cutRestoreVideoId = null
    cutRestoreSeason = null
    cutRestoreEpisode = null
    cutRestoreEpisodeTitle = null
    if (!alreadyFlushedAtCut) {
        flushPlaybackSnapshotForSwitchOrExit()
    }

    val targetVideo = forcedTargetVideo
        ?: _uiState.value.episodes.firstOrNull { it.id == _uiState.value.episodeStreamsForVideoId }

    resetLoadingOverlayForNewStream()
    releasePlayer(flushPlaybackState = false)

    applyStreamMetadata(stream)
    currentFilename = com.nuvio.tv.core.player.FilenameEpisodeMatcher.streamFilename(stream)

    persistedTrackPreference = null
    subtitleDisabledByPersistedPreference = false
    subtitleAddonRestoredByPersistedPreference = false
    pendingRestoredAddonSubtitle = null
    // Reset stream-state error flags for the new stream.
    hasRetriedCurrentStreamAfter416 = false
    hasRetriedCurrentStreamAfterUnexpectedNpe = false
    hasRetriedCurrentStreamAfterMediaPeriodHolderCrash = false

    currentVideoId = targetVideo?.id ?: _uiState.value.episodeStreamsForVideoId ?: currentVideoId
    currentSeason = targetVideo?.season ?: _uiState.value.episodeStreamsSeason ?: currentSeason
    currentEpisode = targetVideo?.episode ?: _uiState.value.episodeStreamsEpisode ?: currentEpisode
    currentEpisodeTitle = targetVideo?.title ?: _uiState.value.episodeStreamsTitle ?: currentEpisodeTitle
    refreshScrobbleItem()

    rememberStreamObject(stream)

    lastSavedPosition = 0L
    _exoPlayer?.stop()
    resetLoadingOverlayForNewStream()

    _uiState.update {
        it.clearFrameRateDetection().copy(
            isBuffering = true,
            error = null,
            currentSeason = currentSeason,
            currentEpisode = currentEpisode,
            currentEpisodeTitle = currentEpisodeTitle,
            currentStreamName = stream.name ?: stream.addonName,
            currentStreamUrl = "",
            currentStreamInfoHash = stream.infoHash ?: stream.clientResolve?.infoHash,
            currentStreamFileIdx = stream.clientResolve?.fileIdx,
            currentStreamAddonName = stream.addonName,
            currentStreamDescription = stream.description,
            audioTracks = emptyList(),
            subtitleTracks = emptyList(),
            selectedAudioTrackIndex = -1,
            selectedSubtitleTrackIndex = -1,
            chapters = emptyList(),
            showChaptersPanel = false,
            showEpisodesPanel = false,
            showEpisodeStreams = false,
            isLoadingEpisodeStreams = false,
            episodeStreamsError = null,
            isTorrentStream = true,

            parentalWarnings = emptyList(),
            showParentalGuide = false,
            parentalGuideHasShown = false,

            activeSkipInterval = null,
            skipIntervalDismissed = false,
            postPlayMode = null,
            postPlayDismissedForCurrentEpisode = true,
            playbackEnded = false,
            isNextEpisodeMetadataResolved = false,
        )
    }
    if (showSourceIndicator) showStreamSourceIndicator(stream)
    recomputeNextEpisode(resetVisibility = true)
    updateEpisodeDescription()
    refreshSubtitlesForCurrentEpisode()

    playbackStartedForParentalGuide = false
    skipIntervals = emptyList()
    apiSkipIntervals = emptyList()
    clearChapterSkipState()
    skipIntroFetchedKey = null
    lastActiveSkipType = null
    autoSkippedIntervalKeys.clear()

    fetchParentalGuide(contentId, contentType, currentSeason, currentEpisode)
    fetchSkipIntervals(contentId, currentSeason, currentEpisode)
}

internal fun PlayerRuntimeController.showEpisodeStreamPicker(video: Video, forceRefresh: Boolean = true) {
    _uiState.update {
        it.copy(
            showEpisodesPanel = true,
            showEpisodeStreams = true,
            showSourcesPanel = false,
            showControls = true,
            showAudioOverlay = false,
            showSubtitleOverlay = false,
            showSubtitleStylePanel = false,
            showSubtitleTimingDialog = false,
            showSpeedDialog = false,
            showMoreDialog = false,
            episodesSelectedSeason = video.season ?: it.episodesSelectedSeason
        )
    }
    loadEpisodesIfNeeded()
    loadStreamsForEpisode(video = video, forceRefresh = forceRefresh)
}

internal suspend fun PlayerRuntimeController.resolveYouTubeStream(stream: Stream): Stream? {
    recordLoadingDiagnosticEvent(
        phase = "resolving_youtube",
        message = context.getString(com.nuvio.tv.R.string.youtube_resolving_stream),
        detail = stream.addonName
    )
    val resolved = youTubeStreamResolver.resolve(stream)
    recordLoadingDiagnosticEvent(
        phase = if (resolved != null) "resolving_youtube_done" else "resolving_youtube_failed",
        message = context.getString(com.nuvio.tv.R.string.youtube_resolving_stream),
        detail = stream.addonName
    )
    return resolved
}

internal suspend fun PlayerRuntimeController.resolveDirectDebridStreamIfNeeded(
    stream: Stream,
    season: Int?,
    episode: Int?
): Stream? {
    recordLoadingDiagnosticEvent(
        phase = "resolving_debrid",
        message = context.getString(com.nuvio.tv.R.string.player_loading_preparing),
        detail = stream.addonName
    )
    return when (val result = directDebridResolver.resolveToPlayableStream(stream, season, episode)) {
        is DirectDebridPlayableResult.Success -> {
            recordLoadingDiagnosticEvent(
                phase = "resolving_debrid_done",
                message = context.getString(com.nuvio.tv.R.string.player_loading_preparing),
                detail = stream.addonName
            )
            result.stream
        }
        DirectDebridPlayableResult.MissingApiKey,
        DirectDebridPlayableResult.NotCached,
        DirectDebridPlayableResult.Stale,
        DirectDebridPlayableResult.Error -> {
            recordLoadingDiagnosticEvent(
                phase = "resolving_debrid_failed",
                message = context.getString(com.nuvio.tv.R.string.player_loading_preparing),
                detail = result.javaClass.simpleName
            )
            null
        }
    }
}

/**
 * Starts fetching addon streams for the next episode in the background.
 * Results are stored in [StreamSearchSessionCache] so that the subsequent
 * [playNextEpisode] call hits the cache and plays instantly.
 */
internal fun PlayerRuntimeController.preloadNextEpisodeSources() {
    if (nextEpisodePreloadTriggered) return
    val nextVideo = nextEpisodeVideo ?: return
    val type = contentType ?: return
    val nextInfo = _uiState.value.nextEpisode ?: return
    if (!nextInfo.hasAired) return

    nextEpisodePreloadTriggered = true
    nextEpisodePreloadJob?.cancel()
    nextEpisodePreloadJob = scope.launch {
        Log.d(PlayerRuntimeController.TAG, "Preloading sources for next episode: S${nextVideo.season}E${nextVideo.episode}")
        // The plugin-only modes continue a plugin series. After an addon stream they would
        // narrow the search and keep it from being reused by the episode picker.
        val continuingPlugin = scraperIdFromPluginBingeGroup(currentStreamBingeGroup) != null
        // Test build: also warm the next episode's top torrent
        // metadata while this episode finishes (bounded: 2 successes,
        // 4 attempts, HD-preferred, most-seeded first -- the same
        // candidates the detail page would warm for that episode), so
        // an episode switch onto a Torrentio pick starts in seconds
        // like the first episode did instead of paying a cold metadata
        // fetch at the switch. Only +1 episode of lookahead: warming
        // a whole series (One Piece-scale) would burn addon calls and
        // engine storage for episodes that may never play. The search
        // itself stays cached by StreamSearchSessionCache either way,
        // and prefetchMetadata steps aside if playback holds the
        // engine lock, so this can never stall the current episode.
        val maxNextWarmedSuccesses = 2
        val maxNextWarmedAttempts = 4
        val attemptedNextHashes = mutableSetOf<String>()
        var warmedNextSuccesses = 0
        streamRepository.getStreamsFromAllAddons(
            type = type,
            videoId = nextVideo.id,
            season = nextVideo.season,
            episode = nextVideo.episode,
            priorityBingeGroup = currentStreamBingeGroup,
            preferredPluginOnly = continuingPlugin,
            continuePluginOnly = continuingPlugin,
            contentId = contentId
        ).collect { result ->
            // Results are cached by StreamSearchSessionCache; the
            // collection here only drives next-episode warming.
            if (warmedNextSuccesses < maxNextWarmedSuccesses &&
                attemptedNextHashes.size < maxNextWarmedAttempts &&
                result is NetworkResult.Success
            ) {
                val arrivedStreams = result.data.flatMap { it.streams }
                val torrentCandidates = arrivedStreams
                    .filter { it.isTorrent() && it.getEffectiveInfoHash() != null }
                val warmCandidates = torrentCandidates
                    .filter { !StreamAutoPlaySelector.isBelowHd(it) }
                    .ifEmpty { torrentCandidates }
                    .distinctBy { it.getEffectiveInfoHash()?.lowercase() }
                    .filter {
                        it.getEffectiveInfoHash()?.lowercase() !in attemptedNextHashes
                    }
                    .sortedByDescending { StreamAutoPlaySelector.torrentSeedCount(it) }
                for (candidate in warmCandidates) {
                    if (warmedNextSuccesses >= maxNextWarmedSuccesses ||
                        attemptedNextHashes.size >= maxNextWarmedAttempts
                    ) break
                    val infoHash = candidate.getEffectiveInfoHash() ?: continue
                    attemptedNextHashes += infoHash.lowercase()
                    val trackers = candidate.sources
                        ?.filter { it.startsWith("tracker:") }
                        ?.map { it.removePrefix("tracker:") }
                        ?: emptyList()
                    val warmed = torrentService.prefetchMetadata(
                        infoHash,
                        trackers,
                        titleKeys = listOf(contentId, nextVideo.id)
                    )
                    if (warmed) warmedNextSuccesses++
                }
            }
        }
        prefetchNextEpisodeSelectionBytes()
    }
}

/**
 * Picks the likely next-episode stream from the cached search results
 * (same release/server first, then the normal binge/regex selection)
 * and byte-prefetches its opening ~300 seconds into the VOD disk cache
 * while the current episode finishes, so the switch starts instantly.
 * The selection at episode end re-runs the same logic over the same
 * cached lists. Best-effort: only direct http(s) addon streams (no
 * torrent, server-session or external links), only with the cache on.
 */
private suspend fun PlayerRuntimeController.prefetchNextEpisodeSelectionBytes() {
    val nextVideo = nextEpisodeVideo ?: return
    val type = contentType ?: return
    val prefetchSettings = if (hasObservedPlayerSettings) {
        currentPlayerSettingsForReport
    } else {
        playerSettingsDataStore.playerSettings.first()
    }
    val installedAddons = streamAddonsFor(nextVideo.id)
    val cached = streamRepository.getCachedStreamsFromAllAddons(
        type = type,
        videoId = nextVideo.id,
        season = nextVideo.season,
        episode = nextVideo.episode
    ) ?: return
    if (cached.isEmpty()) return
    val orderedStreams = StreamAutoPlaySelector.orderAddonStreams(
        cached.withoutAddonsWhenContinuingPlugin(currentStreamBingeGroup),
        streamSourceOrder(installedAddons),
        serverStreams.preferredSourceNames(type, nextVideo.id)
    )
    val allStreams = orderedStreams.flattenInSearchOrder()
    // Prefetch the stream that will actually play: remembered source first.
    val rememberedNextStream = contentId?.takeIf { it.isNotBlank() }?.let { cid ->
        runCatching { lastPlayedStreamStore.load(cid, nextVideo.id) }.getOrNull()
    }
    val selected = StreamAutoPlaySelector.selectRememberedStream(
        allStreams,
        rememberedNextStream,
        prefetchSettings.streamAutoPlayMaxQuality,
        prefetchSettings.streamAutoPlayMaxSizeMb,
        contentLanguage
    )
        ?: StreamAutoPlaySelector.selectSameReleaseForNextEpisode(
        streams = allStreams,
        currentFilename = currentFilename,
        preferredAddonName = currentAddonName,
        audioLanguages = prefetchSettings.streamAutoPlayRankedAudioLanguages, originalAudioLanguage = contentLanguage,
        maxQuality = prefetchSettings.streamAutoPlayMaxQuality,
        maxSizeMb = prefetchSettings.streamAutoPlayMaxSizeMb
    ) ?: StreamAutoPlaySelector.selectAutoPlayStream(
        streams = allStreams,
        mode = prefetchSettings.streamAutoPlayMode,
        regexPattern = prefetchSettings.streamAutoPlayRegex,
        source = prefetchSettings.streamAutoPlaySource,
        installedAddonNames = installedAddons.map { it.displayName }.toSet(),
        selectedAddons = prefetchSettings.streamAutoPlaySelectedAddons,
        selectedPlugins = prefetchSettings.streamAutoPlaySelectedPlugins,
        preferredBingeGroup = currentStreamBingeGroup,
        preferBingeGroupInSelection = prefetchSettings.streamAutoPlayPreferBingeGroupForNextEpisode,
        maxQuality = prefetchSettings.streamAutoPlayMaxQuality,
        maxSizeMb = prefetchSettings.streamAutoPlayMaxSizeMb,
        audioLanguages = prefetchSettings.streamAutoPlayRankedAudioLanguages, originalAudioLanguage = contentLanguage
    ,
        preferDirectOverTorrentOnly = true
    )
    val candidate = selected ?: return
    if (candidate.isExternal() || candidate.serverTarget != null) return
    if (candidate.getEffectiveInfoHash() != null) return
    val url = candidate.getStreamUrl() ?: return
    if (!url.startsWith("http", ignoreCase = true)) return
    val durationMs = _playbackTimeline.value.duration.takeIf { it > 0L } ?: return
    val sizeBytes = candidate.behaviorHints?.videoSize?.takeIf { it > 0L }
    val maxBytes = if (sizeBytes != null) {
        (sizeBytes * 300_000L / durationMs).coerceIn(32L * 1024L * 1024L, 512L * 1024L * 1024L)
    } else {
        256L * 1024L * 1024L
    }
    mediaSourceFactory.prefetchStreamBytes(
        url = url,
        headers = candidate.behaviorHints?.proxyHeaders?.request.orEmpty(),
        maxBytes = maxBytes
    )
}

internal fun PlayerRuntimeController.cancelNextEpisodePreload() {
    mediaSourceFactory.cancelStreamPrefetch()
    nextEpisodePreloadJob?.cancel()
    nextEpisodePreloadJob = null
    nextEpisodePreloadTriggered = false
}

internal fun PlayerRuntimeController.playNextEpisode(userInitiated: Boolean = false) {
    if (isPartyControlLocked) {
        if (userInitiated) partyBlocksControl()
        return
    }
    val nextVideo = nextEpisodeVideo ?: return
    val type = contentType ?: return
    nextEpisodePreloadTriggered = false

    val state = _uiState.value
    val nextInfo = state.nextEpisode ?: return
    if (!nextInfo.hasAired) {
        return
    }
    val activeAutoPlay = state.postPlayMode as? PostPlayMode.AutoPlay
    if (activeAutoPlay != null &&
        (activeAutoPlay.searching || activeAutoPlay.countdownSec != null)
    ) {
        return
    }

    beginInstantEpisodeSwitch(nextVideo)

    if (type.equals("cloud", ignoreCase = true)) {
        playNextCloudLibraryFile(nextVideo = nextVideo, userInitiated = userInitiated)
        return
    }

    val episodeForMode = state.nextEpisode ?: nextInfo
    _uiState.update {
        it.copy(
            postPlayMode = PostPlayMode.AutoPlay(
                nextEpisode = episodeForMode,
                searching = true,
            ),
            playbackEnded = false,
        )
    }

    nextEpisodeAutoPlayJob?.cancel()
    nextEpisodeAutoPlayJob = scope.launch {
        try {
            streamRepository.setLocalPluginSearchPaused(false)
            val playerSettings = if (hasObservedPlayerSettings) {
                currentPlayerSettingsForReport
            } else {
                playerSettingsDataStore.playerSettings.first()
            }
            val shouldAutoSelectInManualMode =
                playerSettings.streamAutoPlayMode == StreamAutoPlayMode.MANUAL &&
                    (
                        playerSettings.streamAutoPlayNextEpisodeEnabled ||
                            playerSettings.streamAutoPlayPreferBingeGroupForNextEpisode
                        )
            val bingeGroupOnlyManualMode =
                shouldAutoSelectInManualMode &&
                    (!playerSettings.streamAutoPlayNextEpisodeEnabled ||
                        !playerSettings.streamAutoPlayNextEpisodeFallbackEnabled) &&
                    playerSettings.streamAutoPlayPreferBingeGroupForNextEpisode
            if (playerSettings.streamAutoPlayMode == StreamAutoPlayMode.MANUAL && !shouldAutoSelectInManualMode) {
                _uiState.update {
                    it.copy(
                        postPlayMode = null,
                        postPlayDismissedForCurrentEpisode = true,
                    )
                }
                showEpisodeStreamPicker(video = nextVideo, forceRefresh = true)
                return@launch
            }

            val installedAddons = streamAddonsFor(nextVideo.id)
            // The exact source last used for THIS episode wins over every
            // heuristic below, so replaying/next-playing an episode stays
            // on the server the user chose instead of a fresh regex pick.
            val rememberedNextStream = contentId?.takeIf { it.isNotBlank() }?.let { cid ->
                runCatching { lastPlayedStreamStore.load(cid, nextVideo.id) }.getOrNull()
            }
            val installedAddonOrder = installedAddons.map { it.displayName }
            val sourceOrder = streamSourceOrder(installedAddons)
            val preferredServerNames = serverStreams.preferredSourceNames(type, nextVideo.id)
            val effectiveMode = if (shouldAutoSelectInManualMode) {
                StreamAutoPlayMode.FIRST_STREAM
            } else {
                playerSettings.streamAutoPlayMode
            }
            val effectiveSource = if (shouldAutoSelectInManualMode) {
                StreamAutoPlaySource.ALL_SOURCES
            } else {
                playerSettings.streamAutoPlaySource
            }
            val effectiveSelectedAddons = if (shouldAutoSelectInManualMode) {
                emptySet()
            } else {
                playerSettings.streamAutoPlaySelectedAddons
            }
            val effectiveSelectedPlugins = if (shouldAutoSelectInManualMode) {
                emptySet()
            } else {
                playerSettings.streamAutoPlaySelectedPlugins
            }
            val effectiveRegex = if (shouldAutoSelectInManualMode) {
                ""
            } else {
                playerSettings.streamAutoPlayRegex
            }
            var selectedStream: Stream? = null
            var lastSuccessData: List<AddonStreams>? = null
            var autoSelectTriggered = false
            var timeoutElapsed = false
            var lastError: NetworkResult.Error? = null
            // Completed as soon as a stream is selected or the addon search
            // finishes, so the waiting code below resumes without polling.
            val searchSettled = CompletableDeferred<Unit>()

            fun trySelectStream(data: List<AddonStreams>): Stream? {
                val orderedStreams = StreamAutoPlaySelector.orderAddonStreams(
                    data.withoutAddonsWhenContinuingPlugin(currentStreamBingeGroup),
                    sourceOrder,
                    preferredServerNames
                )
                val allStreams = orderedStreams.flattenInSearchOrder()
                // Remembered exact source for this episode first.
                StreamAutoPlaySelector.selectRememberedStream(
                    streams = allStreams,
                    remembered = rememberedNextStream,
                    maxQuality = playerSettings.streamAutoPlayMaxQuality,
                    maxSizeMb = playerSettings.streamAutoPlayMaxSizeMb,
                    originalCodeRaw = contentLanguage
                )?.let { return it }
                // Same release by filename identity (addons without a stable
                // binge group): keeps the current server and quality/audio
                // preferences without a fresh regex search.
                StreamAutoPlaySelector.selectSameReleaseForNextEpisode(
                    streams = allStreams,
                    currentFilename = currentFilename,
                    preferredAddonName = currentAddonName,
                    audioLanguages = playerSettings.streamAutoPlayRankedAudioLanguages, originalAudioLanguage = contentLanguage,
                    maxQuality = playerSettings.streamAutoPlayMaxQuality,
                    maxSizeMb = playerSettings.streamAutoPlayMaxSizeMb
                )?.let { return it }
                return StreamAutoPlaySelector.selectAutoPlayStream(
                    streams = allStreams,
                    mode = effectiveMode,
                    regexPattern = effectiveRegex,
                    source = effectiveSource,
                    installedAddonNames = installedAddonOrder.toSet(),
                    selectedAddons = effectiveSelectedAddons,
                    selectedPlugins = effectiveSelectedPlugins,
                    preferredBingeGroup = if (playerSettings.streamAutoPlayPreferBingeGroupForNextEpisode) {
                        currentStreamBingeGroup
                    } else {
                        null
                    },
                    preferBingeGroupInSelection = playerSettings.streamAutoPlayPreferBingeGroupForNextEpisode,
                    bingeGroupOnly = bingeGroupOnlyManualMode,
                    maxQuality = playerSettings.streamAutoPlayMaxQuality,
                    maxSizeMb = playerSettings.streamAutoPlayMaxSizeMb,
                    audioLanguages = playerSettings.streamAutoPlayRankedAudioLanguages, originalAudioLanguage = contentLanguage
                ,
                    preferDirectOverTorrentOnly = true
                )
            }

            fun tryBingeGroupOnly(data: List<AddonStreams>): Stream? {
                if (currentStreamBingeGroup == null || !playerSettings.streamAutoPlayPreferBingeGroupForNextEpisode) return null
                val orderedStreams = StreamAutoPlaySelector.orderAddonStreams(
                    data.withoutAddonsWhenContinuingPlugin(currentStreamBingeGroup),
                    sourceOrder,
                    preferredServerNames
                )
                val allStreams = orderedStreams.flattenInSearchOrder()
                // Early: binge group + filename match (most precise)
                val nextFilename = com.nuvio.tv.core.player.FilenameEpisodeMatcher.buildNextFilename(
                    filename = currentFilename.orEmpty(),
                    currentSeason = _uiState.value.currentSeason,
                    currentEpisode = _uiState.value.currentEpisode ?: 0,
                    nextSeason = nextVideo.season,
                    nextEpisode = nextVideo.episode ?: 0
                ) ?: currentFilename?.takeIf { it.isNotBlank() }
                if (nextFilename != null) {
                    val bingeAndFilename = StreamAutoPlaySelector.selectEarlyBingeGroupMatch(
                        allStreams.filter { stream ->
                            !stream.isExternal() &&
                                com.nuvio.tv.core.player.FilenameEpisodeMatcher.matches(
                                    stream.behaviorHints?.filename, nextFilename
                                )
                        },
                        currentStreamBingeGroup.orEmpty(),
                        playerSettings.streamAutoPlayMaxQuality,
                        playerSettings.streamAutoPlayMaxSizeMb,
                        contentLanguage
                    )
                    if (bingeAndFilename != null) return bingeAndFilename
                }
                // Early fallback: binge group alone
                return StreamAutoPlaySelector.selectAutoPlayStream(
                    streams = allStreams,
                    mode = effectiveMode,
                    regexPattern = effectiveRegex,
                    source = effectiveSource,
                    installedAddonNames = installedAddonOrder.toSet(),
                    selectedAddons = effectiveSelectedAddons,
                    selectedPlugins = effectiveSelectedPlugins,
                    preferredBingeGroup = currentStreamBingeGroup,
                    preferBingeGroupInSelection = true,
                    bingeGroupOnly = true,
                    maxQuality = playerSettings.streamAutoPlayMaxQuality,
                    maxSizeMb = playerSettings.streamAutoPlayMaxSizeMb,
                    audioLanguages = playerSettings.streamAutoPlayRankedAudioLanguages, originalAudioLanguage = contentLanguage
                ,
                    preferDirectOverTorrentOnly = true
                )
            }

            fun tryFilenameOnly(data: List<AddonStreams>): Stream? {
                val nextFilename = com.nuvio.tv.core.player.FilenameEpisodeMatcher.buildNextFilename(
                    filename = currentFilename.orEmpty(),
                    currentSeason = _uiState.value.currentSeason,
                    currentEpisode = _uiState.value.currentEpisode ?: 0,
                    nextSeason = nextVideo.season,
                    nextEpisode = nextVideo.episode ?: 0
                ) ?: currentFilename?.takeIf { it.isNotBlank() }
                    ?: return null
                val orderedStreams = StreamAutoPlaySelector.orderAddonStreams(
                    data.withoutAddonsWhenContinuingPlugin(currentStreamBingeGroup),
                    sourceOrder,
                    preferredServerNames
                )
                return orderedStreams.flattenInSearchOrder().firstOrNull { stream ->
                    !stream.isExternal() &&
                        stream.matchesStreamConstraints(
                            playerSettings.streamAutoPlayMaxQuality,
                            playerSettings.streamAutoPlayMaxSizeMb
                        ) &&
                        com.nuvio.tv.core.player.FilenameEpisodeMatcher.matches(
                            stream.behaviorHints?.filename, nextFilename
                        )
                }
            }

            fun trySameRelease(data: List<AddonStreams>): Stream? {
                val orderedStreams = StreamAutoPlaySelector.orderAddonStreams(
                    data.withoutAddonsWhenContinuingPlugin(currentStreamBingeGroup),
                    sourceOrder,
                    preferredServerNames
                )
                return StreamAutoPlaySelector.selectSameReleaseForNextEpisode(
                    streams = orderedStreams.flattenInSearchOrder(),
                    currentFilename = currentFilename,
                    preferredAddonName = currentAddonName,
                    audioLanguages = playerSettings.streamAutoPlayRankedAudioLanguages, originalAudioLanguage = contentLanguage,
                    maxQuality = playerSettings.streamAutoPlayMaxQuality,
                    maxSizeMb = playerSettings.streamAutoPlayMaxSizeMb
                )
            }

            fun recordSelection(candidate: Stream) {
                autoSelectTriggered = true
                selectedStream = candidate
                searchSettled.complete(Unit)
            }

            val timeoutSeconds = playerSettings.streamAutoPlayTimeoutSeconds

            val continuingPlugin = scraperIdFromPluginBingeGroup(currentStreamBingeGroup) != null
            val innerJob = launch {
                streamRepository.getStreamsFromAllAddons(
                    type = type,
                    videoId = nextVideo.id,
                    season = nextVideo.season,
                    episode = nextVideo.episode,
                    priorityBingeGroup = currentStreamBingeGroup,
                    preferredPluginOnly = continuingPlugin,
                    continuePluginOnly = continuingPlugin,
                    contentId = contentId
                ).collect { result ->
                    when (result) {
                        is NetworkResult.Success -> {
                            lastSuccessData = result.data
                            if (!autoSelectTriggered) {
                                val candidate = when {
                                    timeoutElapsed -> trySelectStream(result.data)
                                    playerSettings.streamAutoPlayPreferBingeGroupForNextEpisode ->
                                        tryBingeGroupOnly(result.data) ?: trySameRelease(result.data)
                                    _uiState.value.currentStreamAddonName != null -> {
                                        trySameRelease(result.data) ?: run {
                                            val ordered = StreamAutoPlaySelector.orderAddonStreams(
                                                result.data.withoutAddonsWhenContinuingPlugin(currentStreamBingeGroup),
                                                sourceOrder,
                                                preferredServerNames
                                            )
                                            selectPreferredServerStream(
                                                ordered.flattenInSearchOrder(),
                                                _uiState.value.currentStreamAddonName.orEmpty(),
                                                playerSettings
                                            )
                                        }
                                    }
                                    else -> null
                                }
                                if (candidate != null) recordSelection(candidate)
                            }
                        }
                        is NetworkResult.Error -> lastError = result
                        NetworkResult.Loading -> Unit
                    }
                }
                // Every addon has responded: take whatever matched, then settle so
                // the waiting code below resumes even if nothing was selected.
                if (!autoSelectTriggered) {
                    lastSuccessData?.let { data -> trySelectStream(data)?.let { recordSelection(it) } }
                }
                searchSettled.complete(Unit)
            }

            val timeoutMs = timeoutSeconds * 1_000L
            if (PlayerSettings.isBoundedTimeout(timeoutSeconds)) {
                // Wait for the timeout, resuming as soon as a stream is settled.
                withTimeoutOrNull(timeoutMs) { searchSettled.await() }
                timeoutElapsed = true
                if (!autoSelectTriggered) {
                    // Filename match before full select — same release, any binge group.
                    lastSuccessData?.let { tryFilenameOnly(it)?.let { s -> recordSelection(s) } }
                }
                if (!autoSelectTriggered) {
                    val data = lastSuccessData
                    if (data != null) {
                        trySelectStream(data)?.let { recordSelection(it) }
                    } else {
                        withTimeoutOrNull(timeoutMs) { searchSettled.await() }
                        if (!autoSelectTriggered) {
                            lastSuccessData?.let { tryFilenameOnly(it)?.let { s -> recordSelection(s) } }
                        }
                        if (!autoSelectTriggered) {
                            lastSuccessData?.let { trySelectStream(it)?.let { s -> recordSelection(s) } }
                        }
                    }
                }
                innerJob.cancel()
            } else if (timeoutSeconds == 0) {
                timeoutElapsed = true
                withTimeoutOrNull(NEXT_EPISODE_HARD_TIMEOUT_MS) { searchSettled.await() }
                if (!autoSelectTriggered) {
                    lastSuccessData?.let { tryFilenameOnly(it)?.let { s -> recordSelection(s) } }
                }
                if (!autoSelectTriggered) {
                    lastSuccessData?.let { data -> trySelectStream(data)?.let { recordSelection(it) } }
                }
                innerJob.cancel()
            } else {
                withTimeoutOrNull(NEXT_EPISODE_HARD_TIMEOUT_MS) { searchSettled.await() }
                if (!autoSelectTriggered) {
                    lastSuccessData?.let { tryFilenameOnly(it)?.let { s -> recordSelection(s) } }
                }
                if (!autoSelectTriggered) {
                    lastSuccessData?.let { data -> trySelectStream(data)?.let { recordSelection(it) } }
                }
                innerJob.cancel()
            }

            val resolveRun = selectedStream?.let { selected ->
                resolveNextEpisodeStream(
                    selected = selected,
                    nextVideo = nextVideo,
                    streams = lastSuccessData.orEmpty().flatMap { addon -> addon.streams }
                )
            }
            val streamToPlay = resolveRun?.resolved
            if (streamToPlay != null) {
                val sourceName = (streamToPlay.name?.takeIf { it.isNotBlank() } ?: streamToPlay.addonName).trim()
                for (remaining in 3 downTo 1) {
                    _uiState.update { current ->
                        val episodeForMode = current.nextEpisode ?: nextInfo
                        current.copy(
                            postPlayMode = PostPlayMode.AutoPlay(
                                nextEpisode = episodeForMode,
                                searching = false,
                                sourceName = sourceName,
                                countdownSec = remaining,
                            ),
                        )
                    }
                    delay(1000)
                }
                _uiState.update {
                    it.copy(
                        postPlayMode = null,
                        postPlayDismissedForCurrentEpisode = true,
                        playbackEnded = false,
                    )
                }
                switchToEpisodeStream(
                    stream = streamToPlay,
                    forcedTargetVideo = nextVideo,
                    isAutoPlay = !userInitiated,
                    fallbackStreams = StreamAutoPlaySelector.orderAddonStreams(lastSuccessData.orEmpty(), sourceOrder).flattenInSearchOrder(),
                    // Auto source selection picked it whether or not the user asked for the episode.
                    autoSelection = SourceFallbackHandoff.TriedSources(
                        keys = resolveRun.triedKeys,
                        attempts = resolveRun.attempts
                    )
                )
            } else {
                _uiState.update {
                    it.copy(
                        postPlayMode = null,
                        postPlayDismissedForCurrentEpisode = true,
                    )
                }
                showEpisodeStreamPicker(
                    video = nextVideo,
                    forceRefresh = lastError != null || selectedStream != null
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    postPlayMode = null,
                    postPlayDismissedForCurrentEpisode = true,
                )
            }
            showEpisodeStreamPicker(video = nextVideo, forceRefresh = false)
        }
    }
}

/**
 * Resolves the stream auto-play picked for the next episode.
 *
 * When its debrid result cannot be played and falling back to the next matching source is on, the
 * next stream the selection would pick from [streams] is resolved instead, up to the configured
 * number of further sources, the way the stream screen falls back. Only when none resolves does the
 * episode's source list open. The run says which sources were tried, so the fallback in the player
 * goes on from them if the stream that resolved fails to start.
 */
private suspend fun PlayerRuntimeController.resolveNextEpisodeStream(
    selected: Stream,
    nextVideo: Video,
    streams: List<Stream>
): AutoPlayFallbackRun<Stream, Unit> {
    val settings = playerSettingsDataStore.playerSettings.first()
    if (!settings.streamAutoPlayFallbackActive) {
        return AutoPlayFallbackRun(
            resolved = if (selected.isUsenet()) selected
                else resolveDirectDebridStreamIfNeeded(selected, nextVideo.season, nextVideo.episode),
            failure = null,
            triedKeys = setOf(selected.sourceFallbackKey()),
            attempts = 0
        )
    }
    val installedAddonNames = streamAddonsFor(nextVideo.id).map { addon -> addon.displayName }.toSet()
    return resolveWithSourceFallback<Stream, Unit>(
        first = selected,
        maxSources = maxOf(settings.streamAutoPlayFallbackMaxSources, 10),
        resolve = { candidate ->
            // A Usenet stream is opened by the engine when it is switched to, not resolved here.
            (if (candidate.isUsenet()) candidate
                else resolveDirectDebridStreamIfNeeded(candidate, nextVideo.season, nextVideo.episode))
                ?.let { resolved -> AutoPlayResolveAttempt.Resolved(resolved) }
                ?: AutoPlayResolveAttempt.Failed(Unit)
        },
        nextCandidate = { failed, triedKeys ->
            nextSourceFallbackCandidate(
                originalAudioLanguage = contentLanguage,
                streams = streams,
                settings = settings,
                installedAddonNames = installedAddonNames,
                triedKeys = triedKeys,
                failedAddonName = failed.addonName,
                failedInfoHash = failed.getEffectiveInfoHash(),
                warmedInfoHashes = torrentService.warmedInfoHashesSnapshot()
            )?.also { next ->
                Log.i(
                    PlayerRuntimeController.TAG,
                    "Next episode source from ${failed.addonName} could not be resolved, " +
                        "falling back to ${next.name ?: next.addonName} from ${next.addonName}"
                )
            }
        }
    )
}

private fun PlayerRuntimeController.playNextCloudLibraryFile(
    nextVideo: Video,
    userInitiated: Boolean
) {
    val playbackContext = cloudPlaybackContext ?: return
    val nextFile = playbackContext.nextFile ?: return
    val nextInfo = _uiState.value.nextEpisode ?: return
    _uiState.update {
        it.copy(postPlayMode = PostPlayMode.AutoPlay(nextEpisode = nextInfo, searching = true))
    }

    nextEpisodeAutoPlayJob?.cancel()
    nextEpisodeAutoPlayJob = scope.launch {
        try {
            when (val result = withTimeoutOrNull(CLOUD_LIBRARY_AUTO_NEXT_TIMEOUT_MS) {
                cloudLibraryRepository.resolvePlayback(playbackContext.item, nextFile)
            }) {
                is com.nuvio.tv.core.cloud.CloudLibraryPlaybackResult.Success -> {
                    val filename = result.filename ?: nextFile.name
                    val stream = Stream(
                        name = playbackContext.item.providerName,
                        title = filename,
                        description = playbackContext.item.name,
                        url = result.url,
                        ytId = null,
                        infoHash = null,
                        fileIdx = null,
                        externalUrl = null,
                        behaviorHints = com.nuvio.tv.domain.model.StreamBehaviorHints(
                            notWebReady = null,
                            bingeGroup = null,
                            countryWhitelist = null,
                            proxyHeaders = null,
                            videoSize = result.videoSizeBytes ?: nextFile.sizeBytes,
                            filename = filename
                        ),
                        addonName = playbackContext.item.providerName,
                        addonLogo = null
                    )
                    val advancedContext = playbackContext.advanceTo(nextFile)
                    cloudSessionToken?.let { cloudPlaybackSessionStore.update(it, advancedContext) }
                    cloudPlaybackContext = advancedContext
                    _uiState.update { it.copy(title = filename) }
                    switchToEpisodeStream(
                        stream = stream,
                        forcedTargetVideo = nextVideo,
                        isAutoPlay = !userInitiated
                    )
                }
                else -> {
                    _uiState.update {
                        it.copy(
                            postPlayMode = null,
                            postPlayDismissedForCurrentEpisode = true,
                            error = context.getString(com.nuvio.tv.R.string.cloud_library_play_failed)
                        )
                    }
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            _uiState.update {
                it.copy(
                    postPlayMode = null,
                    postPlayDismissedForCurrentEpisode = true,
                    error = context.getString(com.nuvio.tv.R.string.cloud_library_play_failed)
                )
            }
        }
    }
}

private fun List<AddonStreams>.withoutAddonsWhenContinuingPlugin(bingeGroup: String?): List<AddonStreams> {
    if (scraperIdFromPluginBingeGroup(bingeGroup) == null) return this
    return mapNotNull { group ->
        val streams = group.streams.filter { stream ->
            scraperIdFromPluginBingeGroup(stream.behaviorHints?.bingeGroup) != null
        }
        if (streams.isEmpty()) null else group.copy(streams = streams)
    }
}
