package com.nuvio.tv.ui.screens.player

import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.network.NetworkResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val FROZEN_AFTER_MS = 8_000L
private const val SHORTEST_ACCEPTED_SHARE = 0.5

/** What the guards know about the stream playing now. */
internal class PhoneStreamHealth {
    var url: String = ""
    var lengthChecked = false
    var frames = -1
    var framesChangedAtMs = 0L
    var positionAtChangeMs = 0L
    var nudged = false
}

/**
 * Mobile app: leaves a file far shorter than the title (a clip uploaded as the
 * movie), and recovers a picture that stays frozen while the time keeps running.
 */
internal fun PlayerRuntimeController.checkPhoneStreamHealth(player: Player, positionMs: Long, durationMs: Long) {
    if (!BuildConfig.IS_PHONE_BUILD || !hasRenderedFirstFrame) return
    val health = phoneStreamHealth
    if (health.url != currentStreamUrl) {
        health.url = currentStreamUrl
        health.lengthChecked = false
        health.frames = -1
        health.nudged = false
    }
    if (!health.lengthChecked && durationMs > 0L && !player.isCurrentMediaItemLive) {
        health.lengthChecked = true
        checkPhoneStreamLength(health.url, durationMs)
    }
    watchForFrozenPicture(player, positionMs, health)
}

private fun PlayerRuntimeController.watchForFrozenPicture(player: Player, positionMs: Long, health: PhoneStreamHealth) {
    val exo = player as? ExoPlayer
    val counters = exo?.videoDecoderCounters
    // Tunneled playback does not count frames, and nothing is drawn in the background.
    if (exo == null || counters == null || exo.videoFormat == null || !player.isPlaying || isInBackground ||
        _uiState.value.tunnelingEnabled
    ) {
        health.frames = -1
        return
    }
    counters.ensureUpdated()
    val frames = counters.renderedOutputBufferCount
    val now = SystemClock.elapsedRealtime()
    if (frames != health.frames || positionMs < health.positionAtChangeMs) {
        health.frames = frames
        health.framesChangedAtMs = now
        health.positionAtChangeMs = positionMs
        return
    }
    if (now - health.framesChangedAtMs < FROZEN_AFTER_MS ||
        positionMs - health.positionAtChangeMs < FROZEN_AFTER_MS / 2
    ) return
    health.frames = -1
    if (!health.nudged) {
        // A fresh seek restarts a stuck decoder; a second freeze means the file itself.
        health.nudged = true
        Log.w(PlayerRuntimeController.TAG, "Picture frozen while playing, seeking to restart it")
        player.seekTo(positionMs + 1_000L)
    } else {
        leaveBadStream("The picture froze. Trying another stream.")
    }
}

private fun PlayerRuntimeController.checkPhoneStreamLength(url: String, durationMs: Long) {
    scope.launch {
        val expectedMinutes = expectedTitleMinutes() ?: return@launch
        if (currentStreamUrl != url) return@launch
        if (durationMs >= expectedMinutes * 60_000L * SHORTEST_ACCEPTED_SHARE) return@launch
        leaveBadStream("That stream is only ${durationMs / 60_000L} minutes long. Trying another.")
    }
}

private suspend fun PlayerRuntimeController.expectedTitleMinutes(): Int? {
    val videoId = currentVideoId
    if (currentSeason != null || currentEpisode != null) {
        return _uiState.value.episodes.firstOrNull { it.id == videoId }?.runtime?.takeIf { it > 0 }
    }
    val type = contentType?.takeIf { it.equals("movie", ignoreCase = true) } ?: return null
    val id = contentId?.takeIf { it.isNotBlank() } ?: videoId ?: return null
    val meta = metaRepository.getCachedMeta(type, id) ?: runCatching {
        (metaRepository.getMetaFromAllAddons(type = type, id = id)
            .first { it !is NetworkResult.Loading } as? NetworkResult.Success)?.data
    }.getOrNull()
    return meta?.runtime?.let(::parseRuntimeMinutes)
}

private fun parseRuntimeMinutes(runtime: String): Int? {
    val hours = Regex("""(\d+)\s*h""").find(runtime)?.groupValues?.get(1)?.toIntOrNull()
    val minutes = if (hours != null) {
        Regex("""h\D*(\d+)""").find(runtime)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    } else {
        Regex("""\d+""").find(runtime)?.value?.toIntOrNull() ?: return null
    }
    return ((hours ?: 0) * 60 + minutes).takeIf { it > 0 }
}

private fun PlayerRuntimeController.leaveBadStream(message: String) {
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    // Not to be reused the next time this title is played.
    streamCacheKey?.let { key -> scope.launch { streamLinkCacheDataStore.remove(key) } }
    if (!tryFallbackToNextSourceAfterError(message, force = true)) {
        Log.w(PlayerRuntimeController.TAG, "No other source to move to: $message")
    }
}
