package com.nuvio.tv.ui.screens.player

import android.util.Log
import com.nuvio.tv.R
import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import com.nuvio.tv.core.player.StreamAutoPlaySelector
import com.nuvio.tv.core.player.keepPreferredAudio
import com.nuvio.tv.core.player.matchesPreferredAudio
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamAutoPlaySource
import com.nuvio.tv.data.repository.StreamSourceHealth
import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val SOURCE_FALLBACK_POLL_SAFETY_COUNT = 360
private const val SOURCE_FALLBACK_POLL_INTERVAL_MS = 500L
private const val SOURCE_PREPARE_TIMEOUT_MS = 15_000L

/**
 * True while the generic source-fallback ladder must not switch streams:
 * a desired-audio hunt is running (it is the only switch driver), or it
 * declared the language unavailable for this video and playback must stay
 * on the stream it restored.
 */
internal fun PlayerRuntimeController.isDesiredAudioHuntDrivingSwitches(): Boolean =
    desiredAudioHuntActiveSequence != 0L ||
        desiredAudioSettledVideoId == currentVideoId.orEmpty()

/** A deliberate user choice takes switching back from the desired-audio hunt. */
internal fun PlayerRuntimeController.endDesiredAudioControl() {
    desiredAudioLanguageJob?.cancel()
    desiredAudioHuntActiveSequence = 0L
    desiredAudioSettledVideoId = null
}

/**
 * Treats a source that shows no first frame within the configured start-up time as failed, so it
 * falls back to the next matching source. It has an effect only where that fallback applies. It
 * runs for both engines; the mpv startup watchdog keeps its own limits, so whichever fires first
 * starts the fallback.
 */
internal fun PlayerRuntimeController.scheduleSourceStartupTimeout() {
    sourceStartupTimeoutJob?.cancel()
    ensureBackupLoader()
    val url = currentStreamUrl
    if (!tunneledFirstFrameAssumed && url in playedStreamUrls) return
    sourceStartupTimeoutJob = scope.launch {
        val configuredMs = streamAutoPlayFallbackStartupTimeoutSeconds * 1_000L
        var startedAtMs = android.os.SystemClock.elapsedRealtime()
        var progressAtMs = startedAtMs
        var lastProgress = startupProgressSnapshot()
        var effectiveTimeoutMs: Long
        while (true) {
            delay(SOURCE_FALLBACK_POLL_INTERVAL_MS)
            if (hasRenderedFirstFrame || currentStreamUrl != url) return@launch
            if (isDesiredAudioHuntDrivingSwitches()) return@launch
            if (_uiState.value.error != null) return@launch
            val nowMs = android.os.SystemClock.elapsedRealtime()
            if (isInBackground) {
                // Not counted against the source: the wait starts again on return.
                startedAtMs = nowMs
                progressAtMs = nowMs
                continue
            }
            val progress = startupProgressSnapshot()
            if (progress != lastProgress || _uiState.value.torrentDownloadSpeed > 0L) {
                lastProgress = progress
                progressAtMs = nowMs
            }
            effectiveTimeoutMs = nowMs - startedAtMs
            // Checked on every poll: a start can turn out to be a torrent just after scheduling.
            if (SourceStartupPolicy.shouldGiveUp(
                    elapsedMs = effectiveTimeoutMs,
                    idleMs = nowMs - progressAtMs,
                    isTorrent = _uiState.value.isTorrentStream || isTorrentStream,
                    configuredMs = configuredMs
                )
            ) break
        }
        StreamSourceHealth.record(
            currentAddonName.orEmpty(),
            android.os.SystemClock.elapsedRealtime() - startedAtMs,
            false
        )
        val effectiveTimeoutSeconds = (effectiveTimeoutMs / 1_000L).toInt()
        val message = context.getString(R.string.player_error_source_startup_timeout, effectiveTimeoutSeconds)
        // Every source that fails to start hands over to the next unique
        // best-matching source (forced, so pick-origin/setting gates never
        // turn a startup timeout straight into an error), up to the
        // configured number of further sources. The error only surfaces
        // once that budget is already spent.
        if (sourceFallbackAttempts >= streamAutoPlayFallbackMaxSources) {
            _uiState.update {
                it.copy(
                    error = message,
                    isBuffering = false,
                    showLoadingOverlay = false,
                    showPauseOverlay = false
                )
            }
            return@launch
        }
        if (tryFallbackToNextSourceAfterError(message, force = true)) {
            Log.w(PlayerRuntimeController.TAG, "Source showed no first frame in ${effectiveTimeoutSeconds}s, falling back")
        }
    }
}

