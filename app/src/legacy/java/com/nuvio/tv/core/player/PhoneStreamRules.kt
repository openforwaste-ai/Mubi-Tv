package com.nuvio.tv.core.player

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream

private const val BYTES_PER_MB = 1024L * 1024L
private const val MIN_MOVIE_BYTES = 500L * BYTES_PER_MB
private const val MIN_EPISODE_BYTES = 300L * BYTES_PER_MB

private val LOW_RESOLUTION = Regex("""(?i)(?<![a-z0-9])(144|240|270|288|320|360|384|400|432)p(?![a-z0-9])""")
private val PLAYABLE_RESOLUTION = Regex("""(?i)(?<![a-z0-9])(480|540|576|720|1080|1440|2160)p(?![a-z0-9])|(?<![a-z0-9])(4k|uhd)(?![a-z0-9])""")
private val TRAILER_FILE = Regex("""(?i)[-._ \[(](trailer|teaser|sample)[\])]?\.(mkv|mp4|avi|webm)$""")

/**
 * Mobile app: whether a stream may be listed or played at all. Below 480p, under
 * 500 MB (movies) or 300 MB (episodes), and trailers are refused. A stream that
 * does not state its size passes; the player checks its length once it opens.
 */
internal fun Stream.passesPhoneRules(type: String, isEpisode: Boolean): Boolean {
    val kind = type.lowercase()
    val series = isEpisode || kind == "series" || kind == "anime"
    if (!series && kind != "movie") return true
    if (!ytId.isNullOrBlank()) return false
    val filename = behaviorHints?.filename ?: clientResolve?.filename
    if (filename != null && TRAILER_FILE.containsMatchIn(filename)) return false
    val text = listOfNotNull(filename, name, title, description, quality).joinToString(" ")
    if (LOW_RESOLUTION.containsMatchIn(text) && !PLAYABLE_RESOLUTION.containsMatchIn(text)) return false
    val size = streamSizeBytesOrNull() ?: return true
    return size >= if (series) MIN_EPISODE_BYTES else MIN_MOVIE_BYTES
}

internal fun List<AddonStreams>.applyPhoneRules(type: String, isEpisode: Boolean): List<AddonStreams> {
    if (!BuildConfig.IS_PHONE_BUILD) return this
    return mapNotNull { group ->
        val kept = group.streams.filter { it.passesPhoneRules(type, isEpisode) }
        if (kept.isEmpty()) null else group.copy(streams = kept)
    }
}

/** The source last chosen on the source page, so the player can mark it as playing. */
internal object PlayingSourceMemory {
    @Volatile
    var last: Stream? = null
}

/** What identifies a listed source even after its link has been resolved or reissued. */
private fun Stream.listingIdentity(): List<Any?> = listOf(
    addonName,
    name,
    title,
    description,
    (infoHash ?: clientResolve?.infoHash)?.lowercase(),
    fileIdx ?: clientResolve?.fileIdx
)

/** Position of [playing] in [streams], or -1. Identical listings are told apart by their link. */
internal fun indexOfPlayingSource(streams: List<Stream>, playing: Stream): Int {
    val identity = playing.listingIdentity()
    val matches = streams.indices.filter { streams[it].listingIdentity() == identity }
    return matches.firstOrNull { streams[it].getStreamUrl() == playing.getStreamUrl() }
        ?: matches.firstOrNull()
        ?: -1
}
