package com.nuvio.tv.ui.screens.player

import android.util.Log
import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import com.nuvio.tv.domain.model.Stream
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response

// Test app: 1 + 2 loading. The source on screen is the only one the player opens. Behind it, the
// next two sources are checked and prepared, so a failure hands over to one known to answer.
private const val BACKUP_COUNT = 2
private const val SCREEN_HEAD_START_MS = 3_000L
private const val POLL_MS = 500L
private const val BACKUP_TIMEOUT_MS = 12_000L
private const val PROBE_BYTES = 256L * 1024L

/** A source waiting behind the one on screen. [playable] is set once it has answered. */
internal class BackupSource(val original: Stream) {
    var playable: Stream? = null
    var job: Job? = null
    val isTorrent: Boolean = original.isTorrent() && original.getStreamUrl() == null
}

internal class BackupLoaderState {
    var loop: Job? = null
    var screenStartedAtMs = 0L
    var searchedForStartAtMs = 0L
    val slots = LinkedHashMap<String, BackupSource>()
    /** Sources that did not answer in the background. They are tried last, not dropped. */
    val deadKeys = mutableSetOf<String>()

    fun clear() {
        slots.values.forEach { it.job?.cancel() }
        slots.clear()
        deadKeys.clear()
    }

    /** A torrent lookup holds the engine lock the on-screen torrent needs to start. */
    fun cancelTorrentLoads() {
        val torrents = slots.filterValues { it.isTorrent && it.playable == null }.keys.toList()
        torrents.forEach { slots.remove(it)?.job?.cancel() }
    }

    /** The first backup that has answered, taken out of its slot. */
    fun takeReady(triedKeys: Set<String>): BackupSource? {
        val key = slots.entries.firstOrNull { it.value.playable != null && it.key !in triedKeys }?.key
        return key?.let { slots.remove(it) }
    }

    /** Frees the slot of a source that is about to be tried on screen. */
    fun claim(key: String) {
        slots.remove(key)?.job?.cancel()
    }
}

/** Called for every start on screen; the loader itself runs until something plays. */
internal fun PlayerRuntimeController.ensureBackupLoader() {
    backupLoader.screenStartedAtMs = android.os.SystemClock.elapsedRealtime()
    if (backupLoader.loop?.isActive == true) return
    backupLoader.loop = scope.launch {
        while (true) {
            delay(POLL_MS)
            if (hasRenderedFirstFrame || isDesiredAudioHuntDrivingSwitches() || _uiState.value.error != null) break
            if (isTorrentStream || _uiState.value.isTorrentStream) backupLoader.cancelTorrentLoads()
            val waited = android.os.SystemClock.elapsedRealtime() - backupLoader.screenStartedAtMs
            if (isInBackground || waited < SCREEN_HEAD_START_MS) continue
            if (backupLoader.slots.size >= BACKUP_COUNT) continue
            val next = nextBackupCandidate() ?: continue
            val backup = BackupSource(next)
            val key = next.sourceFallbackKey()
            backupLoader.slots[key] = backup
            backup.job = launch {
                val playable = loadBackup(next)
                if (playable != null) {
                    backup.playable = playable
                    Log.i(PlayerRuntimeController.TAG, "Backup ready: ${next.addonName}")
                } else {
                    backupLoader.slots.remove(key)
                    backupLoader.deadKeys += key
                }
            }
        }
        // Something is playing (or switching is someone else's job): stop using the network.
        coroutineContext.cancelChildren()
        backupLoader.clear()
    }
}

private suspend fun PlayerRuntimeController.nextBackupCandidate(): Stream? {
    val videoId = currentVideoId ?: contentId ?: return null
    // Joins the shared source search once per start, so a search that found nothing is not repeated.
    if (backupLoader.searchedForStartAtMs != backupLoader.screenStartedAtMs) {
        backupLoader.searchedForStartAtMs = backupLoader.screenStartedAtMs
        loadSourceStreams(forceRefresh = false)
    }
    val settings = playerSettingsDataStore.playerSettings.first()
    val installedAddonNames = streamAddonsFor(videoId).map { it.displayName }.toSet()
    val state = _uiState.value
    val torrentAllowed = !isTorrentStream && !state.isTorrentStream &&
        backupLoader.slots.values.none { it.isTorrent }
    // Server, Usenet, YouTube and external sources start sessions or downloads: not preloaded.
    val pool = state.sourceAllStreams.filter { stream ->
        !stream.isUsenet() && stream.serverTarget == null && !stream.isExternal() &&
            stream.youTubeIdToResolve() == null &&
            (torrentAllowed || !stream.isTorrent() || stream.getStreamUrl() != null) &&
            (currentStreamUrl.isBlank() || stream.getStreamUrl() != currentStreamUrl)
    }
    return nextSourceFallbackCandidate(
        streams = pool,
        settings = settings,
        installedAddonNames = installedAddonNames,
        triedKeys = sourceFallbackTriedKeys + sessionExcludedKeysForCurrentVideo() +
            backupLoader.slots.keys + backupLoader.deadKeys,
        failedAddonName = currentAddonName,
        failedInfoHash = state.currentStreamInfoHash,
        failedStreamName = state.currentStreamName,
        originalAudioLanguage = contentLanguage,
        warmedInfoHashes = torrentService.warmedInfoHashesSnapshot()
    )
}

/** Prepares [stream] without playing it. Null when it does not answer. */
private suspend fun PlayerRuntimeController.loadBackup(stream: Stream): Stream? = try {
    withTimeoutOrNull(BACKUP_TIMEOUT_MS) {
        val playable = (directDebridResolver.resolveToPlayableStream(stream, currentSeason, currentEpisode)
            as? DirectDebridPlayableResult.Success)?.stream ?: return@withTimeoutOrNull null
        val url = playable.getStreamUrl()
        val answered = when {
            url != null && url.startsWith("http", ignoreCase = true) -> probe(url, playable)
            url == null && playable.isTorrent() -> playable.getEffectiveInfoHash()?.let { hash ->
                torrentService.prefetchMetadata(
                    infoHash = hash,
                    titleKeys = listOfNotNull(contentId, currentVideoId)
                )
            } == true
            else -> false
        }
        playable.takeIf { answered }
    }
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    Log.d(PlayerRuntimeController.TAG, "Backup did not load: ${error.javaClass.simpleName}")
    null
}

/** Asks for the first small piece only, so the source on screen keeps the bandwidth. */
private suspend fun probe(url: String, stream: Stream): Boolean {
    val request = PlayerMediaSourceFactory.normalizePlaybackRequest(
        url,
        PlayerMediaSourceFactory.sanitizeHeaders(stream.behaviorHints?.proxyHeaders?.request)
    )
    val builder = Request.Builder()
        .url(request.url)
        .header("User-Agent", PlayerMediaSourceFactory.DEFAULT_USER_AGENT)
        .header("Range", "bytes=0-${PROBE_BYTES - 1}")
    request.headers.forEach { (name, value) -> builder.header(name, value) }
    return suspendCancellableCoroutine { continuation ->
        val call = PlayerPlaybackNetworking.playbackHttpClient.newCall(builder.build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: java.io.IOException) {
                if (continuation.isActive) continuation.resume(false)
            }

            override fun onResponse(call: Call, response: Response) {
                val answered = runCatching {
                    response.use {
                        val type = it.header("Content-Type").orEmpty()
                        // A web page in place of media is a dead link.
                        it.isSuccessful && !type.startsWith("text/html") &&
                            it.body?.source()?.request(1L) == true
                    }
                }.getOrDefault(false)
                if (continuation.isActive) continuation.resume(answered)
            }
        })
    }
}
