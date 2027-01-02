package com.nuvio.tv.core.player

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.core.streams.StreamRankingFacts
import com.nuvio.tv.core.streams.StreamReleaseQuality
import com.nuvio.tv.core.usenet.BuiltInUsenetService
import com.nuvio.tv.data.local.LastPlayedStream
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
    fun valueIn(text: String): Int? = when {
        "2160" in text || "4k" in text -> 2160
        "1080" in text -> 1080
        "720" in text -> 720
        "480" in text -> 480
        "360" in text -> 360
        else -> null
    }
    // Declared fields win over the filename: a server stream labelled
    // 1080p (its probed resolution) whose file name mislabels it 2160p
    // must pass a 1080p cap — caps are about the real stream, while the
    // filename still feeds the regex exclusion separately. Concatenating
    // everything and taking the maximum made the filename's 2160p
    // override the declared 1080p and defeated the caps fallback.
    val declared = listOfNotNull(quality, name, title, description)
        .joinToString(" ").lowercase()
    valueIn(declared)?.let { return it }
    // Server streams (Jellyfin/Emby/...) often carry their real quality
    // only in the filename, with a plain display name.
    val filename = listOfNotNull(behaviorHints?.filename, clientResolve?.filename)
        .joinToString(" ").lowercase()
    return valueIn(filename)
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
/** Automatic selection takes nothing known to be below this, unless the cap itself is lower. */
private const val MIN_AUTO_PLAY_QUALITY = 720

internal fun Stream.matchesStreamConstraints(
    maxQuality: String,
    maxSizeMb: Long,
    enforceMinQuality: Boolean = true
): Boolean {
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
    if (enforceMinQuality && quality != null && quality in 1 until MIN_AUTO_PLAY_QUALITY &&
        capQuality >= MIN_AUTO_PLAY_QUALITY
    ) return false
    if (maxSizeMb > 0) {
        val size = streamSizeBytesOrNull()
        if (size != null && size > maxSizeMb * 1024L * 1024L) return false
    }
    return true
}

/**
 * Display-list variant for the Sources page: only streams within the
 * quality/size limit are shown (unknown size/quality still passes).
 * No fallback — when nothing fits, the list is simply empty.
 */
/**
 * Hard quality/size floors, applied to every list and ranking: streams
 * below 480p, and tiny streams (under 500 MB for movies, 250 MB for
 * episodes), are never shown or ranked. Unknown size/resolution still
 * passes -- only KNOWN-too-small streams are evicted.
 */
internal fun Stream.isBelowQualitySizeFloors(isEpisode: Boolean): Boolean {
    val quality = streamQualityValueOrNull() ?: 0
    if (quality in 1 until 480) return true
    val size = streamSizeBytesOrNull() ?: return false
    val floorBytes = (if (isEpisode) 250L else 500L) * 1024L * 1024L
    return size in 0 until floorBytes
}

internal fun List<Stream>.filterOutBelowQualitySizeFloors(isEpisode: Boolean): List<Stream> =
    filter { !it.isBelowQualitySizeFloors(isEpisode) }

internal fun List<Stream>.filterByStreamConstraints(maxQuality: String, maxSizeMb: Long): List<Stream> {
    if (maxQuality.equals("ANY", ignoreCase = true) && maxSizeMb <= 0L) return this
    return filter { it.matchesStreamConstraints(maxQuality, maxSizeMb, enforceMinQuality = false) }
}

/**
 * The searchable text for autoplay regex matching: everything the title
 * page shows plus the underlying filename. The filename matters for
 * server streams (Jellyfin/Emby/...), whose display name can be a plain
 * resolution label or a friendly title while the real quality (2160p,
 * 4K, ...) lives only in the file name — without it the default
 * exclusion regex cannot see oversized server versions.
 */
internal fun Stream.autoPlaySearchableText(): String = buildString {
    append(addonName).append(' ')
    append(name.orEmpty()).append(' ')
    append(title.orEmpty()).append(' ')
    append(description.orEmpty()).append(' ')
    append(getStreamUrl().orEmpty()).append(' ')
    append(behaviorHints?.filename.orEmpty()).append(' ')
    append(clientResolve?.filename.orEmpty())
    if (isTorrent()) append(' ').append(infoHash.orEmpty())
}

/**
 * Whether [stream] satisfies the user's autoplay regex, including the
 * negative-lookahead exclusions some patterns carry (the default
 * "everything except 4K/1440p" pattern). Shared by every auto-selection
 * path — addons, plugins and media servers alike — so a server stream
 * is filtered and ranked exactly like any other stream.
 */
internal fun matchesAutoPlayRegex(stream: Stream, regexPattern: String): Boolean {
    val pattern = regexPattern.trim()

    // Try to compile the user regex
    val userRegex = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull() ?: return false

    // Auto-extract exclusion patterns from negative lookaheads
    val exclusionWords = Regex("\\(\\?![^)]*?\\(([^)]+)\\)").findAll(pattern)
        .flatMap { match -> match.groupValues[1].split("|") }
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .toList()

    val excludeRegex = if (exclusionWords.isNotEmpty()) {
        runCatching {
            Regex("\\b(${exclusionWords.joinToString("|")})\\b", RegexOption.IGNORE_CASE)
        }.getOrNull()
    } else null

    val searchableText = stream.autoPlaySearchableText()

    // Must match include pattern
    if (!userRegex.containsMatchIn(searchableText)) return false

    // Must NOT match exclusion pattern
    if (excludeRegex != null && excludeRegex.containsMatchIn(searchableText)) return false

    return true
}

/**
 * Audio-language preference options for auto selection, stored in
 * settings as display labels (multi-select; empty = all languages).
 * Each label maps to the language codes [StreamRankingFacts.languages]
 * produces from the stream text/facts. "Multi / Dual Audio" matches
 * releases tagged multi/dual audio (or carrying two selected languages).
 */
