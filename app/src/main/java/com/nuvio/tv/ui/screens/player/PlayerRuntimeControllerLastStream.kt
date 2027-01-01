package com.nuvio.tv.ui.screens.player

import android.util.Log
import android.widget.Toast
import com.nuvio.tv.R
import com.nuvio.tv.data.local.LastPlayedStream
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.data.repository.parseContentIds
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Forget the remembered stream for the current title (the dustbin next
 * to the source pill): the next play from the movie page or Continue
 * Watching runs a fresh search instead of replaying the same server's
 * stream from memory.
 */
internal fun PlayerRuntimeController.forgetRememberedStreamForCurrent() {
    val contentKey = contentId?.takeIf { it.isNotBlank() } ?: return
    val videoKey = currentVideoId?.takeIf { it.isNotBlank() } ?: return
    scope.launch {
        lastPlayedStreamStore.clear(contentKey, videoKey)
    }
}

/**
 * Dustbin next to the source pill: forget the remembered stream AND
 * skip the currently playing source for this session only — auto
 * selection (regex/caps/ranking, servers included) picks the next
 * best source, never this one again in this session. The source is
 * not removed from the app. When no other source exists, playback
 * of the current stream simply continues.
 */
internal fun PlayerRuntimeController.skipCurrentSourceForSession() {
    forgetRememberedStreamForCurrent()
    val failedUrl = currentStreamUrl
    if (failedUrl.isBlank() || sourceFallbackJob?.isActive == true) return
    val videoKey = (currentVideoId ?: contentId)?.takeIf { it.isNotBlank() } ?: return
    sessionExcludedSourceKeys += "$videoKey|url:$failedUrl"
    autoSelectedSourceUrl = failedUrl
    sourceFallbackAttempts = 0
    val started = tryFallbackToNextSourceAfterError(
        errorMessage = context.getString(R.string.player_loading_buffering),
        force = true,
        userRequested = true,
        onExhausted = {
            _uiState.update {
                it.copy(error = null, showLoadingOverlay = false, showPauseOverlay = false)
            }
            Toast.makeText(context, R.string.player_no_other_source_found, Toast.LENGTH_SHORT).show()
        }
    )
    if (!started) {
        Toast.makeText(context, R.string.player_no_other_source_found, Toast.LENGTH_SHORT).show()
    }
}

/**
 * Remember the exact stream now playing for this video — URL, headers and
 * playback hints included — so a later resume (Continue Watching / detail)
 * can replay it immediately instead of searching every server and plugin
 * again and hoping a name still matches.
 */