/** Anything that moves while a source is still on its way to a first frame. */
private fun PlayerRuntimeController.startupProgressSnapshot(): List<Any?> {
    val state = _uiState.value
    return listOf(
        _exoPlayer?.playbackState,
        _exoPlayer?.bufferedPosition,
        state.loadingMessage,
        state.torrentBufferProgress,
        state.torrentTotalProgress
    )
}

/**
 * The user chose [picked]: whatever was pending is dropped so nothing can override it, and it
 * gets the first turn of a fresh fallback run that goes on by itself if it does not play.
 */
internal fun PlayerRuntimeController.takeUserSourcePick(picked: Stream) {
    sourceFallbackJob?.cancel()
    sourceStartupTimeoutJob?.cancel()
    errorRetryJob?.cancel()
    sourceFallbackAttempts = 0
    sourceFallbackTriedKeys.clear()
    sourceFallbackTriedKeys += picked.sourceFallbackKey()
    backupLoader.clear()
}

/** Moves on from a picked source that could not be prepared, unless the previous one still plays. */
internal fun PlayerRuntimeController.followUserSourcePick(picked: Stream, previousUrl: String) {
    if (debridResolveJob?.isActive != true) return
    sourceFallbackJob = scope.launch {
        awaitSourcePreparation(picked)
        if (currentStreamUrl != previousUrl || hasRenderedFirstFrame) return@launch
        // A re-picked torrent that is still loading keeps the same placeholder URL.
        val infoHash = picked.getEffectiveInfoHash()
        if (infoHash != null && currentStreamUrl == "torrent://$infoHash") return@launch
        sourceFallbackJob = null
        tryFallbackToNextSourceAfterError(
            context.getString(R.string.player_stream_error_invalid_url),
            force = true
        )
    }
}

/** Server, debrid and torrent sources are prepared after the switch call returns. */
private suspend fun PlayerRuntimeController.awaitSourcePreparation(source: Stream) {
    while (true) {
        val preparing = debridResolveJob?.takeIf { it.isActive } ?: break
        // A Usenet release downloads at its own pace; anything else that hangs is dropped.
        if (source.isUsenet()) {
            preparing.join()
        } else if (withTimeoutOrNull(SOURCE_PREPARE_TIMEOUT_MS) { preparing.join() } == null) {
            preparing.cancel()
            _uiState.update { it.copy(isLoadingSourceStreams = false) }
        }
    }
}

/**
 * Starts the fallback over for a stream that replaced the playing one in place, such as the next
 * episode. Only a stream auto source selection picked falls back, [autoSelection] then holds the
 * sources tried before it, and the count belongs to the episode the sources were tried for.
 */
internal fun PlayerRuntimeController.restartSourceFallback(
    playbackUrl: String,
    autoSelection: SourceFallbackHandoff.TriedSources?
) {
    sourceFallbackJob?.cancel()
    desiredAudioSettledVideoId = null
    autoSelectedSourceUrl = playbackUrl.takeIf { url ->
        autoSelection != null && url.isNotBlank() && !url.startsWith("torrent://")
    }
    // The further-source budget counts player-side switches only; sources
    // the stream screen already tried stay excluded via their keys but do
    // not consume the budget.
    sourceFallbackAttempts = 0
    sourceFallbackTriedKeys.clear()
    backupLoader.clear()
    autoSelection?.let { tried -> sourceFallbackTriedKeys += tried.keys }
}

/** Shows [errorMessage] as the playback error unless the next matching source is tried instead. */
internal fun PlayerRuntimeController.showErrorUnlessSourceFallback(errorMessage: String) {
    if (tryFallbackToNextSourceAfterError(errorMessage)) return
    _uiState.update {
        it.copy(
            error = errorMessage,
            isBuffering = false,
            showLoadingOverlay = false,
            showPauseOverlay = false
        )
    }
}

/** Session-scoped dustbin exclusions for the current video, without their video prefix. */
internal fun PlayerRuntimeController.sessionExcludedKeysForCurrentVideo(): Set<String> {
    val videoKey = (currentVideoId ?: contentId)?.takeIf { it.isNotBlank() } ?: return emptySet()
    val prefix = "$videoKey|"
    return sessionExcludedSourceKeys
        .filter { it.startsWith(prefix) }
        .map { it.removePrefix(prefix) }
        .toSet()
}