internal val AUTO_PLAY_AUDIO_LANGUAGE_CODES: Map<String, String> = linkedMapOf(
    "Hindi" to "hi",
    "English" to "en",
    "Tamil" to "ta",
    "Telugu" to "te",
    "Malayalam" to "ml",
    "Kannada" to "kn",
    "Bengali" to "bn",
    "Marathi" to "mr",
    "Punjabi" to "pa",
    "Japanese" to "ja",
    "Korean" to "ko",
    "Chinese" to "zh",
    "French" to "fr",
    "German" to "de",
    "Spanish" to "es",
    "Italian" to "it",
    "Portuguese" to "pt",
    "Russian" to "ru",
    "Ukrainian" to "uk",
    "Arabic" to "ar",
    "Hebrew" to "he",
    "Polish" to "pl",
    "Turkish" to "tr",
    "Dutch" to "nl"
)

internal const val AUTO_PLAY_AUDIO_MULTI_LABEL = "Multi / Dual Audio"

/** "Original" preference: boost streams in the content's original language. */
internal const val AUTO_PLAY_AUDIO_ORIGINAL_LABEL = "Original"

internal val AUTO_PLAY_AUDIO_LANGUAGE_LABELS: List<String> =
    AUTO_PLAY_AUDIO_LANGUAGE_CODES.keys.toList() + AUTO_PLAY_AUDIO_MULTI_LABEL + AUTO_PLAY_AUDIO_ORIGINAL_LABEL

/** Desired-audio bucket for streams whose audio language nothing recognises. */
internal const val AUTO_PLAY_OTHERS_LABEL = "Others"

/** Desired-audio entry that opens the full language list. */
internal const val AUTO_PLAY_MORE_LABEL = "More"

internal fun audioLanguageLabelForCode(code: String?): String? =
    code?.let { value ->
        AUTO_PLAY_AUDIO_LANGUAGE_CODES.entries.firstOrNull { it.value.equals(value, ignoreCase = true) }?.key
    }

/**
 * The only Desired-audio choices ever offered, in preference order:
 * the content's original language (TMDB, shown by name -- "Korean"
 * for a K-drama, "Chinese" for a C-drama, "Turkish" for a Turkish
 * drama; "Original" when unknown), then Hindi, then English, then
 * More (opens the full language list). Marathi is
 * not listed separately: Marathi content has original = Marathi,
 * which appears here as the first choice.
 */
internal fun preferredDesiredAudioOptions(originalCodeRaw: String?): List<String> {
    val originalLabel = audioLanguageLabelForCode(normalizeOriginalAudioLanguageCode(originalCodeRaw))
        ?: AUTO_PLAY_AUDIO_ORIGINAL_LABEL
    return listOf(originalLabel, "Hindi", "English", AUTO_PLAY_MORE_LABEL)
        .distinctBy { it.lowercase() }
}

/**
 * The full Desired-audio list behind "More": the short column first
 * (Original, Hindi, English, Multi/Dual), then every other language
 * label the selector knows, so any language can be picked and the
 * tiered ranking then hunts for its direct signs first.
 */
internal fun allDesiredAudioLanguageOptions(originalCodeRaw: String?): List<String> {
    val originalLabel = audioLanguageLabelForCode(normalizeOriginalAudioLanguageCode(originalCodeRaw))
        ?: AUTO_PLAY_AUDIO_ORIGINAL_LABEL
    return (listOf(originalLabel, "Hindi", "English", AUTO_PLAY_AUDIO_MULTI_LABEL) +
        AUTO_PLAY_AUDIO_LANGUAGE_CODES.keys)
        .distinctBy { it.lowercase() }
}

/**
 * Whether this stream may be listed or auto-selected at all. Only
 * auditing the user's three languages -- the content's original
 * (TMDB) language, Hindi and English -- plus untagged streams
 * ("Others", checked by opening them when asked) and multi/dual
 * streams (they may carry any of the three). A stream recognised
 * only in some other language (Tamil-only on an English film, ...)
 * is evicted from every list and from the ranking, so it can never
 * be picked. The original language is always kept, so origin
 * versions (Korean drama, Marathi film, ...) survive.
 */
internal fun Stream.isAllowedAudioLanguage(originalCodeRaw: String?): Boolean {
    val languages = StreamRankingFacts.languagesOf(autoPlaySearchableText())
    if (languages.isEmpty()) return true
    if ("multi" in languages || "dual" in languages) return true
    val original = normalizeOriginalAudioLanguageCode(originalCodeRaw)
    return languages.any { it == "en" || it == "hi" || (original != null && it == original) }
}

internal fun List<Stream>.filterOutDisallowedAudioLanguages(originalCodeRaw: String?): List<Stream> =
    filter { it.isAllowedAudioLanguage(originalCodeRaw) }

private val FLAG_LANGUAGE_CODES: Map<String, String> = mapOf(
    "IN" to "hi", "GB" to "en", "US" to "en", "KR" to "ko", "JP" to "ja",
    "CN" to "zh", "TR" to "tr", "ES" to "es", "MX" to "es", "FR" to "fr",
    "DE" to "de", "IT" to "it", "PT" to "pt", "BR" to "pt", "RU" to "ru",
    "NL" to "nl", "PL" to "pl", "UA" to "uk", "SA" to "ar", "AE" to "ar",
    "IL" to "he", "ID" to "id", "VN" to "vi", "TH" to "th", "MY" to "ms", "PH" to "fil"
)

/** Language codes implied by flag emojis in [text] (likely signs only,
 * never direct ones -- a flag is a hint, not a label). */
internal fun flagLanguageCodesOf(text: String): Set<String> {
    val codes = mutableSetOf<String>()
    var index = 0
    while (index + 3 < text.length) {
        if (text[index] == '\uD83C' && text[index + 2] == '\uD83C') {
            val first = text[index + 1]
            val second = text[index + 3]
            if (first in '\uDDE6'..'\uDDFF' && second in '\uDDE6'..'\uDDFF') {
                val country = buildString(2) {
                    append('A' + (first.code - 0xDDE6))
                    append('A' + (second.code - 0xDDE6))
                }
                FLAG_LANGUAGE_CODES[country]?.let { codes += it }
                index += 4
                continue
            }
        }
        index++
    }
    return codes
}