internal fun PlayerRuntimeController.rememberLastPlayedStream(
    addonName: String?,
    streamName: String?,
    streamDescription: String?,
    infoHash: String?,
    fileIdx: Int?,
    streamUrl: String? = null,
    headersJson: String? = null,
    sourcesJson: String? = null,
    bingeGroup: String? = null,
    filename: String? = null,
    videoHash: String? = null,
    videoSize: Long? = null,
    clearKeys: String? = null,
    streamType: String? = null,
    pluginSourceName: String? = null,
    addonLogo: String? = null
) {
    val contentKey = contentId?.takeIf { it.isNotBlank() } ?: return
    val videoKey = currentVideoId?.takeIf { it.isNotBlank() } ?: return
    if (addonName.isNullOrBlank()) return
    scope.launch {
        val addonBaseUrl = runCatching { streamAddonsFor(videoKey) }
            .getOrDefault(emptyList())
            .firstOrNull { it.displayName.equals(addonName, true) || it.name.equals(addonName, true) }
            ?.baseUrl
        val remembered = LastPlayedStream(
            addonName = addonName,
            addonBaseUrl = addonBaseUrl,
            streamName = streamName,
            streamDescription = streamDescription,
            infoHash = infoHash,
            fileIdx = fileIdx,
            streamUrl = streamUrl?.takeIf { it.isNotBlank() },
            headersJson = headersJson?.takeIf { it.isNotBlank() },
            sourcesJson = sourcesJson?.takeIf { it.isNotBlank() },
            bingeGroup = bingeGroup,
            filename = filename,
            videoHash = videoHash,
            videoSize = videoSize,
            clearKeys = clearKeys,
            streamType = streamType,
            pluginSourceName = pluginSourceName,
            addonLogo = addonLogo
        )
        val saved = runCatching { lastPlayedStreamStore.save(contentKey, videoKey, remembered) }
        // Continue Watching rows carry the provider-normalized content id (a
        // tracking provider may resolve tmdb:... into its own id space), so
        // also remember the stream under that id — otherwise resume after an
        // app restart can no longer find the memory and falls back to search.
        runCatching {
            watchProgressRepository.normalizeParentContentId(contentKey, videoKey, profileId)
        }.getOrDefault(contentKey).takeIf { it != contentKey }?.let { normalizedKey ->
            runCatching { lastPlayedStreamStore.save(normalizedKey, videoKey, remembered) }
            // For movies the video id IS the content id, so provider
            // normalization rewrites the video key as well — Continue
            // Watching then looks up (normalized, normalized) and missed
            // every movie memory. (Series worked because episode ids are
            // never normalized.) Remember that combination too.
            if (videoKey == contentKey) {
                runCatching { lastPlayedStreamStore.save(normalizedKey, normalizedKey, remembered) }
            }
        }
        // Bridge id spaces: captures made from TMDB rows carry tmdb:N ids
        // while Continue Watching progress (Trakt) carries tt ids (and
        // vice versa). Resolve the alternate space via TMDB and remember
        // under it too, so detail-page and CW lookups both hit.
        runCatching {
            val parsedContent = parseContentIds(contentKey)
            val parsedVideo = parseContentIds(videoKey)
            val imdbId = parsedContent.imdb ?: parsedVideo.imdb
            val tmdbId = parsedContent.tmdb ?: parsedVideo.tmdb
            val mediaKind = contentType?.takeIf { it.isNotBlank() } ?: "movie"
            val altContentIds = buildSet {
                if (imdbId != null) {
                    tmdbService.ensureTmdbId(imdbId, mediaKind)?.let { numeric ->
                        add("tmdb:$numeric")
                        add(numeric)
                    }
                }
                if (tmdbId != null) {
                    tmdbService.tmdbToImdb(tmdbId, mediaKind)?.let { add(it) }
                }
            }
            altContentIds.forEach { alt ->
                val altVideo = if (videoKey == contentKey) alt else videoKey
                runCatching { lastPlayedStreamStore.save(alt, altVideo, remembered) }
            }
        }
        Log.d(
            "NuvioLastStream",
            "capture content=$contentKey video=$videoKey addon=$addonName " +
                "hasUrl=${remembered.streamUrl != null} hasBaseUrl=${addonBaseUrl != null} " +
                "infoHash=${infoHash != null} saved=${saved.isSuccess}"
        )
    }
}

/** Capture from a live [Stream] object (authoritative identity + URL + headers). */
internal fun PlayerRuntimeController.rememberStreamObject(stream: Stream) {
    rememberLastPlayedStream(
        addonName = stream.addonName,
        streamName = stream.name,
        streamDescription = stream.description,
        infoHash = stream.getEffectiveInfoHash(),
        fileIdx = stream.getEffectiveFileIdx(),
        streamUrl = stream.getStreamUrl() ?: stream.url ?: stream.externalUrl,
        headersJson = stream.behaviorHints?.proxyHeaders?.request?.let { JSONObject(it).toString() },
        sourcesJson = stream.sources?.let { JSONArray(it).toString() },
        bingeGroup = stream.behaviorHints?.bingeGroup,
        filename = stream.behaviorHints?.filename,
        videoHash = stream.behaviorHints?.videoHash,
        videoSize = stream.behaviorHints?.videoSize,
        clearKeys = stream.behaviorHints?.clearKeys,
        streamType = stream.declaredType,
        pluginSourceName = stream.pluginSourceName,
        addonLogo = stream.addonLogo
    )
}
