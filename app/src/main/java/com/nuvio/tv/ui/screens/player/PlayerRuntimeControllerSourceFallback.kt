package com.nuvio.tv.ui.screens.player

import android.util.Log
import com.nuvio.tv.R
import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import com.nuvio.tv.core.player.StreamAutoPlaySelector
import com.nuvio.tv.core.player.WARMED_TORRENT_SIZE_EXEMPTION_CEILING_MB
import com.nuvio.tv.core.player.streamSizeBytesOrNull
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamAutoPlaySource
import com.nuvio.tv.core.streams.StreamRankingFacts
import com.nuvio.tv.data.repository.StreamSourceHealth
import com.nuvio.tv.data.repository.ServerHealthStore
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.core.diagnostics.SessionRecorder
import com.nuvio.tv.ui.mobile.isMobileTestBuild
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Test build: a torrent start first has to fetch torrent metadata
// before any media flows, which legitimately takes longer than the
// few seconds a direct link needs to show its first frame. Cutting
// torrent starts at the direct-link budget (8s there) killed
// healthy torrents mid-metadata and burned the whole fallback
// ladder on them, while the same streams tapped manually start
// fine given their ~10s. Torrent starts therefore get this longer
// first-frame budget in the test build. Direct streams keep the
// short budget, so dead links still hand over fast.
private const val TORRENT_STARTUP_TIMEOUT_MS = 20_000L

private const val SOURCE_FALLBACK_POLL_SAFETY_COUNT = 360
private const val SOURCE_FALLBACK_POLL_INTERVAL_MS = 500L

/**
 * Treats a source that shows no first frame within the configured start-up time as failed, so it
 * falls back to the next matching source. It has an effect only where that fallback applies. It
 * runs for both engines; the mpv startup watchdog keeps its own limits, so whichever fires first
 * starts the fallback.
 */