/**
 * Desired-language candidate order for [selectedCode] over an already
 * quality-ranked pool. Tier 1: direct name/code signs of the selected
 * language ("Hindi", "hi", "hin", ...). Tier 2: multi/dual streams
 * (indirect -- they may carry it). Tier 3: flag/likely signs only.
 * Tier 4: no language sign at all (unidentified). Within each tier
 * the pool ranking (best quality first) is preserved; streams signed
 * only in other languages are excluded. For selectedCode "multi":
 * tier 1 is multi/dual-tagged, tier 2 carries 2+ specific languages.
 */
internal fun tieredDesiredCandidatesByTier(rankedPool: List<Stream>, selectedCode: String): List<List<Stream>> {
    val tiers = Array(4) { mutableListOf<Stream>() }
    for (stream in rankedPool) {
        val text = stream.autoPlaySearchableText()
        val direct = StreamRankingFacts.directLanguagesOf(text)
        val flags = flagLanguageCodesOf(text)
        val multiTagged = "multi" in direct || "dual" in direct
        val tier = when {
            selectedCode == "multi" -> when {
                multiTagged -> 0
                direct.size >= 2 -> 1
                direct.isEmpty() && flags.isEmpty() -> 3
                else -> -1
            }
            selectedCode in direct -> 0
            multiTagged -> 1
            selectedCode in flags -> 2
            direct.isEmpty() && flags.isEmpty() -> 3
            else -> -1
        }
        if (tier >= 0) tiers[tier] += stream
    }
    return tiers.toList()
}

/** Flattened tiered order: direct -> indirect -> likely -> unidentified. */
internal fun tieredDesiredCandidates(rankedPool: List<Stream>, selectedCode: String): List<Stream> =
    tieredDesiredCandidatesByTier(rankedPool, selectedCode).flatten()

private val ORIGINAL_LANGUAGE_CODES: Map<String, String> = mapOf(
    "korean" to "ko", "kor" to "ko",
    "japanese" to "ja", "jpn" to "ja",
    "chinese" to "zh", "mandarin" to "zh", "zho" to "zh", "chi" to "zh",
    "tamil" to "ta", "tam" to "ta",
    "telugu" to "te", "tel" to "te",
    "malayalam" to "ml", "mal" to "ml",
    "kannada" to "kn", "kan" to "kn",
    "bengali" to "bn", "ben" to "bn",
    "hindi" to "hi", "hin" to "hi",
    "english" to "en", "eng" to "en",
    "marathi" to "mr", "mar" to "mr",
    "punjabi" to "pa", "pan" to "pa",
    "french" to "fr", "fra" to "fr", "fre" to "fr",
    "german" to "de", "deu" to "de", "ger" to "de",
    "spanish" to "es", "spa" to "es",
    "italian" to "it", "ita" to "it",
    "portuguese" to "pt", "por" to "pt",
    "russian" to "ru", "rus" to "ru",
    "arabic" to "ar", "ara" to "ar",
    "indonesian" to "id", "ind" to "id",
    "thai" to "th", "tha" to "th",
    "vietnamese" to "vi", "vie" to "vi",
    "turkish" to "tr", "tur" to "tr",
    "polish" to "pl", "pol" to "pl",
    "dutch" to "nl", "nld" to "nl",
    "hebrew" to "he", "heb" to "he"
)

/**
 * Normalizes a content original-language value (ISO code, region-tagged code,
 * 3-letter code, or English name) to the 2-letter codes stream facts use.
 * Null when unspecified — "Original" then simply does not boost anything and
 * selection falls back to whatever loaded first.
 */
internal fun normalizeOriginalAudioLanguageCode(raw: String?): String? {
    val value = raw?.trim()?.lowercase()?.replace('_', '-')?.substringBefore('-')
        ?.takeIf { it.isNotBlank() } ?: return null
    if (value.length == 2) return value
    return ORIGINAL_LANGUAGE_CODES[value]
}

/**
 * Ranked preference boost for [languages] against the manually ranked
 * [rankedLabels] (#1 beats #2 beats #3); 0 = no ranked match. "Original"
 * only counts when the user ranked it themselves.
 */
internal fun audioLanguageScore(
    languages: Set<String>,
    rankedLabels: List<String>,
    originalLanguageCode: String? = null
): Int {
    if (rankedLabels.isEmpty() || languages.isEmpty()) return 0
    val normalizedLanguages = languages.map { it.trim().lowercase() }.toSet()
    var best = 0
    rankedLabels.take(3).forEachIndexed { index, label ->
        val rankScore = (3 - index) * 10
        val matched = when {
            label.equals(AUTO_PLAY_AUDIO_ORIGINAL_LABEL, ignoreCase = true) -> {
                val code = normalizeOriginalAudioLanguageCode(originalLanguageCode)
                code != null && code in normalizedLanguages
            }
            label.equals(AUTO_PLAY_AUDIO_MULTI_LABEL, ignoreCase = true) ->
                "multi" in normalizedLanguages || "dual" in normalizedLanguages
            else -> AUTO_PLAY_AUDIO_LANGUAGE_CODES[label]?.let { it in normalizedLanguages } == true
        }
        if (matched) {
            val bonus = if (label.equals(AUTO_PLAY_AUDIO_MULTI_LABEL, ignoreCase = true)) languages.size else 0
            best = maxOf(best, rankScore + bonus)
        }
    }
    return best
}

/**
 * How well a stream fits the chosen audio languages: 3 the first choice, 2 a later choice
 * (multi/dual), 1 untagged, 0 tagged only with other languages. Always 0 with no choice made.
 */
internal fun Stream.preferredAudioFit(labels: List<String>, originalCodeRaw: String?): Int {
    if (labels.isEmpty()) return 0
    val languages = StreamRankingFacts.languagesOf(autoPlaySearchableText())
    val score = audioLanguageScore(languages, labels, originalCodeRaw)
    return when {
        score >= 30 -> 3
        score > 0 -> 2
        languages.isEmpty() -> 1
        else -> 0
    }
}

internal fun Stream.matchesPreferredAudio(labels: List<String>, originalCodeRaw: String?): Boolean =
    preferredAudioFit(labels, originalCodeRaw) >= 2

