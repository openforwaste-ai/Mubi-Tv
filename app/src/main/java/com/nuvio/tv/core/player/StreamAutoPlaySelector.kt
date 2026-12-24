package com.nuvio.tv.core.player

import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.core.streams.StreamRankingFacts
import com.nuvio.tv.core.streams.StreamReleaseQuality
import com.nuvio.tv.core.usenet.BuiltInUsenetService
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamAutoPlaySource
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamDebridCacheState
import com.nuvio.tv.domain.model.indexOfPluginBingeMatch
import com.nuvio.tv.domain.model.scraperIdFromPluginBingeGroup


/** Vertical-resolution estimate for a stream (2160/1080/720/480/360), or null when unknown. */
internal fun Stream.streamQualityValueOrNull(): Int? {
    if (qualityValue > 0) return qualityValue
    val text = listOfNotNull(quality, name, title, description).joinToString(" ").lowercase()
    return when {
        "2160" in text || "4k" in text -> 2160
        "1080" in text -> 1080
        "720" in text -> 720
        "480" in text -> 480
        "360" in text -> 360
        else -> null
    }
}

private val StreamConstraintSizeRegex = Regex("(?i)(\\d+(?:[.,]\\d+)?)\\s?(GB|GiB|MB|MiB)\\b")

/** Declared/parsed file size in bytes, or null when the stream carries none. */
internal fun Stream.streamSizeBytesOrNull(): Long? {
    behaviorHints?.videoSize?.takeIf { it > 0 }?.let { return it }
    val text = listOfNotNull(name, title, description).joinToString(" ")
    val match = StreamConstraintSizeRegex.find(text) ?: return null
    val amount = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
    val unit = if (match.groupValues[2].startsWith("G", ignoreCase = true)) 1_073_741_824.0 else 1_048_576.0
    return (amount * unit).toLong().takeIf { it > 0 }
}

/**
 * Quality/size caps from settings ("ANY"/0 = uncapped). Streams whose
 * quality or size cannot be determined pass — only known oversized or
 * over-quality releases are excluded.
 */