internal fun PlayerRuntimeController.scheduleSourceStartupTimeout() {
    sourceStartupTimeoutJob?.cancel()
    val url = currentStreamUrl
    sourceStartupTimeoutJob = scope.launch {
        val timeoutSeconds = streamAutoPlayFallbackStartupTimeoutSeconds
        val baseTimeoutMs = timeoutSeconds * 1_000L
        val startedAtMs = android.os.SystemClock.elapsedRealtime()
        // Poll instead of one fixed delay: whether this start is a
        // torrent start (metadata fetch first) can become true just
        // after scheduling, when the torrent engine kicks off.
        var effectiveTimeoutMs = baseTimeoutMs
        while (true) {
            delay(SOURCE_FALLBACK_POLL_INTERVAL_MS)
            if (hasRenderedFirstFrame || currentStreamUrl != url) return@launch
            if (_uiState.value.error != null || isInBackground) return@launch
            val isTorrentStart = _uiState.value.isTorrentStream || isTorrentStream
            // NOTE: no shortened direct budget in the test build.
            // Cutting directs at 12s/8s backfired on device: good
            // direct streams legitimately need up to ~19s to first
            // frame on the test network, so the cut threw away
            // working streams and cycled fallbacks (18-60s starts).
            // The Ramayana failure mode is handled by fallback
            // ORDER (warmed torrent first), not by impatient cuts.
            effectiveTimeoutMs = if (isMobileTestBuild && isTorrentStart) {
                maxOf(baseTimeoutMs, TORRENT_STARTUP_TIMEOUT_MS)
            } else {
                baseTimeoutMs
            }
            if (android.os.SystemClock.elapsedRealtime() - startedAtMs >= effectiveTimeoutMs) break
        }
        if (isMobileTestBuild) {
            StreamSourceHealth.record(
                currentAddonName.orEmpty(),
                android.os.SystemClock.elapsedRealtime() - startedAtMs,
                false
            )
            ServerHealthStore.initialize(context)
            ServerHealthStore.recordPlayFailure(
                key = ServerHealthStore.serverKey(
                    addonName = currentAddonName,
                    infoHash = _uiState.value.currentStreamInfoHash,
                    fileIdx = _uiState.value.currentStreamFileIdx,
                    url = _uiState.value.currentStreamUrl
                ),
                addonName = currentAddonName.orEmpty(),
                url = _uiState.value.currentStreamUrl,
                infoHash = _uiState.value.currentStreamInfoHash,
                fileIdx = _uiState.value.currentStreamFileIdx
            )
        }
        SessionRecorder.log(
            "play",
            "startup_timeout after=${effectiveTimeoutMs}ms " +
                "torrent=${_uiState.value.isTorrentStream || isTorrentStream} " +
                "addon=${currentAddonName.orEmpty()}"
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
    autoSelectedSourceUrl = playbackUrl.takeIf { url ->
        autoSelection != null && url.isNotBlank() && !url.startsWith("torrent://")
    }
    // The further-source budget counts player-side switches only; sources
    // the stream screen already tried stay excluded via their keys but do
    // not consume the budget.
    sourceFallbackAttempts = 0
    sourceFallbackTriedKeys.clear()
    sourceFallbackFailedFingerprints.clear()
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
    onExhausted: (() -> Unit)? = null
): Boolean {
    // Desired-audio rollback: a language switch that died before
    // its first frame returns to the stream that was playing (same
    // position, via the normal switch path) instead of chaining
    // into the fallback pool.
    val rollbackStream = desiredRollbackStream
    if (rollbackStream != null && !hasRenderedFirstFrame) {
        clearDesiredAudioRollback()
        SessionRecorder.log(
            "audio",
            "desired_rollback to=${SessionRecorder.describe(rollbackStream)}"
        )
        switchToSourceStream(rollbackStream)
        return true
    }
    if (sourceFallbackJob?.isActive == true) return true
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
    // Fingerprint the failed release (prefer the pool copy, whose text
    // carries the full release name) so fallback moves to a different
    // release instead of the same one mirrored via another add-on.
    val failedPoolStream = state.sourceAllStreams.firstOrNull { stream ->
        stream.addonName == failedAddonName &&
            (stream.name ?: stream.addonName) == failedStreamName
    }
    val failedFingerprint = failedPoolStream?.releaseFingerprint()
        ?: failedStreamName?.let(::releaseFingerprintForText)
    if (failedFingerprint != null) {
        sourceFallbackFailedFingerprints += "fp:$failedFingerprint"
    }
    if (failedInfoHash == null && !failedUrl.startsWith("torrent://") && !failedAddonName.isNullOrBlank()) {
        // A dead direct link condemns its add-on's other directs for
        // this title: they share the same hosting path.
        sourceFallbackFailedFingerprints += "addon:$failedAddonName"
    }
    sourceFallbackTriedKeys += "url:$failedUrl"
    sourceFallbackTriedKeys += sessionExcludedKeysForCurrentVideo()
    // Record the failed torrent by hash too: the engine's local
    // URL key above never matches a pool stream, so a stall ->
    // timeout chain could re-pick the stalling torrent (seen in
    // a session report). Hash-level exclusion covers every addon
    // carrying the same torrent.
    failedInfoHash?.let { hash ->
        sourceFallbackTriedKeys +=
            "torrent:$failedAddonName:${hash.lowercase()}:${currentFileIdx ?: -1}"
    }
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
            val next = nextSourceFallbackCandidate(
                originalAudioLanguage = contentLanguage,
                streams = sources.sourceAllStreams,
                settings = settings,
                installedAddonNames = installedAddonNames,
                triedKeys = sourceFallbackTriedKeys,
                failedAddonName = failedAddonName,
                failedInfoHash = failedInfoHash,
                failedHashes = failedHashes,
                failedStreamName = failedStreamName,
                failedFingerprints = sourceFallbackFailedFingerprints,
                warmedInfoHashes = torrentService.warmedInfoHashesSnapshot()
            )
            if (next == null) {
                // Keep waiting while the source search is still running —
                // however long it takes — so a slow search can never look
                // like "no other source". The poll cap is only a safety net
                // against a stuck loading flag.
                val searchDone = !sources.isLoadingSourceStreams &&
                    (sources.sourceAllStreams.isNotEmpty() || sources.sourceStreamsError != null ||
                        sourceStreamsFetchCompleted)
                if (searchDone || polls >= SOURCE_FALLBACK_POLL_SAFETY_COUNT) break
                delay(SOURCE_FALLBACK_POLL_INTERVAL_MS)
                polls++
                continue
            }
            sourceFallbackTriedKeys += next.sourceFallbackKey()
            sourceFallbackFailedFingerprints += "fp:${next.releaseFingerprint()}"
            if (!next.isTorrent() && next.getEffectiveInfoHash() == null) {
                sourceFallbackFailedFingerprints += "addon:${next.addonName}"
            }
            sourceFallbackAttempts++

            val playable = (directDebridResolver.resolveToPlayableStream(next, season, episode)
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
            SessionRecorder.log(
                "play",
                "fallback_switch attempt=$sourceFallbackAttempts " +
                    "to=${SessionRecorder.describe(playable)}"
            )
            switchToSourceStream(playable, keepSourcesPanel = true)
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
    warmedInfoHashes: Set<String> = emptySet(),
    failedFingerprints: Set<String> = emptySet()
): Stream? {
    val untried = streams.filterNot { stream ->
        stream.sourceFallbackKey() in triedKeys ||
            // Same release already failed (through any add-on), or a
            // direct from an add-on whose direct just failed.
            failedFingerprints.any { marker ->
                if (marker.startsWith("fp:")) {
                    releaseFingerprintMatches(stream.releaseFingerprint(), marker.removePrefix("fp:"))
                } else {
                    marker == "addon:${stream.addonName}" &&
                        !stream.isTorrent() && stream.getEffectiveInfoHash() == null
                }
            } ||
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
    if (isMobileTestBuild && warmedInfoHashes.isNotEmpty()) {
        val warmedLower = warmedInfoHashes.map { it.lowercase() }.toSet()
        val warmedAlreadyTried = failedHashes.any { it.lowercase() in warmedLower } ||
            triedKeys.any { key -> warmedLower.any { hash -> key.contains(hash) } }
        if (!warmedAlreadyTried) {
            val warmedPool = untried.filter { stream ->
                stream.isTorrent() &&
                    stream.getEffectiveInfoHash()?.lowercase() in warmedLower &&
                    (stream.streamSizeBytesOrNull()?.let { size ->
                        size <= WARMED_TORRENT_SIZE_EXEMPTION_CEILING_MB * 1024L * 1024L
                    } ?: true)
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
                // Still within the user's quality cap: the jump
                // must never play a 2160p stream the user capped
                // out at 1080p (it also tends to be undecodable
                // HEVC10 on tablet hardware). The size cap alone
                // is relaxed, ceilinged above.
                select(
                    settings.streamAutoPlayMaxQuality, 0L, settings.streamAutoPlayRegex,
                    settings.streamAutoPlayMode, settings.streamAutoPlaySource,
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
    // 2) Last resort: search the loaded list (All) — including the same
    // server — dropping the size cap, then the quality cap, then the
    // regex/source/mode gates, before ever showing the error screen.
    select(
        settings.streamAutoPlayMaxQuality, 0L, settings.streamAutoPlayRegex,
        StreamAutoPlayMode.REGEX_MATCH, settings.streamAutoPlaySource
    )?.let { return it }
    select(
        "ANY", 0L, settings.streamAutoPlayRegex,
        StreamAutoPlayMode.REGEX_MATCH, settings.streamAutoPlaySource
    )?.let { return it }
    return select(
        "ANY", 0L, "",
        StreamAutoPlayMode.REGEX_MATCH, StreamAutoPlaySource.ALL_SOURCES
    )
}

/** Words that say how a release is packaged, not which release it is. */
private val RELEASE_FINGERPRINT_STOPWORDS = setOf(
    "480p", "576p", "720p", "1080p", "1440p", "2160p", "4k", "uhd", "fhd", "hd", "sd",
    "web", "webdl", "webrip", "webhd", "dl", "bluray", "blu", "ray", "remux", "hdrip",
    "hdtv", "dvdrip", "bdrip", "brrip", "hdcam", "cam",
    "x264", "x265", "h264", "h265", "hevc", "avc", "xvid", "divx",
    "aac", "ddp", "dd", "dts", "dtshd", "truehd", "atmos", "ac3", "eac3", "pcm",
    "hdr", "hdr10", "hdr10plus", "dv", "dovi", "hlg", "sdr", "10bit", "8bit",
    "esub", "subbed", "dubbed", "dual", "multi", "proper", "repack", "internal",
    "limited", "retail", "extended", "uncut"
)

/**
 * Identity of the underlying release behind a stream's labels:
 * resolution, the title words that remain once packaging words are
 * stripped, and its audio languages. Two add-ons mirroring one
 * release (the tokens differ by at most a server/brand word) share a
 * fingerprint.
 */
internal fun releaseFingerprintForText(text: String): String {
    val facts = StreamRankingFacts.parse(text)
    val tokens = text.lowercase().split(Regex("[^a-z0-9]+"))
        .filter { it.isNotEmpty() && it !in RELEASE_FINGERPRINT_STOPWORDS }
        .toSet().sorted().joinToString(" ")
    val langs = facts.languages.sorted().joinToString(",")
    return "${facts.resolution}|$tokens|$langs"
}

internal fun Stream.releaseFingerprint(): String = releaseFingerprintForText(
    listOfNotNull(behaviorHints?.filename, clientResolve?.filename, name, title).joinToString(" ")
)

private fun releaseFingerprintMatches(candidate: String, failed: String): Boolean {
    if (candidate == failed) return true
    val c = candidate.split("|")
    val f = failed.split("|")
    if (c.size != 3 || f.size != 3) return false
    if (c[0] != f[0] || c[2] != f[2]) return false
    val ct = c[1].split(" ").filter { it.isNotEmpty() }.toSet()
    val ft = f[1].split(" ").filter { it.isNotEmpty() }.toSet()
    if (ct.isEmpty() || ft.isEmpty()) return false
    val symDiff = (ct - ft).size + (ft - ct).size
    return symDiff <= 1 && (ct.containsAll(ft) || ft.containsAll(ct))
}

/** Identifies a source across fresh, prepared and resolved copies of the same stream. */
internal fun Stream.sourceFallbackKey(): String =
    getEffectiveInfoHash()?.lowercase()?.let { hash -> "torrent:$addonName:$hash:${getEffectiveFileIdx() ?: -1}" }
        ?: getStreamUrl()?.let { url -> "url:$url" }
        ?: "meta:$addonName:${name.orEmpty()}:${description.orEmpty()}"