/** Drops other-language streams whenever a stream in a chosen language exists. */
internal fun List<Stream>.keepPreferredAudio(labels: List<String>, originalCodeRaw: String?): List<Stream> =
    if (none { it.matchesPreferredAudio(labels, originalCodeRaw) }) this
    else filter { it.preferredAudioFit(labels, originalCodeRaw) > 0 }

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
        val tier: Int,
        val codecRank: Int,
        val effectiveResolution: Int,
        val releaseRank: Int,
        val visualRank: Int,
        val audioRank: Int,
        val sizeBytes: Long,
        val seeds: Int = -1,
        val withinSizeLimit: Boolean = true,
        val isHls: Boolean = false,
        val languages: Set<String> = emptySet()
    )

    /**
     * Best-match ordering for regex mode (the size/quality caps are
     * applied earlier, when the selection pool is built — streams over
     * the set limit are only ranked when nothing fits it):
     * 1. quality tier — CAM-class releases (incl. claimed-1080p
     *    theater rips) last, every HD (>= 720p) stream above every
     *    sub-HD one;
     * 2. effective resolution — a 1080p stream beats a 720p one
     *    regardless of release prefix;
     * 2b. fits the configured size limit (unknown sizes count as fitting);
     * 2c. HLS delivery (adaptive, plays lag-free) above progressive
     *     files at the same resolution;
     * 3. release prefix (Remux > Blu-ray > WEB-DL > WEBRip > HDRip >
     *    HDTV > DVD > Unknown) only inside the same resolution;
     * 4. preferred audio language (see bestMatchComparatorFor);
     * 5. audio format (lossless/immersive first);
     * 6. codec — only the defined preferred codec (AVC) ranks first,
     *    everything else the ranking does not define sits below it,
     *    never excluded;
     * then advertised torrent seeders — more
     * seeds fetch torrent metadata faster — then HDR/DV labelling,
     * larger file (bitrate proxy at equal quality), and finally
     * the presented server order.
     */
    private val bestMatchComparator: Comparator<BestMatchCandidate> =
        compareByDescending<BestMatchCandidate> { it.tier }
            .thenByDescending { it.effectiveResolution }
            .thenByDescending { if (it.withinSizeLimit) 1 else 0 }
            .thenByDescending { if (it.isHls) 1 else 0 }
            .thenByDescending { it.releaseRank }
            .thenByDescending { it.audioRank }
            .thenByDescending { it.codecRank }
            .thenByDescending { it.visualRank }
            .thenByDescending { it.seeds }
            .thenByDescending { it.sizeBytes }
            .thenBy { it.originalIndex }

    /**
     * [bestMatchComparator] with the audio-language preference inserted
     * after the prefix step (step 3): tier, resolution and delivery
     * still dominate, but within those a stream in a preferred language
     * beats a better-labelled one in a non-preferred language.
     */
    private fun bestMatchComparatorFor(
        audioLanguages: List<String>,
        originalAudioLanguage: String? = null,
        warmedInfoHashes: Set<String> = emptySet(),
        warmedBeforeSizeLimit: Boolean = false
    ): Comparator<BestMatchCandidate> =
        if (audioLanguages.isEmpty() && warmedInfoHashes.isEmpty()) {
            bestMatchComparator
        } else if (warmedBeforeSizeLimit) {
            // Test build: a warmed torrent's metadata wait is already
            // paid, so at the same tier/resolution it outranks even a
            // within-size-limit direct stream -- the size limit is a
            // download-quality preference, not worth a minute of
            // failed direct attempts (manual warmed picks start in
            // seconds). Resolution still dominates.
            compareByDescending<BestMatchCandidate> { it.tier }
                .thenByDescending { it.effectiveResolution }
                .thenByDescending { if (it.stream.isWarmedTorrent(warmedInfoHashes)) 1 else 0 }
                .thenByDescending { if (it.withinSizeLimit) 1 else 0 }
                .thenByDescending { if (it.isHls) 1 else 0 }
                .thenByDescending { it.releaseRank }
                .thenByDescending { audioLanguageScore(it.languages, audioLanguages, originalAudioLanguage) }
                .thenByDescending { it.audioRank }
                .thenByDescending { it.codecRank }
                .thenByDescending { it.visualRank }
                .thenByDescending { it.seeds }
                .thenByDescending { it.sizeBytes }
                .thenBy { it.originalIndex }
        } else {
            compareByDescending<BestMatchCandidate> { it.tier }
                .thenByDescending { it.effectiveResolution }
                .thenByDescending { if (it.withinSizeLimit) 1 else 0 }
                // Test build: at the same resolution a warmed torrent
                // (metadata already fetched) beats a direct stream --
                // its start wait is already paid, while a direct
                // link can still be slow to first frame.
                .thenByDescending { if (it.stream.isWarmedTorrent(warmedInfoHashes)) 1 else 0 }
                .thenByDescending { if (it.isHls) 1 else 0 }
                .thenByDescending { it.releaseRank }
                .thenByDescending { audioLanguageScore(it.languages, audioLanguages, originalAudioLanguage) }
                .thenByDescending { it.audioRank }
                .thenByDescending { it.codecRank }
                .thenByDescending { it.visualRank }
                .thenByDescending { it.seeds }
                .thenByDescending { it.sizeBytes }
                .thenBy { it.originalIndex }
        }

    private fun Stream.toBestMatchCandidate(originalIndex: Int, maxSizeMb: Long = 0L): BestMatchCandidate {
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
        // Prefix-first ranking only applies at HD floor and above; CAM
        // sits below even sub-HD unknowns (tier -1).
        val tier = when {
            facts.quality == StreamReleaseQuality.CAM -> -1
            effectiveResolution >= 720 -> 1
            else -> 0
        }
        val releaseRank = when (facts.quality) {
            StreamReleaseQuality.REMUX -> 70
            StreamReleaseQuality.BLURAY -> 60
            StreamReleaseQuality.WEB_DL -> 50
            StreamReleaseQuality.WEBRIP -> 40
            StreamReleaseQuality.HDRIP -> 35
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
        // Only the defined preferred codec (AVC) ranks first; everything
        // else the ranking does not define sits below it.
        val codecRank = if (facts.codec == "AVC") 1 else 0
        val sizeBytes = streamSizeBytesOrNull() ?: -1L
        return BestMatchCandidate(
            stream = this,
            originalIndex = originalIndex,
            tier = tier,
            codecRank = codecRank,
            effectiveResolution = effectiveResolution,
            releaseRank = releaseRank,
            visualRank = visualRank,
            audioRank = audioRank,
            sizeBytes = sizeBytes,
            seeds = torrentSeedCountFromText(text),
            withinSizeLimit = maxSizeMb <= 0L || sizeBytes < 0L ||
                sizeBytes <= maxSizeMb * 1024L * 1024L,
            isHls = isHlsStream(),
            languages = facts.languages
        )
    }

    /**
     * Best-match pick from an already-filtered pool (caps + regex applied
     * by the caller), using the same ranking as regex autoplay. Used when
     * continuing playback on the current source (e.g. a media server), so
     * the chosen version still goes through quality ranking instead of
     * simply being the first version that source listed.
     */
    fun selectBestMatch(streams: List<Stream>, originalCodeRaw: String? = null): Stream? =
        streams.filterOutDisallowedAudioLanguages(originalCodeRaw)
            .mapIndexed { index, stream -> stream.toBestMatchCandidate(index) }
            .minWithOrNull(bestMatchComparator)?.stream

    /**
     * The "good enough" bar for early play: an HD stream (720p floor,
     * same tiering as best-match) with a top release prefix — Remux,
     * Blu-ray or WEB-DL (releaseRank >= 50). When the best match found
     * so far reaches this bar, direct autoplay locks it in immediately
     * instead of waiting out the best-match grace window; anything
     * below it still gets the full grace period to be beaten.
     */
    fun isGoodEnoughForEarlyPlay(stream: Stream): Boolean {
        val candidate = stream.toBestMatchCandidate(0)
        if (candidate.tier < 1) return false
        // Resolution leads the ranking, so the early-play bar does
        // too: Blu-ray-or-better locks at any HD resolution, and any
        // 1080p+ HD stream with at least an HDRip-class prefix locks
        // immediately instead of letting a 720p wait out the grace.
        return candidate.releaseRank >= 60 ||
            (candidate.effectiveResolution >= 1080 && candidate.releaseRank >= 35)
    }

    /**
     * True when this torrent's metadata fetch was already started
     * earlier (detail-page warming / a previous add), so the
     * metadata wait is partly or fully paid and the stream starts
     * like a direct link instead of after a cold fetch.
     */
    private fun Stream.isWarmedTorrent(warmedInfoHashes: Set<String>): Boolean =
        warmedInfoHashes.isNotEmpty() && isTorrent() &&
            getEffectiveInfoHash()?.lowercase() in warmedInfoHashes

    /**
     * Fast-path bar for the test build: locks a stream in on arrival
     * when nothing better can arrive under the user's quality cap —
     * Blu-ray/Remux at HD (any cap), a 1080p+ HDRip-or-better, or a
     * WEB-DL-or-better stream already at the cap resolution. Below
     * this bar the caller waits out the (short) grace window and
     * takes the best that arrived, so quality is still preferred
     * over the first arrival.
     */
    fun isTopQualityForEarlyPlay(
        stream: Stream,
        maxQuality: String,
        preferDirectOverTorrentOnly: Boolean = false,
        warmedInfoHashes: Set<String> = emptySet()
    ): Boolean {
        // A torrent-only stream still has to fetch torrent metadata
        // before its first frame, so it is never an instant-play lock
        // when direct streams are preferred over it.
        if (preferDirectOverTorrentOnly && stream.isTorrent() &&
            !stream.isWarmedTorrent(warmedInfoHashes)
        ) return false
        val candidate = stream.toBestMatchCandidate(0)
        if (candidate.tier < 1) return false
        if (candidate.releaseRank >= 60) return true
        if (candidate.effectiveResolution >= 1080 && candidate.releaseRank >= 35) return true
        if (candidate.releaseRank < 50) return false
        val capResolution = when (maxQuality.trim().uppercase()) {
            "", "ANY" -> Int.MAX_VALUE
            "4K", "2160P" -> 2160
            "1080P" -> 1080
            "720P" -> 720
            "480P" -> 480
            else -> maxQuality.filter { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE
        }
        return candidate.effectiveResolution >= capResolution
    }

    /**
     * InstaPlay bar for the test build (ClipBox-style): the first
     * *good direct* stream plays straight away instead of waiting
     * out the grace window for a possibly better one. "Good" means
     * a real HD direct stream -- or a torrent whose metadata was
     * already warmed on the detail page, so no cold fetch remains --
     * not CAM --
     * either at 1080p or above, or an HDRip-or-better labelled HD
     * release. The caller probes the best stream of the partial
     * pool, so quality is still ranked among everything that has
     * already arrived; only slower sources are no longer waited on.
     */
    fun isInstantPlayStream(
        stream: Stream,
        maxQuality: String,
        warmedInfoHashes: Set<String> = emptySet()
    ): Boolean {
        if (stream.isTorrent() && !stream.isWarmedTorrent(warmedInfoHashes)) return false
        val candidate = stream.toBestMatchCandidate(0)
        if (candidate.tier < 1) return false
        if (candidate.effectiveResolution >= 1080) return true
        val capResolution = when (maxQuality.trim().uppercase()) {
            "", "ANY" -> Int.MAX_VALUE
            "4K", "2160P" -> 2160
            "1080P" -> 1080
            "720P" -> 720
            "480P" -> 480
            else -> maxQuality.filter { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE
        }
        return candidate.releaseRank >= 35 ||
            candidate.effectiveResolution >= capResolution
    }

    private val torrentSeedCountRegex =
        Regex("(?:👤|👥|🌱|(?i:seeds?:|seeders?:))\\s*(\\d{1,6})")

    /**
     * Advertised torrent seeders parsed from the stream's labels
     * (Torrentio and similar addons print them), or -1 when the
     * source gives none. More seeds means metadata arrives from
     * more peers at once and playback has more upload capacity.
     */
    fun torrentSeedCount(stream: Stream): Int =
        torrentSeedCountFromText(
            listOfNotNull(
                stream.behaviorHints?.filename,
                stream.name,
                stream.title,
                stream.description
            ).joinToString(" ")
        )

    private fun torrentSeedCountFromText(text: String): Int =
        torrentSeedCountRegex.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: -1

    /**
     * Audio-language labels detected in this stream's text (filename,
     * name, title, description): one label per language code the
     * ranking facts find, plus "Multi / Dual Audio" when the release
     * advertises multi/dual audio or carries two or more languages.
     * Used to build the player's live Desired-audio list.
     */
    fun detectedAudioLanguageLabels(stream: Stream): Set<String> {
        val text = listOfNotNull(
            stream.behaviorHints?.filename,
            stream.clientResolve?.filename,
            stream.name,
            stream.title,
            stream.description,
            stream.quality
        ).joinToString(" ")
        val codes = StreamRankingFacts.languagesOf(text)
        if (codes.isEmpty()) return emptySet()
        val codeToLabel = AUTO_PLAY_AUDIO_LANGUAGE_CODES.entries.associate { (label, code) -> code to label }
        val labels = linkedSetOf<String>()
        codes.forEach { code ->
            when (code) {
                "multi", "dual" -> labels += AUTO_PLAY_AUDIO_MULTI_LABEL
                else -> codeToLabel[code]?.let { labels += it }
            }
        }
        if (codes.count { it != "multi" && it != "dual" } >= 2) {
            labels += AUTO_PLAY_AUDIO_MULTI_LABEL
        }
        return labels
    }

    /**
     * Below the HD floor (sub-720p, or a CAM-class release) -- ClipBox
     * does not start a below-HD picture while a server that can bring
     * HD is still answering; callers defer it briefly instead.
     */
    fun isBelowHd(stream: Stream): Boolean =
        stream.toBestMatchCandidate(0).tier < 1

    /**
     * HLS delivery: an .m3u8 URL/filename, or an explicit HLS label.
     * Adaptive HLS plays lag-free and usually carries the best
     * bitrate ladder, so it ranks above progressive files at the
     * same resolution.
     */
    private fun Stream.isHlsStream(): Boolean {
        val urlCandidates = listOfNotNull(
            url,
            runCatching { getStreamUrl() }.getOrNull(),
            clientResolve?.stream?.raw?.filename,
            behaviorHints?.filename,
            clientResolve?.filename
        )
        if (urlCandidates.any { candidate ->
                candidate.substringBefore('?').substringBefore('#')
                    .lowercase().endsWith(".m3u8")
            }
        ) {
            return true
        }
        val labelText = listOfNotNull(name, title, quality)
            .joinToString(" ").lowercase()
        return labelText.contains("hls")
    }

    /**
     * Exact binge group for addons. For a local plugin, the stream whose identity tokens
     * still match after the next episode's own shared words are removed.
     * Only playable streams are considered, matching the autoplay selector.
     */
    fun selectBingeGroupMatch(
        streams: List<Stream>,
        targetBingeGroup: String,
        maxQuality: String = "ANY",
        maxSizeMb: Long = 0L
    ): Stream? {
        if (targetBingeGroup.isBlank()) return null
        val playableStreams = streams.filter { !it.isExternal() && isPlayable(it) }
            .filter { it.matchesStreamConstraints(maxQuality, maxSizeMb) }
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
    fun selectEarlyBingeGroupMatch(
        streams: List<Stream>,
        targetBingeGroup: String,
        maxQuality: String = "ANY",
        maxSizeMb: Long = 0L,
        originalCodeRaw: String? = null
    ): Stream? {
        if (targetBingeGroup.isBlank()) return null
        val visible = streams.filter { !it.isExternal() && it.matchesStreamConstraints(maxQuality, maxSizeMb) }
            .filterOutDisallowedAudioLanguages(originalCodeRaw)
        val exact = visible.firstOrNull { it.behaviorHints?.bingeGroup == targetBingeGroup }
        if (exact != null) return exact
        if (scraperIdFromPluginBingeGroup(targetBingeGroup) == null) return null
        return selectBingeGroupMatch(visible, targetBingeGroup, maxQuality, maxSizeMb)
    }

    /**
     * The exact stream the user last played for this video (see
     * LastPlayedStreamStore), matched against a freshly fetched list by
     * identity strength: infoHash+fileIdx, then URL, then addon + name /
     * filename. Only playable streams qualify. Returning it keeps the
     * same server + quality instead of re-running the regex ranking --
     * used for next-episode autoplay, in-player episode autoplay, and
     * next-episode prefetch so all three pick the stream that will
     * actually play. Null when nothing matches.
     */
    fun selectRememberedStream(
        streams: List<Stream>,
        remembered: LastPlayedStream?,
        maxQuality: String = "ANY",
        maxSizeMb: Long = 0L,
        originalCodeRaw: String? = null
    ): Stream? {
        if (remembered == null) return null
        val playable = streams.filter { !it.isExternal() && isPlayable(it) }
            .filter { it.matchesStreamConstraints(maxQuality, maxSizeMb) }
            .filterOutDisallowedAudioLanguages(originalCodeRaw)
        if (playable.isEmpty()) return null
        val rememberedHash = remembered.infoHash?.takeIf { it.isNotBlank() }?.lowercase()
        if (rememberedHash != null) {
            val byHash = playable.firstOrNull { candidate ->
                candidate.getEffectiveInfoHash()?.equals(rememberedHash, ignoreCase = true) == true &&
                    (remembered.fileIdx == null ||
                        candidate.getEffectiveFileIdx() == remembered.fileIdx)
            }
            if (byHash != null) return byHash
        }
        val rememberedUrl = remembered.streamUrl?.takeIf { it.isNotBlank() }
        if (rememberedUrl != null) {
            val byUrl = playable.firstOrNull { candidate ->
                candidate.url == rememberedUrl ||
                    runCatching { candidate.getStreamUrl() }.getOrNull() == rememberedUrl
            }
            if (byUrl != null) return byUrl
        }
        val rememberedName = remembered.streamName?.takeIf { it.isNotBlank() }
        val rememberedFilename = remembered.filename?.takeIf { it.isNotBlank() }
        if (rememberedName != null || rememberedFilename != null) {
            return playable.firstOrNull { candidate ->
                candidate.addonName.equals(remembered.addonName, ignoreCase = true) &&
                    ((rememberedName != null && candidate.name == rememberedName) ||
                        (rememberedFilename != null &&
                            candidate.behaviorHints?.filename == rememberedFilename))
            }
        }
        return null
    }

    /**
     * Same-release match for the next episode when the addon does not
     * provide a stable binge group (or it changed per episode): one
     * release episode filenames differ only in the episode number and
     * per-episode title, so candidates whose filename tokens (episode
     * tokens removed) mostly match the current stream are the same
     * release. Same addon preferred, then token score, then the normal
     * best-match ranking (audio preference included). Returns null when
     * nothing is close enough, leaving callers to fall through to the
     * regex search.
     */
    fun selectSameReleaseForNextEpisode(
        streams: List<Stream>,
        currentFilename: String?,
        preferredAddonName: String?,
        audioLanguages: List<String> = emptyList(),
        originalAudioLanguage: String? = null,
        maxQuality: String = "ANY",
        maxSizeMb: Long = 0L
    ): Stream? {
        @Suppress("NAME_SHADOWING") val audioLanguages = emptyList<String>()
        val currentTokens = FilenameEpisodeMatcher.releaseTokens(currentFilename)
        if (currentTokens.size < 4) return null
        val ranking = bestMatchComparatorFor(audioLanguages, originalAudioLanguage)
        class Scored(val stream: Stream, val index: Int, val score: Float)
        val scored = streams
            .filter { it.matchesStreamConstraints(maxQuality, maxSizeMb) }
            .filterOutDisallowedAudioLanguages(originalAudioLanguage)
            .keepPreferredAudio(audioLanguages, originalAudioLanguage)
            .mapIndexedNotNull { index, stream ->
            if (stream.isExternal() || !isPlayable(stream)) {
                null
            } else {
                val candidateFilename = FilenameEpisodeMatcher.streamFilename(stream)
                if (candidateFilename.isNullOrBlank() ||
                    candidateFilename.equals(currentFilename, ignoreCase = true)
                ) {
                    null
                } else {
                    val tokens = FilenameEpisodeMatcher.releaseTokens(candidateFilename)
                    val score = FilenameEpisodeMatcher.releaseTokenScore(currentTokens, tokens)
                    if (score >= 0.5f) Scored(stream, index, score) else null
                }
            }
        }
        if (scored.isEmpty()) return null
        val byRank = Comparator<Scored> { left, right ->
            ranking.compare(
                left.stream.toBestMatchCandidate(left.index, maxSizeMb),
                right.stream.toBestMatchCandidate(right.index, maxSizeMb)
            )
        }
        return scored.minWithOrNull(
            compareBy<Scored> { candidate ->
                if (candidate.stream.addonName.equals(preferredAddonName, ignoreCase = true)) 0 else 1
            }.thenByDescending { it.score }.thenComparator { left, right -> byRank.compare(left, right) }
        )?.stream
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
        maxSizeMb: Long = 0L,
        audioLanguages: List<String> = emptyList(),
        originalAudioLanguage: String? = null,
        warmedInfoHashes: Set<String> = emptySet(),
        // Test build (default there): torrent-only P2P streams rank
        // behind every direct stream at the same regex level and are
        // picked only when no direct stream fits -- a torrent pick has
        // to fetch torrent metadata before it can play, which dwarfs
        // any quality-ranking advantage. Regular builds keep the
        // quality-first ranking for torrents.
        preferDirectOverTorrentOnly: Boolean = false,
        // Explicit user language picks (desired-audio flow) pass false:
        // the user asked for that language, eviction must not hide it.
        applyAudioLanguageEviction: Boolean = true
    ): Stream? = rankedAutoPlayCandidates(
        streams, mode, regexPattern, source, installedAddonNames, selectedAddons,
        selectedPlugins, preferredBingeGroup, preferBingeGroupInSelection, bingeGroupOnly,
        maxQuality, maxSizeMb, audioLanguages, originalAudioLanguage, warmedInfoHashes,
        preferDirectOverTorrentOnly, applyAudioLanguageEviction
    ).firstOrNull()

    /**
     * The selector's full ranking (regex, tiers, quality, size,
     * addon order) as an ordered candidate list -- the same prioritisation
     * normal playback uses to pick its first stream. Callers that need a
     * filtered subset (e.g. a desired audio language) apply their filter
     * to this order and take the head, instead of reinventing ranking.
     */
    fun rankedAutoPlayCandidates(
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
        maxSizeMb: Long = 0L,
        audioLanguages: List<String> = emptyList(),
        originalAudioLanguage: String? = null,
        warmedInfoHashes: Set<String> = emptySet(),
        preferDirectOverTorrentOnly: Boolean = false,
        applyAudioLanguageEviction: Boolean = true
    ): List<Stream> {
        if (streams.isEmpty()) return emptyList()
        // The starting video's audio language is not a criterion (SecondaryAudioController adds it).
        @Suppress("NAME_SHADOWING") val audioLanguages = emptyList<String>()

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
        val flooredStreams = when (effectiveSource) {
            StreamAutoPlaySource.ALL_SOURCES -> streams
            StreamAutoPlaySource.INSTALLED_ADDONS_ONLY -> streams.filter { it.serverTarget != null || isAddonStream(it) }
            StreamAutoPlaySource.ENABLED_PLUGINS_ONLY -> streams.filter { !isAddonStream(it) }
        }.filterOutBelowQualitySizeFloors(isEpisode = false)
        val sourceScopedStreams = if (applyAudioLanguageEviction) {
            flooredStreams.filter {
                it.isAllowedAudioLanguage(originalAudioLanguage) ||
                    it.matchesPreferredAudio(audioLanguages, originalAudioLanguage)
            }
        } else {
            flooredStreams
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
            // Binge matches deliberately ignore source/addon/plugin
            // filters (a persisted group must auto-play regardless);
            // only the quality/size floors still apply.
            val bingeGroupMatch = selectBingeGroupMatch(
                streams.filterOutBelowQualitySizeFloors(isEpisode = false)
                    .filterOutDisallowedAudioLanguages(originalAudioLanguage)
                    .keepPreferredAudio(audioLanguages, originalAudioLanguage),
                targetBingeGroup, maxQuality, maxSizeMb
            )
            if (bingeGroupMatch != null) return listOf(bingeGroupMatch)
            // When bingeGroupOnly is set (MANUAL mode with only binge-group
            // preference enabled), don't fall back to a non-matching stream —
            // return null so the caller shows the stream picker instead.
            if (bingeGroupOnly) return emptyList()
        }

        if (bingeGroupOnly) return emptyList()

        if (candidateStreams.isEmpty()) return emptyList()

        if (mode == StreamAutoPlayMode.MANUAL) return emptyList()

        // Quality/size caps are hard limits: when caps are set, only
        // streams within them are selectable. If nothing fits, return
        // null (the caller opens the picker) instead of silently playing
        // an oversized stream the user explicitly capped out. Streams
        // with unknown size/quality still pass the caps.
        val selectionPool = if (maxQuality != "ANY" || maxSizeMb > 0L) {
            candidateStreams.filter { stream ->
                stream.matchesStreamConstraints(maxQuality, maxSizeMb) ||
                    // Test build: a warmed torrent (metadata already
                    // fetched on the detail page) is exempt from the
                    // size cap -- the cap exists to skip oversized
                    // releases that open slowly, but a warmed torrent
                    // opens in seconds; filtering it out left autoplay
                    // walking slow direct streams while the same
                    // torrent tapped manually started right away.
                    // The quality cap still applies.
                    (preferDirectOverTorrentOnly &&
                        stream.isWarmedTorrent(warmedInfoHashes) &&
                        stream.matchesStreamConstraints(maxQuality, 0L))
            }
        } else {
            candidateStreams
        }

        fun ordered(selectionPool: List<Stream>): List<Stream> = when (mode) {
            StreamAutoPlayMode.MANUAL -> emptyList()
            StreamAutoPlayMode.FIRST_STREAM -> {
                // The same preference order selectAutoPlayStream used to
                // return from: warmed torrents first, then direct, then
                // the rest (direct-first only in test-build mode) -- as a
                // full ordering for filtered callers.
                val playable = selectionPool.filter { isPlayable(it) }
                if (preferDirectOverTorrentOnly) {
                    playable.filter { it.isWarmedTorrent(warmedInfoHashes) } +
                        playable.filter { !it.isTorrent() && !it.isWarmedTorrent(warmedInfoHashes) } +
                        playable.filter { it.isTorrent() && !it.isWarmedTorrent(warmedInfoHashes) }
                } else {
                    playable
                }
            }
            StreamAutoPlayMode.REGEX_MATCH -> {
                // Regex compilation, lookahead-exclusion extraction and the
                // searchable text (including filenames, so server streams
                // are filtered by their real quality) live in
                // matchesAutoPlayRegex, shared with the other
                // auto-selection paths.
                //
                // The pattern (preset or custom) orders the pool instead
                // of filtering it: preset-matching streams rank first,
                // everything else stays behind them in the same best-match
                // order -- still ahead of opening the picker. Caps, source
                // and playability remain the hard gates (selectionPool
                // above); inside a group the ranking is tier, prefix,
                // resolution, audio language, audio format, then codec
                // -- see bestMatchComparator.
                val rankedMatches = selectionPool
                    .filter { isPlayable(it) }
                    .mapIndexed { index, stream ->
                        stream.toBestMatchCandidate(index, maxSizeMb) to
                            matchesAutoPlayRegex(stream, regexPattern)
                    }
                val ranking = bestMatchComparatorFor(
                    audioLanguages,
                    originalAudioLanguage,
                    warmedInfoHashes,
                    warmedBeforeSizeLimit = preferDirectOverTorrentOnly
                )
                val pairRanking = Comparator<Pair<BestMatchCandidate, Boolean>> { left, right ->
                    ranking.compare(left.first, right.first)
                }
                // Direct-first (test build): within the regex-matching
                // group -- and within the overall pool when nothing
                // matches -- the best direct stream beats every
                // torrent-only stream; torrents are the last resort.
                fun orderGroup(candidates: List<Pair<BestMatchCandidate, Boolean>>): List<Stream> {
                    val pool = if (preferDirectOverTorrentOnly) {
                        candidates.filter {
                            !it.first.stream.isTorrent() || it.first.stream.isWarmedTorrent(warmedInfoHashes)
                        }.ifEmpty { candidates }
                    } else {
                        candidates
                    }
                    return pool.sortedWith(pairRanking).map { it.first.stream }
                }
                // Test build: a warmed torrent competes in the regex
                // group even when its sparse labels miss the pattern.
                // Torrentio streams often carry little more than a
                // quality tag -- no audio-language data, sometimes no
                // release prefix a stricter pattern expects -- so the
                // pattern alone used to bury them behind regex-matching
                // direct streams that then took a minute to fail,
                // while the same torrent tapped manually started in
                // seconds. ClipBox has no filename-pattern gate on its
                // fast path (it ranks by quality/speed and falls back
                // on stall); the test build mirrors that for warmed
                // torrents, whose metadata wait is already paid. Cold
                // torrents stay behind the regex group as before, and
                // regular builds keep the pattern grouping.
                val regexMatches = rankedMatches.filter { it.second }
                val regexGroup = if (preferDirectOverTorrentOnly && regexMatches.isNotEmpty()) {
                    rankedMatches.filter {
                        it.second || it.first.stream.isWarmedTorrent(warmedInfoHashes)
                    }
                } else {
                    regexMatches
                }
                val ordered = orderGroup(regexGroup)
                // Everything else stays behind the regex group in the same
                // best-match order, so filtered callers keep trying in
                // ranked sequence instead of giving up after one pick.
                val rest = orderGroup(rankedMatches.filter { it.first.stream !in ordered }
                    .map { it.first to it.second })
                ordered + rest
            }

        }
        // The chosen language comes first: quality and delivery only order streams within it.
        return selectionPool
            .groupBy { it.preferredAudioFit(audioLanguages, originalAudioLanguage) }
            .entries.sortedByDescending { it.key }
            .flatMap { ordered(it.value) }
    }
}
