package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.domain.model.Stream
import kotlin.coroutines.resume
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response

private const val RACERS = 3
private const val RACE_TIMEOUT_MS = 3_000L
private const val PROBE_BYTES = 256L * 1024L

/**
 * Asks the best few direct links for their first small piece at once and returns whichever
 * delivers it first; the others are dropped there. Null when there is nothing to compare or
 * none answers in time.
 */
internal suspend fun fastestStream(ranked: List<Stream>): Stream? {
    val racers = ranked.filter { it.url?.startsWith("http", ignoreCase = true) == true }
        .distinctBy { it.url }
        .take(RACERS)
    if (racers.size < 2) return null
    return withTimeoutOrNull(RACE_TIMEOUT_MS) {
        coroutineScope {
            val answers = Channel<Stream?>(racers.size)
            val jobs = racers.map { stream -> launch { answers.send(stream.takeIf { delivers(it) }) } }
            var winner: Stream? = null
            var pending = racers.size
            while (winner == null && pending-- > 0) winner = answers.receive()
            jobs.forEach { it.cancel() }
            winner
        }
    }
}

private suspend fun delivers(stream: Stream): Boolean = try {
    val request = PlayerMediaSourceFactory.normalizePlaybackRequest(
        stream.url.orEmpty(),
        PlayerMediaSourceFactory.sanitizeHeaders(stream.behaviorHints?.proxyHeaders?.request)
    )
    val builder = Request.Builder()
        .url(request.url)
        .header("User-Agent", PlayerMediaSourceFactory.DEFAULT_USER_AGENT)
        .header("Range", "bytes=0-${PROBE_BYTES - 1}")
    request.headers.forEach { (name, value) -> builder.header(name, value) }
    suspendCancellableCoroutine { continuation ->
        val call = PlayerPlaybackNetworking.playbackHttpClient.newCall(builder.build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: java.io.IOException) {
                if (continuation.isActive) continuation.resume(false)
            }

            override fun onResponse(call: Call, response: Response) {
                val delivered = runCatching {
                    response.use {
                        val type = it.header("Content-Type").orEmpty()
                        // A web page in place of media is a dead link.
                        it.isSuccessful && !type.startsWith("text/html") &&
                            it.body?.source()?.request(PROBE_BYTES) == true
                    }
                }.getOrDefault(false)
                if (continuation.isActive) continuation.resume(delivered)
            }
        })
    }
} catch (error: IllegalArgumentException) {
    false
}