internal fun Stream.matchesStreamConstraints(maxQuality: String, maxSizeMb: Long): Boolean {
    val capQuality = when (maxQuality.trim().uppercase()) {
        "", "ANY" -> Int.MAX_VALUE
        "4K", "2160P" -> 2160
        "1080P" -> 1080
        "720P" -> 720
        "480P" -> 480
        else -> maxQuality.filter { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE
    }
    val quality = streamQualityValueOrNull()
    if (quality != null && quality > capQuality) return false
    if (maxSizeMb > 0) {
        val size = streamSizeBytesOrNull()
        if (size != null && size > maxSizeMb * 1024L * 1024L) return false
    }
    return true
}

/** Display-list variant: falls back to the full list when nothing matches. */
internal fun List<Stream>.filterByStreamConstraints(maxQuality: String, maxSizeMb: Long): List<Stream> {
    if (maxQuality.equals("ANY", ignoreCase = true) && maxSizeMb <= 0L) return this
    val filtered = filter { it.matchesStreamConstraints(maxQuality, maxSizeMb) }
    return filtered.ifEmpty { this }
}

object StreamAutoPlaySelector {
    fun orderAddonStreams(
        streams: List<AddonStreams>,
        installedOrder: List<String>,
        preferredNames: Set<String> = emptySet()
    ): List<AddonStreams> {
        if (streams.isEmpty()) return streams
        if (preferredNames.isNotEmpty()) {
            val (preferred, rest) = streams.partition { it.addonName in preferredNames }
            return preferred + orderAddonStreams(rest, installedOrder)
        }

        val addonRankByName = HashMap<String, Int>(installedOrder.size)
        installedOrder.forEachIndexed { index, addonName ->
            if (addonName !in addonRankByName) {
                addonRankByName[addonName] = index
            }
        }

        val (directDebridEntries, remainingEntries) = streams.partition {
            it.streams.any { stream -> stream.isDirectDebrid() }
        }
        if (installedOrder.isEmpty()) return directDebridEntries + remainingEntries
        fun orderName(group: AddonStreams): String =
            if (group.streams.isNotEmpty() && group.streams.all { it.builtInUsenetRank != null }) {
                BuiltInUsenetService.GROUP_NAME
            } else group.addonName
        val (addonEntries, pluginEntries) = remainingEntries.partition { orderName(it) in addonRankByName }
        val orderedAddons = addonEntries.sortedBy { addonRankByName.getValue(orderName(it)) }
        return directDebridEntries + orderedAddons + pluginEntries
    }

    private fun isPlayable(stream: Stream): Boolean {
        // External URL streams (e.g. error pages, web links) are not playable,
        // except mubi:// links, which open a page inside Nuvio.
        if (stream.isExternal()) return stream.externalUrl?.startsWith("mubi://", ignoreCase = true) == true
        if (stream.serverTarget != null) return true
        // Streams with a direct URL are always playable regardless of debrid cache status.
        if (stream.getStreamUrl() != null) return true
        when (stream.debridCacheStatus?.state) {
            StreamDebridCacheState.CHECKING,
            StreamDebridCacheState.NOT_CACHED,
            StreamDebridCacheState.UNKNOWN -> return false
            StreamDebridCacheState.CACHED,
            null -> Unit
        }
        return stream.isTorrent() ||
            stream.isDirectDebrid() ||
            stream.isUsenet() ||
            // A YouTube id is resolved to a playable URL on the device when the stream is played.
            // Builds without in-app YouTube playback open the watch page instead, an external link.
            (AppFeaturePolicy.youTubeTrailerPlaybackEnabled && stream.youTubeIdToResolve() != null)
    }

    private data class BestMatchCandidate(
        val stream: Stream,
        val originalIndex: Int,
        val effectiveResolution: Int,
        val releaseRank: Int,
        val visualRank: Int,
        val audioRank: Int,
        val sizeBytes: Long
    )

    /**
     * Best-match ordering for regex mode: highest effective resolution
     * first (CAM claims are demoted below known-quality HD, DVD capped
     * at SD), then release type (Remux > Blu-ray > WEB-DL > WEBRip >
     * HDTV), HDR/DV labelling, lossless/immersive audio, larger file
     * (bitrate proxy at equal quality), and finally the presented
     * server order. Server ranking therefore breaks ties but no longer
     * makes an early 480p beat a later-arriving 1080p.
     */
    private val bestMatchComparator: Comparator<BestMatchCandidate> =
        compareByDescending<BestMatchCandidate> { it.effectiveResolution }
            .thenByDescending { it.releaseRank }
            .thenByDescending { it.visualRank }
            .thenByDescending { it.audioRank }
            .thenByDescending { it.sizeBytes }
            .thenBy { it.originalIndex }

    private fun Stream.toBestMatchCandidate(originalIndex: Int): BestMatchCandidate {
        val text = listOfNotNull(
            behaviorHints?.filename,
            clientResolve?.filename,
            name,
            title,
            description,
            quality
        ).joinToString(" ")
        val facts = StreamRankingFacts.parse(text)
        val declaredResolution = maxOf(streamQualityValueOrNull() ?: 0, facts.resolution)
        val effectiveResolution = when (facts.quality) {
            StreamReleaseQuality.CAM -> 0
            StreamReleaseQuality.DVD ->
                if (declaredResolution == 0) 480 else minOf(declaredResolution, 480)
            else -> declaredResolution
        }
        val releaseRank = when (facts.quality) {
            StreamReleaseQuality.REMUX -> 70
            StreamReleaseQuality.BLURAY -> 60
            StreamReleaseQuality.WEB_DL -> 50
            StreamReleaseQuality.WEBRIP -> 40
            StreamReleaseQuality.HDTV -> 30
            StreamReleaseQuality.DVD -> 20
            StreamReleaseQuality.CAM -> 10
            StreamReleaseQuality.UNKNOWN -> 0
        }
        val visualRank = when {
            "HDR_DV" in facts.visual -> 5
            "DV" in facts.visual -> 4
            "HDR10_PLUS" in facts.visual -> 4
            "HDR" in facts.visual -> 3
            "SDR" in facts.visual -> 1
            else -> 0
        }
        val audioRank = when {
            facts.audio.any { it == "ATMOS" || it == "TRUEHD" || it == "DTS_HD" } -> 4
            "DDP" in facts.audio -> 3
            "AAC" in facts.audio -> 2
            else -> 0
        }
        return BestMatchCandidate(
            stream = this,
            originalIndex = originalIndex,
            effectiveResolution = effectiveResolution,
            releaseRank = releaseRank,
            visualRank = visualRank,
            audioRank = audioRank,
            sizeBytes = streamSizeBytesOrNull() ?: -1L
        )
    }

    /**
     * Exact binge group for addons. For a local plugin, the stream whose identity tokens
     * still match after the next episode's own shared words are removed.
     * Only playable streams are considered, matching the autoplay selector.
     */
    fun selectBingeGroupMatch(streams: List<Stream>, targetBingeGroup: String): Stream? {
        if (targetBingeGroup.isBlank()) return null
        val playableStreams = streams.filter { !it.isExternal() && isPlayable(it) }
        if (playableStreams.isEmpty()) return null

        val exact = playableStreams.firstOrNull { it.behaviorHints?.bingeGroup == targetBingeGroup }
        if (exact != null) return exact
        if (scraperIdFromPluginBingeGroup(targetBingeGroup) == null) return null

        val index = indexOfPluginBingeMatch(
            targetBingeGroup,
            playableStreams.map { it.behaviorHints?.bingeGroup }
        )
        return index?.let { playableStreams[it] }
    }

    /**
     * Filename and info-hash binge matches run as soon as a stream arrives, before a
     * torrent's debrid check finishes. Addon groups stay an exact string and are not
     * required to be playable yet. Plugin groups fall back to identity tokens, and
     * that fallback only considers streams that are already playable.
     */
    fun selectEarlyBingeGroupMatch(streams: List<Stream>, targetBingeGroup: String): Stream? {
        if (targetBingeGroup.isBlank()) return null
        val visible = streams.filter { !it.isExternal() }
        val exact = visible.firstOrNull { it.behaviorHints?.bingeGroup == targetBingeGroup }
        if (exact != null) return exact
        if (scraperIdFromPluginBingeGroup(targetBingeGroup) == null) return null
        return selectBingeGroupMatch(visible, targetBingeGroup)
    }

    fun selectAutoPlayStream(
        streams: List<Stream>,
        mode: StreamAutoPlayMode,
        regexPattern: String,
        source: StreamAutoPlaySource,
        installedAddonNames: Set<String>,
        selectedAddons: Set<String>,
        selectedPlugins: Set<String>,
        preferredBingeGroup: String? = null,
        preferBingeGroupInSelection: Boolean = false,
        bingeGroupOnly: Boolean = false,
        maxQuality: String = "ANY",
        maxSizeMb: Long = 0L
    ): Stream? {
        if (streams.isEmpty()) return null

        val effectiveSource = if (!AppFeaturePolicy.pluginsEnabled && source == StreamAutoPlaySource.ENABLED_PLUGINS_ONLY) {
            StreamAutoPlaySource.INSTALLED_ADDONS_ONLY
        } else {
            source
        }

        // Built-in Usenet is a source the user set up like an addon, not a plugin.
        fun sourceName(stream: Stream) =
            if (stream.builtInUsenetRank != null) BuiltInUsenetService.GROUP_NAME else stream.addonName
        fun isAddonStream(stream: Stream) =
            sourceName(stream) in installedAddonNames || sourceName(stream) == BuiltInUsenetService.GROUP_NAME
        val sourceScopedStreams = when (effectiveSource) {
            StreamAutoPlaySource.ALL_SOURCES -> streams
            StreamAutoPlaySource.INSTALLED_ADDONS_ONLY -> streams.filter { it.serverTarget != null || isAddonStream(it) }
            StreamAutoPlaySource.ENABLED_PLUGINS_ONLY -> streams.filter { !isAddonStream(it) }
        }
        val candidateStreams = sourceScopedStreams.filter { stream ->
            if (stream.serverTarget != null) {
                true
            } else if (isAddonStream(stream)) {
                selectedAddons.isEmpty() || sourceName(stream) in selectedAddons
            } else {
                selectedPlugins.isEmpty() || stream.addonName in selectedPlugins
            }
        }
        // Binge group matching takes priority over mode and source filters — even in MANUAL mode,
        // a persisted binge group should auto-play without showing the picker.
        // Search ALL streams, not just candidateStreams, since binge group reuse should
        // not be limited by autoplay source/addon selection filters. An installed-addons-only
        // filter would otherwise drop a plugin result set and open the sidebar.
        val targetBingeGroup = preferredBingeGroup?.trim().orEmpty()
        if (preferBingeGroupInSelection && targetBingeGroup.isNotEmpty()) {
            val bingeGroupMatch = selectBingeGroupMatch(streams, targetBingeGroup)
            if (bingeGroupMatch != null) return bingeGroupMatch
            // When bingeGroupOnly is set (MANUAL mode with only binge-group
            // preference enabled), don't fall back to a non-matching stream —
            // return null so the caller shows the stream picker instead.
            if (bingeGroupOnly) return null
        }

        if (bingeGroupOnly) return null

        if (candidateStreams.isEmpty()) return null

        if (mode == StreamAutoPlayMode.MANUAL) return null

        // Quality/size caps (defaults 1080p / 3 GB): prefer streams that
        // fit; fall back to the full candidate list when none do, so a
        // playable stream is still chosen over opening the picker.
        val selectionPool = if (maxQuality != "ANY" || maxSizeMb > 0L) {
            candidateStreams.filter { it.matchesStreamConstraints(maxQuality, maxSizeMb) }
                .ifEmpty { candidateStreams }
        } else {
            candidateStreams
        }

        return when (mode) {
            StreamAutoPlayMode.MANUAL -> null
            StreamAutoPlayMode.FIRST_STREAM -> selectionPool.firstOrNull { isPlayable(it) }
            StreamAutoPlayMode.REGEX_MATCH -> {
                val pattern = regexPattern.trim()

                // Try to compile the user regex
                val userRegex = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull()
                if (userRegex == null) return null

                // Auto-extract exclusion patterns from negative lookaheads
                val exclusionMatches = Regex("\\(\\?![^)]*?\\(([^)]+)\\)").findAll(pattern)

                val exclusionWords = exclusionMatches
                    .flatMap { match -> match.groupValues[1].split("|") }
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .toList()

                val excludeRegex = if (exclusionWords.isNotEmpty()) {
                    runCatching {
                        Regex("\\b(${exclusionWords.joinToString("|")})\\b", RegexOption.IGNORE_CASE)
                    }.getOrNull()
                } else null

                // 1. Build list of ALL regex‑matching streams
                val matchingStreams = selectionPool.filter { stream ->
                    if (!isPlayable(stream)) return@filter false

                    val searchableText = buildString {
                        append(stream.addonName).append(' ')
                        append(stream.name.orEmpty()).append(' ')
                        append(stream.title.orEmpty()).append(' ')
                        append(stream.description.orEmpty()).append(' ')
                        append(stream.getStreamUrl().orEmpty())
                        if (stream.isTorrent()) append(' ').append(stream.infoHash.orEmpty())
                    }

                    // Must match include pattern
                    if (!userRegex.containsMatchIn(searchableText)) return@filter false

                    // Must NOT match exclusion pattern
                    if (excludeRegex != null && excludeRegex.containsMatchIn(searchableText)) {
                        return@filter false
                    }

                    true
                }

                if (matchingStreams.isEmpty()) return null
                // Best match, not first match: the regex filters, then
                // quality ranking decides (see bestMatchComparator), so a
                // higher-quality stream from a later-arriving server wins
                // over an early lower-quality one.
                matchingStreams
                    .mapIndexed { index, stream -> stream.toBestMatchCandidate(index) }
                    .minWithOrNull(bestMatchComparator)
                    ?.stream
            }

        }
    }
}
