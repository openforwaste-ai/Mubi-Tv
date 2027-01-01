package com.nuvio.tv.core.player

import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints

private const val BYTES_PER_MB = 1024L * 1024L
private const val MIN_MOVIE_BYTES = 500L * BYTES_PER_MB
private const val MIN_EPISODE_BYTES = 300L * BYTES_PER_MB

private val LOW_RESOLUTION = Regex("""(?i)(?<![a-z0-9])(144|240|270|288|320|360|384|400|432)p(?![a-z0-9])""")
private val PLAYABLE_RESOLUTION = Regex("""(?i)(?<![a-z0-9])(480|540|576|720|1080|1440|2160)p(?![a-z0-9])|(?<![a-z0-9])(4k|uhd)(?![a-z0-9])""")
private val TRAILER_FILE = Regex("""(?i)[-._ \[(](trailer|teaser|sample)[\])]?\.(mkv|mp4|avi|webm)$""")

/**
 * Whether a stream may be listed or played at all. Below 480p, under
 * 500 MB (movies) or 300 MB (episodes), and trailers are refused. A stream that
 * does not state its size passes; the player checks its length once it opens.
 */
internal fun Stream.passesStreamRules(type: String, isEpisode: Boolean): Boolean {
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

/** Whether a stream is within the maximum size setting (0 = any). An unstated size passes. */
internal fun Stream.fitsSizeLimit(maxSizeMb: Long): Boolean {
    if (maxSizeMb <= 0L) return true
    val size = streamSizeBytesOrNull() ?: clientResolve?.stream?.raw?.size ?: return true
    return size <= maxSizeMb * BYTES_PER_MB
}

/** [fitsSizeLimit] for a link saved from an earlier play, whose size may only be in its labels. */
internal fun savedLinkFitsSizeLimit(videoSize: Long?, name: String?, description: String?, maxSizeMb: Long): Boolean {
    val saved = Stream(
        name = name,
        title = null,
        description = description,
        url = null,
        ytId = null,
        infoHash = null,
        fileIdx = null,
        externalUrl = null,
        behaviorHints = videoSize?.let {
            StreamBehaviorHints(notWebReady = null, bingeGroup = null, countryWhitelist = null,
                proxyHeaders = null, videoSize = it)
        },
        addonName = "",
        addonLogo = null
    )
    return saved.fitsSizeLimit(maxSizeMb)
}

/** No list, and so no automatic choice, ever receives a stream these rules refuse. */
internal fun List<AddonStreams>.applyStreamRules(type: String, isEpisode: Boolean, maxSizeMb: Long = 0L): List<AddonStreams> {
    return mapNotNull { group ->
        val kept = group.streams.filter { it.passesStreamRules(type, isEpisode) && it.fitsSizeLimit(maxSizeMb) }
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

private val Stream.listedHash: String?
    get() = (infoHash ?: clientResolve?.infoHash)?.lowercase()

private val Stream.listedFileIdx: Int?
    get() = fileIdx ?: clientResolve?.fileIdx

private val Stream.listedFilename: String?
    get() = behaviorHints?.filename ?: clientResolve?.filename

/**
 * Position of [playing] in [streams], or -1. Names repeat across releases, so a listing
 * is only marked when its link, torrent, file name or full description agrees.
 */
internal fun indexOfPlayingSource(streams: List<Stream>, playing: Stream): Int {
    val url = playing.getStreamUrl()?.takeIf { it.isNotBlank() }
    val hash = playing.listedHash
    val identity = playing.listingIdentity()
    val same = streams.indices.filter { streams[it].listingIdentity() == identity }
    same.firstOrNull { url != null && streams[it].getStreamUrl() == url }?.let { return it }
    if (same.isNotEmpty() && (hash != null || !playing.description.isNullOrBlank())) return same.first()

    val fromAddon = streams.indices.filter { streams[it].addonName == playing.addonName }
    if (hash != null) {
        fromAddon.firstOrNull {
            val index = streams[it].listedFileIdx
            streams[it].listedHash == hash &&
                (index == null || playing.listedFileIdx == null || index == playing.listedFileIdx)
        }?.let { return it }
    }
    if (url != null) {
        streams.indices.firstOrNull { streams[it].getStreamUrl() == url }?.let { return it }
    }
    val filename = playing.listedFilename
    if (filename != null) {
        fromAddon.singleOrNull { streams[it].listedFilename == filename }?.let { return it }
    }
    if (!playing.description.isNullOrBlank()) {
        fromAddon.singleOrNull {
            streams[it].name == playing.name && streams[it].description == playing.description
        }?.let { return it }
    }
    return -1
}

/** Whether the source last chosen is really the one the player was opened with. */
internal fun Stream.matchesLaunch(
    addon: String?,
    streamName: String?,
    url: String?,
    hash: String?,
    index: Int?,
    filename: String?,
    streamDescription: String?
): Boolean {
    if (addonName != addon || (name ?: addonName) != streamName) return false
    if (hash != null || listedHash != null) {
        return listedHash.equals(hash, ignoreCase = true) &&
            (index == null || listedFileIdx == null || listedFileIdx == index)
    }
    if (getStreamUrl() == url) return true
    val file = listedFilename
    if (file != null && filename != null) return file == filename
    return !streamDescription.isNullOrBlank() && description == streamDescription
}

/**
 * The source to list as playing: the one chosen from a list, else (a saved link) one
 * built from what the player is playing, so that the list always shows it.
 */
internal fun playingReference(
    chosen: Stream?,
    addonName: String?,
    streamName: String?,
    description: String?,
    url: String?,
    infoHash: String?,
    fileIdx: Int?
): Stream? {
    if (chosen != null && chosen.addonName == addonName) return chosen
    if (streamName.isNullOrBlank()) return null
    return Stream(
        name = streamName,
        title = null,
        description = description,
        url = url?.takeIf { it.isNotBlank() && !it.startsWith("torrent://") },
        ytId = null,
        infoHash = infoHash,
        fileIdx = fileIdx,
        externalUrl = null,
        behaviorHints = null,
        addonName = addonName.orEmpty(),
        addonLogo = null
    )
}