/**
 * When the auto-selected source fails before playback starts, quietly plays the next source that
 * auto source selection would pick, up to the configured number of further sources. It never
 * applies to a source the user picked, and it excludes the engine switch on error.
 *
 * With [force] (fatal-error last resort and the pill dustbin) the
 * pick-origin, first-frame and setting gates are bypassed — the
 * configured number of further sources still caps the attempts, and
 * session-scoped dustbin exclusions are always honored. [onExhausted]
 * replaces the error screen when no further source can be tried
 * (dustbin taps keep the current stream playing instead).
 *
 * Returns `true` when a fallback was started and the error must not be shown yet.
 */
internal fun PlayerRuntimeController.tryFallbackToNextSourceAfterError(
    errorMessage: String,
    force: Boolean = false,
    onExhausted: (() -> Unit)? = null,
    userRequested: Boolean = false
): Boolean {
    if (sourceFallbackJob?.isActive == true) return true
    // Never swap away from a stream that has been playing unless the user asks for it.
    if (!userRequested && !tunneledFirstFrameAssumed && currentStreamUrl in playedStreamUrls) return false
    if (isDesiredAudioHuntDrivingSwitches()) return false
    if (!force && (!streamAutoPlayFallbackActive || autoSwitchInternalPlayerOnErrorEnabled)) return false
    if (!force && hasRenderedFirstFrame && !tunneledFirstFrameAssumed) return false
    val failedUrl = currentStreamUrl
    if (failedUrl.isBlank()) return false
    if (!force && failedUrl != autoSelectedSourceUrl) return false
    if (sourceFallbackAttempts >= streamAutoPlayFallbackMaxSources) {
        // The last source tried was saved for reuse when it started playing, but it failed.
        streamCacheKey?.let { key -> scope.launch { streamLinkCacheDataStore.remove(key) } }
        return false
    }
    val videoId = currentVideoId ?: contentId ?: return false

    val state = _uiState.value
    val failedAddonName = currentAddonName
    val failedStreamName = state.currentStreamName
    val failedInfoHash = state.currentStreamInfoHash ?: navigationArgs.infoHash
    sourceFallbackTriedKeys += "url:$failedUrl"
    sourceFallbackTriedKeys += sessionExcludedKeysForCurrentVideo()
    val season = currentSeason
    val episode = currentEpisode

    sourceFallbackJob = scope.launch {
        showRecoveryOverlay()
        // Joins the shared source search, so results the stream screen already found are reused.
        loadSourceStreams(forceRefresh = false)
        val settings = playerSettingsDataStore.playerSettings.first()
        val installedAddonNames = streamAddonsFor(videoId).map { it.displayName }.toSet()

        // Torrent hashes already tried (this stream included, across every
        // addon) so the same torrent is never picked twice.
        val failedHashes = buildSet {
            failedInfoHash?.lowercase()?.let { add(it) }
            for (key in sourceFallbackTriedKeys) {
                if (key.startsWith("torrent:")) {
                    key.split(':').getOrNull(key.count { it == ':' } - 1)?.lowercase()?.let { add(it) }
                }
            }
        }

        var polls = 0
        while (sourceFallbackAttempts < streamAutoPlayFallbackMaxSources) {
            // The user switched source manually while searching: stop.
            if (currentStreamUrl != failedUrl) return@launch
            val sources = _uiState.value
            // A backup that has already answered goes first; otherwise the best untried source,
            // leaving the ones that did not answer in the background until last.
            val backup = backupLoader.takeReady(sourceFallbackTriedKeys)
            fun pick(streams: List<Stream>) = nextSourceFallbackCandidate(
                originalAudioLanguage = contentLanguage,
                streams = streams,
                settings = settings,
                installedAddonNames = installedAddonNames,
                triedKeys = sourceFallbackTriedKeys,
                failedAddonName = failedAddonName,
                failedInfoHash = failedInfoHash,
                failedHashes = failedHashes,
                failedStreamName = failedStreamName,
                warmedInfoHashes = torrentService.warmedInfoHashesSnapshot()
            )
            val next = backup?.original
                ?: pick(sources.sourceAllStreams.filterNot { it.sourceFallbackKey() in backupLoader.deadKeys })
                ?: pick(sources.sourceAllStreams)
            val searchDone = !sources.isLoadingSourceStreams &&
                (sources.sourceAllStreams.isNotEmpty() || sources.sourceStreamsError != null ||
                    sourceStreamsFetchCompleted)
            // Give a slower server a moment to bring the chosen language before settling for another.
            if (next != null && !searchDone && polls < 20 &&
                settings.streamAutoPlayRankedAudioLanguages.isNotEmpty() &&
                !next.matchesPreferredAudio(settings.streamAutoPlayRankedAudioLanguages, contentLanguage)
            ) {
                delay(SOURCE_FALLBACK_POLL_INTERVAL_MS)
                polls++
                continue
            }
            if (next == null) {
                // Keep waiting while the source search is still running —
                // however long it takes — so a slow search can never look
                // like "no other source". The poll cap is only a safety net
                // against a stuck loading flag.
                if (searchDone || polls >= SOURCE_FALLBACK_POLL_SAFETY_COUNT) break
                delay(SOURCE_FALLBACK_POLL_INTERVAL_MS)
                polls++
                continue
            }
            sourceFallbackTriedKeys += next.sourceFallbackKey()
            sourceFallbackAttempts++
            backupLoader.claim(next.sourceFallbackKey())

            val playable = backup?.playable
                ?: (directDebridResolver.resolveToPlayableStream(next, season, episode)
                    as? DirectDebridPlayableResult.Success)?.stream
            val url = playable?.getStreamUrl()
            // Server (and Usenet) streams carry no direct URL until
            // switchToSourceStream prepares them, so a blank URL must not
            // discard them — doing so skipped every PenguPlay candidate
            // and landed on the error screen despite a loaded list.
            // The same applies to torrent streams: a magnet/infoHash
            // stream has no HTTP URL until the torrent engine serves
            // one, and switchToSourceStream starts that engine. Without
            // this, every torrent candidate was discarded as "no
            // playable link" and the fallback ladder burned all its
            // attempts without ever trying the torrent streams that
            // play fine when tapped manually.
            val hasPlayableSource = playable != null &&
                ((!url.isNullOrBlank() && url != failedUrl) ||
                    playable.isTorrent() ||
                    playable.serverTarget != null || playable.isUsenet())
            if (!hasPlayableSource) {
                Log.d(PlayerRuntimeController.TAG, "Fallback source from ${next.addonName} has no playable link, trying the next one")
                continue
            }
            Log.i(
                PlayerRuntimeController.TAG,
                "Source failed to start, falling back to ${playable.name ?: playable.addonName} from ${playable.addonName}"
            )
            if (playable.isTorrent()) backupLoader.cancelTorrentLoads()
            switchToSourceStream(playable, keepSourcesPanel = true)
            // This job stays active while it is prepared, so nothing can cancel it before it is tried.
            awaitSourcePreparation(playable)
            if (currentStreamUrl == failedUrl) continue
            autoSelectedSourceUrl = currentStreamUrl
            sourceFallbackTriedKeys += "url:$currentStreamUrl"
            return@launch
        }

        // The last source that failed may have been saved for reuse.
        streamCacheKey?.let { streamLinkCacheDataStore.remove(it) }
        if (onExhausted != null) {
            onExhausted()
        } else {
            _uiState.update {
                it.copy(
                    error = errorMessage,
                    isBuffering = false,
                    showLoadingOverlay = false,
                    showPauseOverlay = false
                )
            }
        }
    }
    return true
}

