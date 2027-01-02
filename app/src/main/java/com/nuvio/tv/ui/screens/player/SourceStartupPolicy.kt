package com.nuvio.tv.ui.screens.player

/**
 * When a source auto selection started has had enough time to show a picture. A source that is
 * still making progress is left alone up to a hard cap; a silent one is dropped sooner.
 */
internal object SourceStartupPolicy {
    private const val DIRECT_MIN_MS = 15_000L
    private const val DIRECT_IDLE_MS = 10_000L
    private const val DIRECT_CAP_MS = 60_000L
    private const val TORRENT_MIN_MS = 30_000L
    private const val TORRENT_IDLE_MS = 20_000L
    private const val TORRENT_CAP_MS = 120_000L

    fun shouldGiveUp(elapsedMs: Long, idleMs: Long, isTorrent: Boolean, configuredMs: Long): Boolean {
        val minimum = if (isTorrent) TORRENT_MIN_MS else DIRECT_MIN_MS
        val cap = maxOf(configuredMs, if (isTorrent) TORRENT_CAP_MS else DIRECT_CAP_MS)
        val idleLimit = if (isTorrent) TORRENT_IDLE_MS else DIRECT_IDLE_MS
        return elapsedMs >= cap || (elapsedMs >= minimum && idleMs >= idleLimit)
    }
}
