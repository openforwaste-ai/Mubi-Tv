package com.nuvio.tv.core.torrent

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.nuvio.engine.NuvioEngine
import com.nuvio.engine.NuvioEventType
import com.nuvio.engine.NuvioStream
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.nuvio.tv.core.diagnostics.SessionRecorder
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Result of a bounded metadata-prefetch attempt. DEFERRED means the
 * attempt never really ran (engine lock busy with playback or with
 * engine creation, or the total time box expired while waiting) --
 * the caller must NOT treat the torrent as bad: retry it on the
 * next opportunity. This matters most for slow-answering addons
 * (MediaFusion-class): their torrents used to be blacklisted from
 * warming forever because the lock happened to be busy when their
 * stream first landed in the pool.
 */
enum class TorrentPrefetchResult {
    WARMED,
    FAILED,
    DEFERRED
}

@Singleton
class TorrentService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val torrentSettings: TorrentSettings
) {
    companion object {
        private const val TAG = "TorrentService"
        private const val SAMPLE_INTERVAL_MS = 1_000L
        private const val STATS_INTERVAL_MS = 250L
        // Bounded warm-metadata index (see recordWarmedTorrent).
        private const val WARM_INDEX_PREFS = "torrent_metadata_warm_index"
        private const val WARM_INDEX_KEY = "entries_v1"
        private const val MAX_WARMED_TORRENTS = 120
        // Warm-up slippage budgets: warming must never delay or
        // destabilise playback, so it waits only briefly for the
        // start mutex and abandons after a bounded total budget.
        private const val PREFETCH_TOTAL_TIMEOUT_MS = 15_000L
        private const val PREFETCH_LOCK_TIMEOUT_MS = 2_000L
        private const val PREFETCH_LOCK_POLL_MS = 100L
    }

    private data class EngineConfigurationKey(
        val uploadEnabled: Boolean,
        val torrentProfile: TorrentProfile,
        val cacheSize: TorrentCacheSize
    )

    private data class DetachedStream(
        val engine: NuvioEngine?,
        val streamId: String?
    )

    private val _state = MutableStateFlow<TorrentState>(TorrentState.Idle)
    val state: StateFlow<TorrentState> = _state.asStateFlow()
    private val _cacheState = MutableStateFlow(TorrentCacheState())
    val cacheState: StateFlow<TorrentCacheState> = _cacheState.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        scope.launch {
            if (engine == null) {
                refreshCacheStateFromDisk()
            }
        }
    }
    private val lifecycleLock = Any()
    private val startMutex = Mutex()
    private var statsJob: Job? = null
    private var cleanupJob: Job? = null
    private var engineEventsJob: Job? = null
    private var streamGeneration = 0L
    @Volatile
    private var currentTorrentId: String? = null
    @Volatile
    private var currentStreamId: String? = null
    @Volatile
    private var engine: NuvioEngine? = null
    @Volatile
    private var engineConfigurationKey: EngineConfigurationKey? = null

    // Serializes engine CREATION only (playback operations keep
    // using startMutex). Splitting creation out lets the slow
    // native create() overlap detail-page browsing via
    // warmUpEngine() without holding the playback lock hostage:
    // Play and warming adds only ever wait out the remainder of an
    // already-running creation, never start a second one.
    private val engineInitMutex = Mutex()
    private val knownTorrentIds = mutableSetOf<String>()

    // Lowercase infohashes whose metadata fetch this process has
    // already started (detail-page warming or a playback add) and
    // that have not been pruned. Concurrent because the autoplay
    // selector reads it from the UI thread while the engine adds
    // torrents on IO. A warmed torrent's metadata wait is already
    // partly or fully paid, so selection treats it as instant
    // instead of demoting it behind direct streams.
    private val metadataWarmedHashes: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    fun warmedInfoHashesSnapshot(): Set<String> = metadataWarmedHashes.toSet()

    // Per-title warmed hashes (detail-page warming knows its title;
    // the selector uses this to wait briefly for a warmed torrent
    // of *this* title instead of locking a slow direct stream
    // before the torrent answer has even landed in the pool).
    private val warmedHashesByTitle: MutableMap<String, MutableSet<String>> =
        ConcurrentHashMap<String, MutableSet<String>>()

    private fun normalizeTitleKey(titleKey: String?): String? =
        titleKey?.trim()?.lowercase()?.removePrefix("tmdb:")?.removePrefix("imdb:")
            ?.takeIf { it.isNotBlank() }

    private fun recordWarmedForTitle(titleKeys: List<String?>, canonicalHash: String) {
        titleKeys.forEach { key ->
            normalizeTitleKey(key)?.let { normalized ->
                warmedHashesByTitle
                    .computeIfAbsent(normalized) {
                        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
                    } += canonicalHash
            }
        }
    }

    // Exact-key lookup on purpose: for series the caller passes the
    // episode videoId ("tt123:1:2"), whose bucket holds only that
    // episode's warmed hashes. Falling back to the series base id
    // would arm the probe deferral with other episodes' hashes that
    // can never appear in this episode's pool.
    fun warmedInfoHashesForTitle(titleKey: String?): Set<String> =
        normalizeTitleKey(titleKey)?.let { warmedHashesByTitle[it]?.toSet() } ?: emptySet()

    // Bounded warm-metadata ledger for test-build prefetch. The
    // metadata itself stays in the engine's binary resume files --
    // already the compact form (piece hashes at 20 bytes each; a
    // 2.4 GB file with 4 MB pieces is ~12 KB of hashes), and JSON
    // would only inflate it. This JSON index (about 60 bytes per
    // entry, capped at MAX_WARMED_TORRENTS) exists only because the
    // engine exposes no list of warmed torrents: it records warmth
    // order so the oldest entries can be pruned through the
    // engine's own removeTorrent -- which drops the torrent and
    // its resume data -- keeping total storage flat however many
    // titles get warmed. Payload pieces are a separate,
    // already-capped cache (the torrent cache-size setting);
    // prefetch never prepares a stream.
    private val warmIndexLock = Any()
    private val warmIndex = LinkedHashMap<String, Long>()
    private var warmIndexLoaded = false
    private val warmIndexEntryRegex = Regex("\"h\":\"([0-9a-f]{40,64})\",\"t\":(\\d+)")

    private suspend fun recordWarmedTorrent(canonicalHash: String) {
        val pruned = mutableListOf<String>()
        synchronized(warmIndexLock) {
            val preferences = context.getSharedPreferences(WARM_INDEX_PREFS, Context.MODE_PRIVATE)
            if (!warmIndexLoaded) {
                warmIndexLoaded = true
                parseWarmIndex(preferences.getString(WARM_INDEX_KEY, null))
                    ?.let { warmIndex.putAll(it) }
            }
            warmIndex.remove(canonicalHash)
            warmIndex[canonicalHash] = System.currentTimeMillis()
            while (warmIndex.size > MAX_WARMED_TORRENTS) {
                val oldest = warmIndex.entries.first().key
                warmIndex.remove(oldest)
                pruned += oldest
            }
            val serialized = warmIndex.entries.joinToString(",", "[", "]") { (hash, warmedAtMs) ->
                "{\"h\":\"$hash\",\"t\":$warmedAtMs}"
            }
            preferences.edit().putString(WARM_INDEX_KEY, serialized).apply()
        }
        if (pruned.isNotEmpty()) {
            deleteWarmResumeFiles(pruned)
            // Prune through the engine itself: removeTorrent drops
            // the torrent from the session together with its resume
            // data. The file sweep above is only a belt-and-braces
            // pass for anything the engine leaves behind. Never
            // prune the torrent that is currently streaming.
            val activeEngine = engine
            for (hash in pruned) {
                knownTorrentIds.remove(hash)
                metadataWarmedHashes.remove(hash)
                warmedHashesByTitle.values.forEach { it.remove(hash) }
                if (activeEngine == null || hash == currentTorrentId) continue
                runCatching { activeEngine.removeTorrent(hash) }
                    .onFailure { error ->
                        Log.w(
                            TorrentDiagnosticTag,
                            "prune warmed torrent failed: ${diagnosticMessage(error.message)}"
                        )
                    }
            }
        }
    }

    private fun parseWarmIndex(serialized: String?): Map<String, Long>? {
        if (serialized.isNullOrBlank()) return null
        return warmIndexEntryRegex.findAll(serialized)
            .associate { it.groupValues[1] to (it.groupValues[2].toLongOrNull() ?: 0L) }
    }

    private fun deleteWarmResumeFiles(hashes: List<String>) {
        runCatching {
            val stateDirectory = File(context.noBackupFilesDir, "nuvio-engine/state")
            val files = stateDirectory.listFiles() ?: return
            files.filter { file ->
                val name = file.name.lowercase()
                hashes.any { name.contains(it) }
            }.forEach { it.delete() }
        }
    }

    suspend fun startStream(
        infoHash: String,
        fileIdx: Int?,
        filename: String? = null,
        trackers: List<String> = emptyList(),
        expectedSizeBytes: Long? = null
    ): String = withContext(Dispatchers.IO) {
        startMutex.withLock {
            startStreamLocked(infoHash, fileIdx, filename, trackers, expectedSizeBytes)
        }
    }

    /**
     * Test-build metadata warm-up: adds the torrent to the engine
     * without starting playback, so the engine begins fetching its
     * metadata (the multi-second step before any media flows) while
     * the user is still on the detail page. A later [startStream]
     * for the same hash reuses the torrent and its already-fetched
     * metadata. Best-effort: failures are swallowed and a later
     * start fetches metadata as usual. No-op (returns false) when
     * P2P is disabled.
     *
     * Slippage contract -- warming is strictly lower priority than
     * playback and must never fall apart the start path:
     * - It waits only briefly for [startMutex] (polling tryLock).
     *   If a playback start is in flight (it holds the mutex while
     *   awaiting metadata), warming steps aside immediately instead
     *   of delaying Play by up to a whole metadata fetch.
     * - The whole attempt, including the settings read and the
     *   engine calls, is time-boxed: a hung engine call abandons
     *   the attempt instead of stalling the caller forever.
     * - Cancellation is honoured (never swallowed as a generic
     *   failure): a superseded or timed-out attempt releases the
     *   mutex and reports false. If the native add completed just
     *   as the attempt was abandoned, a duplicate add later is
     *   harmless -- the engine resolves to the same torrent.
     *
     * Returns [TorrentPrefetchResult.WARMED] only when the torrent
     * is known to the engine (already warmed or just added),
     * [TorrentPrefetchResult.FAILED] when the attempt ran and the
     * torrent/engine actually failed, and
     * [TorrentPrefetchResult.DEFERRED] when the attempt never ran
     * (lock busy / time box while waiting) so the caller retries
     * later instead of blacklisting the torrent.
     */
    suspend fun prefetchMetadata(
        infoHash: String,
        trackers: List<String> = emptyList(),
        titleKeys: List<String?> = emptyList()
    ): TorrentPrefetchResult =
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(PREFETCH_TOTAL_TIMEOUT_MS) {
                if (!torrentSettings.settings.first().p2pEnabled) {
                    return@withTimeoutOrNull TorrentPrefetchResult.FAILED
                }
                // Brief tryLock poll instead of a timed lock(): a
                // timeout landing exactly as the lock is granted
                // could otherwise leak the held mutex. Polling
                // either acquires cleanly or never holds anything.
                var acquired = false
                val deadline = SystemClock.uptimeMillis() + PREFETCH_LOCK_TIMEOUT_MS
                while (!acquired && SystemClock.uptimeMillis() < deadline) {
                    acquired = startMutex.tryLock()
                    if (!acquired) delay(PREFETCH_LOCK_POLL_MS)
                }
                // Still busy after the poll (a playback start or the
                // engine creation holds the lock): DEFERRED, retry on
                // a later emission -- never blacklist for contention.
                if (!acquired) {
                    SessionRecorder.log("warm", "hash=${infoHash.take(8)} result=DEFERRED lock_busy")
                    return@withTimeoutOrNull TorrentPrefetchResult.DEFERRED
                }
                try {
                    val canonicalHash = canonicalInfoHash(infoHash)
                    if (canonicalHash in knownTorrentIds) {
                        metadataWarmedHashes += canonicalHash
                        recordWarmedForTitle(titleKeys, canonicalHash)
                        recordWarmedTorrent(canonicalHash)
                        SessionRecorder.log("warm", "hash=${canonicalHash.take(8)} result=WARMED cached")
                        return@withTimeoutOrNull TorrentPrefetchResult.WARMED
                    }
                    val magnetUri = buildMagnetUri(
                        canonicalHash,
                        (DefaultTorrentTrackers + trackers).distinct()
                    )
                    val resolvedEngine = ensureEngine()
                    knownTorrentIds += resolvedEngine.addMagnet(magnetUri)
                    metadataWarmedHashes += canonicalHash
                    recordWarmedForTitle(titleKeys, canonicalHash)
                    recordWarmedTorrent(canonicalHash)
                    Log.d(
                        TorrentDiagnosticTag,
                        "prefetch metadata torrent=${diagnosticId(canonicalHash)}"
                    )
                    SessionRecorder.log("warm", "hash=${canonicalHash.take(8)} result=WARMED added")
                    TorrentPrefetchResult.WARMED
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Log.w(
                        TorrentDiagnosticTag,
                        "prefetch metadata failed: ${diagnosticMessage(error.message)}"
                    )
                    SessionRecorder.log(
                        "warm",
                        "hash=${canonicalInfoHash(infoHash)?.take(8) ?: "?"} " +
                            "result=FAILED ${error.javaClass.simpleName}"
                    )
                    TorrentPrefetchResult.FAILED
                } finally {
                    startMutex.unlock()
                }
                // Whole-attempt time box expired (waiting on engine
                // creation or a hung add): DEFERRED, not FAILED --
                // nothing proved the torrent bad; retry later.
            } ?: TorrentPrefetchResult.DEFERRED
        }

    /**
     * Starts engine creation in the background (detail-page open in
     * the test build) so the slow native create() overlaps browsing
     * and addon answers instead of landing in the first torrent
     * Play. Creation is serialized on engineInitMutex inside
     * ensureEngine(); this never takes the playback start mutex, so
     * Play/warming are never blocked by the warm-up itself beyond
     * the unavoidable wait for the shared creation to finish.
     * Best-effort; no-op when P2P is disabled; downloads nothing.
     */
    suspend fun warmUpEngine() {
        withContext(Dispatchers.IO) {
            try {
                if (!torrentSettings.settings.first().p2pEnabled) return@withContext
                ensureEngine()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                // Engine creation can also fail with LinkageError if
                // the native lib fails to load on a device: warm-up
                // is best-effort background work and must never
                // crash app startup/detail browsing for it.
                Log.w(TAG, "torrent engine warm-up failed: ${diagnosticMessage(error.message)}")
            }
        }
    }

    suspend fun clearCache(): TorrentCacheClearResult = withContext(Dispatchers.IO) {
        startMutex.withLock {
            check(_state.value !is TorrentState.Streaming && _state.value !is TorrentState.Connecting) {
                "Torrent cache cannot be cleared during active playback"
            }
            _cacheState.value = _cacheState.value.copy(isClearing = true)
            try {
                val activeEngine = ensureEngine()
                val before = activeEngine.stats.value
                activeEngine.reclaimDiskCache(0L)
                delay(SAMPLE_INTERVAL_MS + 100L)
                val after = activeEngine.stats.value
                updateCacheState(after.diskCacheUsedBytes, after.diskCacheProtectedBytes)
                TorrentCacheClearResult(
                    reclaimedBytes = (after.diskCacheReclaimedBytes - before.diskCacheReclaimedBytes)
                        .coerceAtLeast(0L),
                    remainingBytes = after.diskCacheUsedBytes,
                    protectedBytes = after.diskCacheProtectedBytes
                )
            } finally {
                _cacheState.value = _cacheState.value.copy(isClearing = false)
            }
        }
    }

    fun stopStream() {
        scheduleStop(shutdownEngine = false)
    }

    fun shutdown() {
        scheduleStop(shutdownEngine = true)
    }

    private suspend fun startStreamLocked(
        infoHash: String,
        fileIdx: Int?,
        filename: String?,
        trackers: List<String>,
        expectedSizeBytes: Long?
    ): String {
        val startedAtMs = SystemClock.elapsedRealtime()
        val phase = AtomicReference("stop_previous")
        Log.i(
            TorrentDiagnosticTag,
            "start phase=accepted hash=${diagnosticId(infoHash)} fileIndex=${fileIdx ?: -1} " +
                "filenameHint=${!filename.isNullOrBlank()} requestTrackers=${trackers.size}"
        )
        stopStreamNow(shutdownEngine = false)
        val generation = beginStreamGeneration()

        var activeEngine: NuvioEngine? = null
        var preparedStream: NuvioStream? = null
        var attached = false
        var startupStatsJob: Job? = null
        return try {
            phase.set("ensure_engine")
            val magnetUri = buildMagnetUri(infoHash, (DefaultTorrentTrackers + trackers).distinct())
            val resolvedEngine = ensureEngine()
            activeEngine = resolvedEngine
            val payloadDownloadBaseline = resolvedEngine.stats.value.totalPayloadDownloadBytes
            ensureCurrentGeneration(generation)
            startupStatsJob = startStartupStatsPolling(resolvedEngine, generation, phase)

            phase.set("add_magnet")
            val canonicalHash = canonicalInfoHash(infoHash)
            val reusedTorrent = canonicalHash in knownTorrentIds
            val torrentId = if (reusedTorrent) {
                canonicalHash
            } else {
                resolvedEngine.addMagnet(magnetUri).also { knownTorrentIds += it }
            }
            metadataWarmedHashes += canonicalHash
            ensureCurrentGeneration(generation)
            logPhase(startedAtMs, phase.get(), "torrent=${diagnosticId(torrentId)} cached=$reusedTorrent")

            phase.set("prepare_stream")
            val stream = resolvedEngine.prepareStream(
                torrentId = torrentId,
                fileIndex = fileIdx,
                filenameHint = filename
            )
            preparedStream = stream
            logPhase(
                startedAtMs,
                phase.get(),
                "stream=${diagnosticId(stream.id)} selectedFile=${stream.fileIndex} fileBytes=${stream.fileSize}"
            )
            // Test build: the engine sometimes selects a different
            // file in the torrent than the picked stream (wrong
            // episode extra, trailer reel) -- its size then differs
            // wildly from the advertised stream size. Fail the start
            // so fallback moves on instead of playing the wrong
            // file for minutes.
            if (
                BuildConfig.IS_TEST_BUILD &&
                expectedSizeBytes != null && expectedSizeBytes > 0L && stream.fileSize > 0L
            ) {
                val ratio = stream.fileSize.toDouble() / expectedSizeBytes.toDouble()
                if (ratio < 0.7 || ratio > 1.43) {
                    SessionRecorder.log(
                        "torrent",
                        "wrong_file selectedFile=${stream.fileIndex} fileBytes=${stream.fileSize} " +
                            "expectedBytes=$expectedSizeBytes hash=${diagnosticId(infoHash)}"
                    )
                    throw IllegalStateException(
                        "Engine selected a different torrent file than the picked stream"
                    )
                }
            }
            currentCoroutineContext().ensureActive()

            phase.set("attach_route")
            if (!attachStreamIfCurrent(generation, torrentId, stream.id)) {
                withContext(NonCancellable) { stopPreparedStream(resolvedEngine, stream.id) }
                preparedStream = null
                throw CancellationException("Torrent stream start was cancelled")
            }
            attached = true

            startStatsPolling(resolvedEngine, stream, generation, payloadDownloadBaseline)
            val initial = resolvedEngine.stats.value
            val published = publishStreamingIfCurrent(
                generation = generation,
                state = TorrentState.Streaming(
                    localUrl = stream.url,
                    downloadSpeed = initial.downloadRateBytesPerSecond,
                    uploadSpeed = initial.uploadRateBytesPerSecond,
                    peers = initial.connectedPeers,
                    seeds = initial.connectedSeeds,
                    bufferProgress = 0f,
                    totalProgress = 0f,
                    downloadedBytes = (initial.totalPayloadDownloadBytes - payloadDownloadBaseline)
                        .coerceAtLeast(0L)
                )
            )
            if (!published) {
                throw CancellationException("Torrent stream start was cancelled")
            }
            logPhase(startedAtMs, "route_ready", "generation=$generation")
            stream.url
        } catch (cancellation: CancellationException) {
            Log.w(TorrentDiagnosticTag, "start phase=${phase.get()} cancelled elapsedMs=${elapsedSince(startedAtMs)}")
            withContext(NonCancellable) {
                cleanupFailedStart(generation, activeEngine, preparedStream, attached, TorrentState.Idle)
            }
            throw cancellation
        } catch (error: Exception) {
            Log.e(
                TorrentDiagnosticTag,
                "start phase=${phase.get()} failed elapsedMs=${elapsedSince(startedAtMs)} " +
                    "error=${diagnosticMessage(error.message)}",
                error
            )
            val terminalState = TorrentState.Error(error.message ?: unknownErrorMessage())
            withContext(NonCancellable) {
                cleanupFailedStart(generation, activeEngine, preparedStream, attached, terminalState)
            }
            throw error
        } finally {
            startupStatsJob?.cancel()
        }
    }

    private fun scheduleStop(shutdownEngine: Boolean) {
        val detached = detachActiveStream()
        val previousCleanup = cleanupJob
        cleanupJob = scope.launch {
            previousCleanup?.join()
            cleanupDetachedStream(detached, shutdownEngine)
        }
    }

    private suspend fun stopStreamNow(shutdownEngine: Boolean) {
        cleanupJob?.join()
        cleanupDetachedStream(detachActiveStream(), shutdownEngine)
    }

    private fun detachActiveStream(): DetachedStream {
        val detached: Pair<DetachedStream, Job?> = synchronized(lifecycleLock) {
            streamGeneration += 1
            val value = DetachedStream(engine = engine, streamId = currentStreamId)
            val job = statsJob
            currentTorrentId = null
            currentStreamId = null
            statsJob = null
            _state.value = TorrentState.Idle
            value to job
        }
        detached.second?.cancel()
        return detached.first
    }

    private fun detachGenerationIfCurrent(
        generation: Long,
        terminalState: TorrentState
    ): DetachedStream? {
        val detached: Pair<DetachedStream, Job?>? = synchronized(lifecycleLock) {
            if (streamGeneration != generation) return@synchronized null
            streamGeneration += 1
            val value = DetachedStream(engine = engine, streamId = currentStreamId)
            val job = statsJob
            currentTorrentId = null
            currentStreamId = null
            statsJob = null
            _state.value = terminalState
            value to job
        }
        detached?.second?.cancel()
        return detached?.first
    }

    private suspend fun cleanupDetachedStream(detached: DetachedStream, shutdownEngine: Boolean) {
        detached.streamId?.let { streamId -> stopPreparedStream(detached.engine, streamId) }
        if (shutdownEngine) {
            closeEngine(detached.engine)
        }
    }

    private suspend fun cleanupFailedStart(
        generation: Long,
        activeEngine: NuvioEngine?,
        preparedStream: NuvioStream?,
        attached: Boolean,
        terminalState: TorrentState
    ) {
        if (attached) {
            detachGenerationIfCurrent(generation, terminalState)?.let { detached ->
                cleanupDetachedStream(detached, shutdownEngine = false)
            }
        } else {
            preparedStream?.let { stream -> stopPreparedStream(activeEngine, stream.id) }
            detachGenerationIfCurrent(generation, terminalState)
        }
    }

    private suspend fun stopPreparedStream(activeEngine: NuvioEngine?, streamId: String) {
        try {
            activeEngine?.stopStream(streamId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Log.w(TAG, "Error stopping Nuvio Engine stream route", error)
        }
    }

    private suspend fun ensureEngine(): NuvioEngine {
        val settings = torrentSettings.settings.first()
        val configurationKey = EngineConfigurationKey(
            uploadEnabled = settings.enableUpload,
            torrentProfile = settings.torrentProfile,
            cacheSize = settings.cacheSize
        )
        // Fast path (lock-free read): the common case once the
        // engine exists -- playback and warming never queue here.
        engine?.takeIf { engineConfigurationKey == configurationKey }?.let { return it }

        return engineInitMutex.withLock {
            // Re-check under the lock: a warm-up or another warming
            // add may have created the engine while we waited.
            // Creation happens exactly once per configuration.
            engine?.takeIf { engineConfigurationKey == configurationKey }
                ?.let { return@withLock it }

            closeEngine(engine)
            currentCoroutineContext().ensureActive()
            val stateDirectory = File(context.noBackupFilesDir, "nuvio-engine/state")
            val cacheDirectory = File(context.cacheDir, "nuvio-engine")
            check(stateDirectory.mkdirs() || stateDirectory.isDirectory) {
                "Could not create the Nuvio Engine state directory"
            }
            check(cacheDirectory.mkdirs() || cacheDirectory.isDirectory) {
                "Could not create the Nuvio Engine cache directory"
            }
            migrateNestedPayloadDirectory(cacheDirectory)
            val engineCreateStartedAtMs = android.os.SystemClock.elapsedRealtime()
            NuvioEngine.create(
                buildTorrentEngineConfig(
                    stateDirectory = stateDirectory,
                    cacheDirectory = cacheDirectory,
                    uploadEnabled = configurationKey.uploadEnabled,
                    torrentProfile = configurationKey.torrentProfile,
                    cacheSize = configurationKey.cacheSize,
                    memoryStorageCapacityBytes = memoryStorageCapacityBytes()
                )
            ).also { created ->
                engine = created
                engineConfigurationKey = configurationKey
                observeEngineEvents(created)
                Log.i(TAG, "Using Nuvio Engine ${NuvioEngine.version} (${NuvioEngine.protocolBackendVersion})")
                SessionRecorder.log(
                    "engine",
                    "created version=${NuvioEngine.version} " +
                        "create_ms=${android.os.SystemClock.elapsedRealtime() - engineCreateStartedAtMs}"
                )
            }
        }
    }

    private fun memoryStorageCapacityBytes(): Long {
        val activityManager = context.getSystemService(ActivityManager::class.java)
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)
        return torrentMemoryStorageCapacityBytes(
            totalMemoryBytes = memoryInfo.totalMem,
            lowRamDevice = activityManager?.isLowRamDevice ?: true
        )
    }

    private suspend fun closeEngine(target: NuvioEngine?) {
        if (target == null) return
        if (engine === target) {
            engineEventsJob?.cancel()
            engineEventsJob = null
            engine = null
            engineConfigurationKey = null
            knownTorrentIds.clear()
            metadataWarmedHashes.clear()
            warmedHashesByTitle.clear()
        }
        withContext(NonCancellable) {
            try {
                target.shutdown()
            } catch (error: Exception) {
                Log.w(TAG, "Error shutting down Nuvio Engine", error)
            }
            if (engine == null) {
                refreshCacheStateFromDisk()
            }
        }
    }

    private fun refreshCacheStateFromDisk() {
        try {
            updateCacheState(measureTorrentPayloadBytes(File(context.cacheDir, "nuvio-engine")), 0L)
        } catch (error: Exception) {
            Log.w(TAG, "Could not measure the torrent cache", error)
        }
    }

    private fun observeEngineEvents(activeEngine: NuvioEngine) {
        engineEventsJob?.cancel()
        engineEventsJob = scope.launch {
            launch {
                activeEngine.stats.collect { stats ->
                    if (engine === activeEngine) {
                        updateCacheState(stats.diskCacheUsedBytes, stats.diskCacheProtectedBytes)
                    }
                }
            }
            activeEngine.events.collect { event ->
                Log.i(
                    TorrentDiagnosticTag,
                    "event type=${event.type} requestId=${event.requestId} torrent=${diagnosticId(event.torrentId)} " +
                        "stream=${diagnosticId(event.streamId)} message=${diagnosticMessage(event.message)}"
                )
                if (engine !== activeEngine) return@collect
                when (event.type) {
                    NuvioEventType.TorrentError -> synchronized(lifecycleLock) {
                        if (engine !== activeEngine) return@synchronized
                        val error = unexpectedTorrentError(
                            eventTorrentId = event.torrentId,
                            currentTorrentId = currentTorrentId,
                            message = event.message,
                            fallbackMessage = unknownErrorMessage()
                        ) ?: return@synchronized
                        streamGeneration += 1
                        statsJob?.cancel()
                        statsJob = null
                        _state.value = error
                    }
                    NuvioEventType.StreamStopped -> synchronized(lifecycleLock) {
                        if (engine !== activeEngine) return@synchronized
                        val error = unexpectedStreamStopError(
                            requestId = event.requestId,
                            eventStreamId = event.streamId,
                            currentStreamId = currentStreamId,
                            message = event.message,
                            fallbackMessage = unknownErrorMessage()
                        ) ?: return@synchronized
                        streamGeneration += 1
                        currentTorrentId = null
                        currentStreamId = null
                        statsJob?.cancel()
                        statsJob = null
                        _state.value = error
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun startStatsPolling(
        activeEngine: NuvioEngine,
        stream: NuvioStream,
        generation: Long,
        payloadDownloadBaseline: Long
    ) {
        statsJob?.cancel()
        statsJob = scope.launch {
            var nextSampleAtMs = 0L
            while (isActive) {
                if (!isCurrentGeneration(generation)) return@launch
                if (_state.value is TorrentState.Streaming) {
                    val route = try {
                        activeEngine.currentStreamStats(stream.id)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Exception) {
                        Log.w(TAG, "Error sampling Nuvio Engine stream progress", error)
                        null
                    }
                    val aggregate = activeEngine.stats.value
                    val nowMs = SystemClock.elapsedRealtime()
                    if (nowMs >= nextSampleAtMs) {
                        nextSampleAtMs = nowMs + SAMPLE_INTERVAL_MS
                        Log.i(
                            TorrentDiagnosticTag,
                            "sample stream=${diagnosticId(stream.id)} ${aggregate.diagnosticSummary()} " +
                                route.diagnosticSummary()
                        )
                    }
                    updateStreamingIfCurrent(generation) { latest ->
                        latest.copy(
                            downloadSpeed = aggregate.downloadRateBytesPerSecond,
                            uploadSpeed = aggregate.uploadRateBytesPerSecond,
                            peers = aggregate.connectedPeers,
                            seeds = aggregate.connectedSeeds,
                            bufferProgress = route?.bufferProgress ?: latest.bufferProgress,
                            totalProgress = route?.fileProgress ?: latest.totalProgress,
                            downloadedBytes = (aggregate.totalPayloadDownloadBytes - payloadDownloadBaseline)
                                .coerceAtLeast(0L),
                            verifiedBytes = route?.verifiedFileBytes ?: latest.verifiedBytes,
                            deliveredBytes = route?.deliveredBytes ?: latest.deliveredBytes
                        )
                    }
                }
                delay(STATS_INTERVAL_MS)
            }
        }
    }

    private fun startStartupStatsPolling(
        activeEngine: NuvioEngine,
        generation: Long,
        phase: AtomicReference<String>
    ): Job = scope.launch {
        while (isActive) {
            val aggregate = activeEngine.stats.value
            updateConnectingIfCurrent(
                generation = generation,
                state = TorrentState.Connecting(
                    phase = phase.get(),
                    downloadSpeed = aggregate.downloadRateBytesPerSecond,
                    uploadSpeed = aggregate.uploadRateBytesPerSecond,
                    peers = aggregate.connectedPeers,
                    seeds = aggregate.connectedSeeds
                )
            )
            Log.i(TorrentDiagnosticTag, "startupSample phase=${phase.get()} ${aggregate.diagnosticSummary()}")
            delay(SAMPLE_INTERVAL_MS)
        }
    }

    private fun updateCacheState(usedBytes: Long, protectedBytes: Long) {
        _cacheState.value = _cacheState.value.copy(
            usedBytes = usedBytes,
            protectedBytes = protectedBytes,
            hasMeasurement = true
        )
    }

    private fun beginStreamGeneration(): Long = synchronized(lifecycleLock) {
        streamGeneration += 1
        _state.value = TorrentState.Connecting()
        streamGeneration
    }

    private fun updateConnectingIfCurrent(generation: Long, state: TorrentState.Connecting) =
        synchronized(lifecycleLock) {
            if (streamGeneration == generation && _state.value is TorrentState.Connecting) {
                _state.value = state
            }
        }

    private fun attachStreamIfCurrent(
        generation: Long,
        torrentId: String,
        streamId: String
    ): Boolean = synchronized(lifecycleLock) {
        if (streamGeneration != generation) return@synchronized false
        currentTorrentId = torrentId
        currentStreamId = streamId
        true
    }

    private fun publishStreamingIfCurrent(
        generation: Long,
        state: TorrentState.Streaming
    ): Boolean = synchronized(lifecycleLock) {
        if (streamGeneration != generation || currentStreamId == null) return@synchronized false
        _state.value = state
        true
    }

    private fun updateStreamingIfCurrent(
        generation: Long,
        update: (TorrentState.Streaming) -> TorrentState.Streaming
    ) = synchronized(lifecycleLock) {
        if (streamGeneration != generation) return@synchronized
        val current = _state.value as? TorrentState.Streaming ?: return@synchronized
        _state.value = update(current)
    }

    private fun isCurrentGeneration(generation: Long): Boolean =
        synchronized(lifecycleLock) { streamGeneration == generation }

    private fun ensureCurrentGeneration(generation: Long) {
        if (!isCurrentGeneration(generation)) {
            throw CancellationException("Torrent stream start was cancelled")
        }
    }

    private fun unknownErrorMessage(): String = context.getString(R.string.error_unknown)

    private fun logPhase(startedAtMs: Long, phase: String, detail: String) {
        Log.i(TorrentDiagnosticTag, "start phase=$phase complete elapsedMs=${elapsedSince(startedAtMs)} $detail")
        SessionRecorder.log("torrent", "phase=$phase elapsedMs=${elapsedSince(startedAtMs)} $detail")
    }

    private fun elapsedSince(startedAtMs: Long): Long =
        (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(0L)
}