/**
 * The best stream auto source selection would pick from [streams], leaving out the sources
 * already tried and other copies of the torrent that failed.
 */
internal fun nextSourceFallbackCandidate(
    streams: List<Stream>,
    settings: PlayerSettings,
    installedAddonNames: Set<String>,
    triedKeys: Set<String>,
    failedAddonName: String?,
    failedInfoHash: String?,
    failedHashes: Set<String> = emptySet(),
    failedStreamName: String? = null,
    originalAudioLanguage: String? = null,
    warmedInfoHashes: Set<String> = emptySet()
): Stream? {
    val preferredAudio = settings.streamAutoPlayRankedAudioLanguages
    // A title that has the chosen language never falls back to another language.
    val untried = streams.keepPreferredAudio(preferredAudio, originalAudioLanguage).filterNot { stream ->
        stream.sourceFallbackKey() in triedKeys ||
            (failedInfoHash != null && stream.addonName == failedAddonName &&
                stream.getEffectiveInfoHash().equals(failedInfoHash, ignoreCase = true)) ||
            stream.getEffectiveInfoHash()?.lowercase() in failedHashes ||
            // Server streams have no URL/hash to key on, so also drop the
            // failed stream itself by name to never re-pick it.
            (failedStreamName != null && stream.addonName == failedAddonName &&
                (stream.name ?: stream.addonName) == failedStreamName)
    }
    fun select(
        maxQuality: String,
        maxSizeMb: Long,
        regexPattern: String,
        mode: StreamAutoPlayMode,
        source: StreamAutoPlaySource,
        pool: List<Stream> = untried
    ): Stream? = StreamAutoPlaySelector.selectAutoPlayStream(
        streams = pool,
        mode = mode,
        regexPattern = regexPattern,
        source = source,
        installedAddonNames = installedAddonNames,
        selectedAddons = settings.streamAutoPlaySelectedAddons,
        selectedPlugins = settings.streamAutoPlaySelectedPlugins,
        maxQuality = maxQuality,
        maxSizeMb = maxSizeMb,
        audioLanguages = settings.streamAutoPlayRankedAudioLanguages,
        originalAudioLanguage = originalAudioLanguage,
        warmedInfoHashes = warmedInfoHashes
    ,
        preferDirectOverTorrentOnly = true
    )
    // Test build, before the ranked ladder: a torrent whose metadata
    // was warmed on the detail page starts in seconds (its wait is
    // already paid), while the ladder below otherwise walks direct
    // stream after direct stream -- each burning its startup timeout
    // -- and can exhaust the whole fallback budget before any torrent
    // is tried (autoplay never reached Torrentio; the same torrent
    // picked manually started in ~3s). So the first fallback goes to
    // the best warmed torrent in the pool. One jump only: once a
    // warmed torrent has been tried (hash present in the tried keys
    // or failed hashes), the normal ladder resumes, so a dead torrent
    // cannot burn the budget either.
    if (warmedInfoHashes.isNotEmpty()) {
        val warmedLower = warmedInfoHashes.map { it.lowercase() }.toSet()
        val warmedAlreadyTried = failedHashes.any { it.lowercase() in warmedLower } ||
            triedKeys.any { key -> warmedLower.any { hash -> key.contains(hash) } }
        if (!warmedAlreadyTried) {
            val warmedPool = untried.filter { stream ->
                stream.isTorrent() &&
                    stream.getEffectiveInfoHash()?.lowercase() in warmedLower
            }
            if (warmedPool.isNotEmpty()) {
                select(
                    settings.streamAutoPlayMaxQuality,
                    settings.streamAutoPlayMaxSizeMb,
                    settings.streamAutoPlayRegex,
                    settings.streamAutoPlayMode,
                    settings.streamAutoPlaySource,
                    pool = warmedPool
                )?.let { return it }
                select(
                    settings.streamAutoPlayMaxQuality, settings.streamAutoPlayMaxSizeMb, settings.streamAutoPlayRegex,
                    StreamAutoPlayMode.REGEX_MATCH, StreamAutoPlaySource.ALL_SOURCES,
                    pool = warmedPool
                )?.let { return it }
            }
        }
    }
    // 1) Within the user's caps, regex, mode and source choice.
    select(
        settings.streamAutoPlayMaxQuality,
        settings.streamAutoPlayMaxSizeMb,
        settings.streamAutoPlayRegex,
        settings.streamAutoPlayMode,
        settings.streamAutoPlaySource
    )?.let { return it }
    // Still within the maximum quality and size, from any source.
    select(
        settings.streamAutoPlayMaxQuality, settings.streamAutoPlayMaxSizeMb, "",
        StreamAutoPlayMode.REGEX_MATCH, StreamAutoPlaySource.ALL_SOURCES
    )?.let { return it }
    // 2) Last resort: search the loaded list (All) — including the same
    // server — dropping the quality cap, then the regex/source/mode
    // gates (never the size limit), before ever showing the error screen.
    select(
        settings.streamAutoPlayMaxQuality, settings.streamAutoPlayMaxSizeMb, settings.streamAutoPlayRegex,
        StreamAutoPlayMode.REGEX_MATCH, settings.streamAutoPlaySource
    )?.let { return it }
    select(
        "ANY", settings.streamAutoPlayMaxSizeMb, settings.streamAutoPlayRegex,
        StreamAutoPlayMode.REGEX_MATCH, settings.streamAutoPlaySource
    )?.let { return it }
    return select(
        "ANY", settings.streamAutoPlayMaxSizeMb, "",
        StreamAutoPlayMode.REGEX_MATCH, StreamAutoPlaySource.ALL_SOURCES
    )
}

/** Identifies a source across fresh, prepared and resolved copies of the same stream. */
internal fun Stream.sourceFallbackKey(): String =
    getEffectiveInfoHash()?.lowercase()?.let { hash -> "torrent:$addonName:$hash:${getEffectiveFileIdx() ?: -1}" }
        ?: getStreamUrl()?.let { url -> "url:$url" }
        ?: "meta:$addonName:${name.orEmpty()}:${description.orEmpty()}"
