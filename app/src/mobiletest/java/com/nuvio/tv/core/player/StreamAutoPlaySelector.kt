package com.nuvio.tv.core.player

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.diagnostics.SessionRecorder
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

// Test build: warmed torrents are exempt from the size cap (their
// metadata wait is already paid), but only up to this ceiling.
// Beyond it a release is a giant remux whose sustained bitrate and
// data cost dwarf any start-time saving -- autoplay must never pick
// a 16 GB file over a normal stream just because it was warmed.
internal const val WARMED_TORRENT_SIZE_EXEMPTION_CEILING_MB = 2_560L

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
        // Hard cap by design: on the target device files over
        // ~2500 MB almost never reach playback, so oversized
        // releases are excluded before ranking (ranking still picks
        // the best resolution among within-cap streams).
        if (size != null && size > maxSizeMb * 1024L * 1024L) return false
    }
    return true
}

/**
 * Display-list variant for the Sources page: only streams within the
 * quality/size limit are shown (unknown size/quality still passes).
 * No fallback — when nothing fits, the list is simply empty.
 */
private val DURATION_HOURS_MINUTES_REGEX = Regex("""(?i)(\d{1,2})\s*h(?:ours?)?\s*(\d{1,2})\s*m(?:in(?:utes?)?)?\b""")
private val DURATION_COLON_REGEX = Regex("""(\d{1,2}):([0-5]\d):([0-5]\d)(?![\d:])""")
private val DURATION_MINUTES_REGEX = Regex("""(?i)(\d{2,4})\s*(?:min|mins|minutes)\b""")

/** Runtime hinted in release text ("1h45m", "105min", "1:45:00"), in minutes. */
internal fun parseDurationHintMinutes(text: String): Int? {
    DURATION_HOURS_MINUTES_REGEX.find(text)?.let { m ->
        val h = m.groupValues[1].toIntOrNull() ?: return@let
        val min = m.groupValues[2].toIntOrNull() ?: return@let
        val total = h * 60 + min
        if (min < 60 && total in 5..800) return total
    }
    DURATION_COLON_REGEX.find(text)?.let { m ->
        val h = m.groupValues[1].toIntOrNull() ?: return@let
        val min = m.groupValues[2].toIntOrNull() ?: return@let
        val total = h * 60 + min
        if (total in 5..800) return total
    }
    DURATION_MINUTES_REGEX.find(text)?.let { m ->
        val total = m.groupValues[1].toIntOrNull() ?: return@let
        if (total in 10..800) return total
    }
    return null
}

private fun Stream.streamRankingText(): String = listOfNotNull(
    behaviorHints?.filename,
    clientResolve?.filename,
    name,
    title,
    description,
    quality
).joinToString(" ")

private fun declaredResolutionOf(text: String, stream: Stream): Int =
    maxOf(stream.streamQualityValueOrNull() ?: 0, StreamRankingFacts.parse(text).resolution)

/** Declared resolution (640p+ labels count as written; CAM adjustment not applied). */
internal fun Stream.declaredResolutionValue(): Int = declaredResolutionOf(streamRankingText(), this)

internal fun Stream.isBelow480Declared(): Boolean = declaredResolutionValue() in 1..479

/**
 * True when this file clearly is not the title (wrong/short upload):
 * its hinted runtime differs grossly from the title's runtime, or
 * (no hint) a >=720p file is far too small to contain the title at
 * any plausible bitrate. Tolerances are generous -- CAM prints and
 * other sources trimming a few minutes (or longer cuts adding some)
 * still pass; only gross mismatches (a 34-minute file for a
 * 105-minute movie) are rejected. Nothing is hardcoded per title:
 * the expected runtime always comes from the title's own metadata.
 */
internal fun Stream.isRuntimeMismatched(expectedMinutes: Int): Boolean {
    if (expectedMinutes <= 0) return false
    val text = streamRankingText()
    val hint = parseDurationHintMinutes(text)
    if (hint != null) {
        val slackLow = maxOf(12.0, expectedMinutes * 0.18)
        val slackHigh = maxOf(20.0, expectedMinutes * 0.25)
        return hint < expectedMinutes - slackLow || hint > expectedMinutes + slackHigh
    }
    val size = streamSizeBytesOrNull() ?: return false
    if (declaredResolutionOf(text, this) < 720) return false
    // 0.6 Mbps floor: generous to legit heavily-compressed HD.
    val minBytes = expectedMinutes.toLong() * 60L * 600_000L / 8L
    return size < minBytes
}

internal fun List<Stream>.filterByStreamConstraints(maxQuality: String, maxSizeMb: Long): List<Stream> {
    if (maxQuality.equals("ANY", ignoreCase = true) && maxSizeMb <= 0L) return this
    return filter { it.matchesStreamConstraints(maxQuality, maxSizeMb) }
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

private val TRAILER_LIKE_WORD_REGEX = Regex(
    "\\b(trailers?|teasers?|samples?|preview)\\b",
    RegexOption.IGNORE_CASE
)

/** Files at or below this size are trailers/samples, not features. */
private const val TRAILER_LIKE_MAX_BYTES = 40L * 1024L * 1024L

/**
 * True for trailer/sample/preview entries and tiny sample-sized
 * files. Addons routinely list a movie's 13 MB trailer alongside
 * the feature; without this gate such an entry can win autoplay --
 * at the same resolution/release its seed count outranks a direct
 * stream's unknown seeds in the ranking -- and playback then waits
 * for megabytes of a one-seed trailer to arrive before anything
 * plays. Test-build selection and warming exclude these while any
 * real stream exists (manual picking is unaffected).
 */
internal fun Stream.isTrailerOrSampleLike(): Boolean {
    val sizeBytes = streamSizeBytesOrNull()
    if (sizeBytes != null && sizeBytes in 1..TRAILER_LIKE_MAX_BYTES) return true
    return TRAILER_LIKE_WORD_REGEX.containsMatchIn(autoPlaySearchableText())
}

private val HEVC_WORD_REGEX = Regex("\\b(hevc|x265|h\\.265)\\b", RegexOption.IGNORE_CASE)

private val TEN_BIT_WORD_REGEX = Regex(
    "10-?bit|main\\s?10|\\bhdr\\b|dolby|\\bdv\\b",
    RegexOption.IGNORE_CASE
)

/**
 * Likely HEVC 10-bit (Main10/HDR) from the stream's labels. Some
 * devices (tablets on MediaTek silicon especially) fail these at
 * the decoder with MediaCodec errors, so no first frame ever
 * renders and every fallback attempt burns its full timeout.
 */
internal fun Stream.isHevc10BitLike(): Boolean {
    val text = autoPlaySearchableText()
    return HEVC_WORD_REGEX.containsMatchIn(text) && TEN_BIT_WORD_REGEX.containsMatchIn(text)
}

/**
 * Test-build gate: is HEVC 10-bit playback blocked on this device?
 * Starts from the decoder list, then learns at runtime -- the
 * first MediaCodec video failure against an HEVC stream blocks
 * the class for the rest of the session (the selector then ranks
 * such streams last while any decodable stream exists).
 */
internal object Hevc10BitGate {

    @Volatile
    private var declaredUnsupported = false

    @Volatile
    private var learnedFailed = false

    @Volatile
    private var learnedFailedNames: Set<String> = emptySet()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        try {
            if (initialized) return
            initialized = true
            declaredUnsupported = !hasMain10HevcDecoder()
            if (declaredUnsupported) {
                SessionRecorder.log("codec", "hevc10_bit declared_unsupported=true")
            }
        } catch (_: Throwable) {
            // Best-effort: unknown support must never block playback.
            declaredUnsupported = false
        }
    }

    fun markFailed() {
        if (!learnedFailed) {
            learnedFailed = true
            SessionRecorder.log("codec", "hevc10_bit learned_failed=true")
        }
    }

    /**
     * Some servers (PenguPlay packs especially) hide the codec in
     * their labels, so text-based HEVC10 detection misses them.
     * Remember the exact stream names that died at the decoder
     * this session and keep them out of later picks while any
     * alternative exists.
     */
    fun markFailedStreamName(name: String?) {
        val normalized = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return
        if (normalized !in learnedFailedNames) {
            learnedFailedNames = learnedFailedNames + normalized
            SessionRecorder.log("codec", "hevc10_bit learned_failed_name=$normalized")
        }
    }

    fun isLearnedFailedName(stream: Stream): Boolean =
        learnedFailedNames.isNotEmpty() &&
            stream.name?.trim()?.lowercase() in learnedFailedNames

    fun isBlocked(): Boolean = learnedFailed || (initialized && declaredUnsupported)

    fun isBlockedStream(stream: Stream): Boolean = isBlocked() && stream.isHevc10BitLike()

    private fun hasMain10HevcDecoder(): Boolean {
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        for (info in codecList.codecInfos) {
            if (info.isEncoder) continue
            if (info.supportedTypes.none { it.equals("video/hevc", ignoreCase = true) }) continue
            val caps = info.getCapabilitiesForType("video/hevc")
            if (caps.profileLevels.any { it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 }) {
                return true
            }
        }
        return false
    }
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
    "Gujarati" to "gu",
    "Urdu" to "ur",
    "Spanish" to "es",
    "French" to "fr",
    "German" to "de",
    "Italian" to "it",
    "Portuguese" to "pt",
    "Russian" to "ru",
    "Japanese" to "ja",
    "Korean" to "ko",
    "Chinese" to "zh",
    "Arabic" to "ar",
    "Turkish" to "tr",
    "Indonesian" to "id",
    "Thai" to "th",
    "Vietnamese" to "vi",
    "Dutch" to "nl",
    "Polish" to "pl",
    "Ukrainian" to "uk",
    "Hebrew" to "he",
    "Persian" to "fa",
    "Swedish" to "sv"
)

internal const val AUTO_PLAY_AUDIO_MULTI_LABEL = "Multi / Dual Audio"

/** "Original" preference: boost streams in the content's original language. */
internal const val AUTO_PLAY_AUDIO_ORIGINAL_LABEL = "Original"

internal val AUTO_PLAY_AUDIO_LANGUAGE_LABELS: List<String> =
    AUTO_PLAY_AUDIO_LANGUAGE_CODES.keys.toList() + AUTO_PLAY_AUDIO_MULTI_LABEL + AUTO_PLAY_AUDIO_ORIGINAL_LABEL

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
    "hebrew" to "he", "heb" to "he",
    "gujarati" to "gu", "guj" to "gu",
    "urdu" to "ur", "urd" to "ur",
    "odia" to "or", "oriya" to "or", "ori" to "or",
    "assamese" to "as", "asm" to "as",
    "nepali" to "ne", "nep" to "ne",
    "sinhala" to "si", "sin" to "si",
    "persian" to "fa", "farsi" to "fa", "fas" to "fa", "per" to "fa",
    "ukrainian" to "uk", "ukr" to "uk",
    "swedish" to "sv", "swe" to "sv",
    "danish" to "da", "dan" to "da",
    "finnish" to "fi", "fin" to "fi",
    "norwegian" to "no", "nor" to "no",
    "greek" to "el", "ell" to "el", "gre" to "el",
    "czech" to "cs", "ces" to "cs", "cze" to "cs",
    "hungarian" to "hu", "hun" to "hu",
    "romanian" to "ro", "ron" to "ro", "rum" to "ro",
    "bulgarian" to "bg", "bul" to "bg",
    "croatian" to "hr", "hrv" to "hr",
    "serbian" to "sr", "srp" to "sr",
    "slovak" to "sk", "slk" to "sk",
    "slovenian" to "sl", "slv" to "sl",
    "estonian" to "et", "est" to "et",
    "latvian" to "lv", "lav" to "lv",
    "lithuanian" to "lt", "lit" to "lt",
    "icelandic" to "is", "isl" to "is",
    "irish" to "ga", "gle" to "ga",
    "welsh" to "cy", "cym" to "cy", "wel" to "cy",
    "catalan" to "ca", "cat" to "ca"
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
            else -> (AUTO_PLAY_AUDIO_LANGUAGE_CODES[label] ?:
                normalizeOriginalAudioLanguageCode(label))?.let {
                it in normalizedLanguages
            } == true
        }
        if (matched) {
            val bonus = if (label.equals(AUTO_PLAY_AUDIO_MULTI_LABEL, ignoreCase = true)) languages.size else 0
            best = maxOf(best, rankScore + bonus)
        }
    }
    return best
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
     * then (test build only) advertised torrent seeders — more
     * seeds fetch torrent metadata faster — then HDR/DV labelling,
     * larger file (bitrate proxy at equal quality), and finally
     * the presented server order.
     */
    private val bestMatchComparator: Comparator<BestMatchCandidate> =
        compareByDescending<BestMatchCandidate> { it.tier }
            .thenByDescending { it.effectiveResolution }
            .thenByDescending { if (it.withinSizeLimit) 1 else 0 }
            .thenByDescending { if (it.stream.isDebridCached()) 1 else 0 }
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
                .thenByDescending { if (it.stream.isDebridCached()) 1 else 0 }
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
                .thenByDescending { if (it.stream.isDebridCached()) 1 else 0 }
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
            seeds = if (BuildConfig.IS_TEST_BUILD) torrentSeedCountFromText(text) else -1,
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
    fun selectBestMatch(streams: List<Stream>): Stream? =
        streams.mapIndexed { index, stream -> stream.toBestMatchCandidate(index) }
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
    /** Debrid-cached: the provider already holds the file, so it
     * starts like a CDN link with no swarm/metadata wait. */
    private fun Stream.isDebridCached(): Boolean =
        debridCacheStatus?.state == StreamDebridCacheState.CACHED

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
        preferDirectOverTorrentOnly: Boolean = BuildConfig.IS_TEST_BUILD,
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
        maxSizeMb: Long = 0L
    ): Stream? {
        if (targetBingeGroup.isBlank()) return null
        val visible = streams.filter { !it.isExternal() && it.matchesStreamConstraints(maxQuality, maxSizeMb) }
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
        maxSizeMb: Long = 0L
    ): Stream? {
        if (remembered == null) return null
        val playable = streams.filter { !it.isExternal() && isPlayable(it) }
            .filter { it.matchesStreamConstraints(maxQuality, maxSizeMb) }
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
        val currentTokens = FilenameEpisodeMatcher.releaseTokens(currentFilename)
        if (currentTokens.size < 4) return null
        val ranking = bestMatchComparatorFor(audioLanguages, originalAudioLanguage)
        class Scored(val stream: Stream, val index: Int, val score: Float)
        val scored = streams
            .filter { it.matchesStreamConstraints(maxQuality, maxSizeMb) }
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
        expectedRuntimeMinutes: Int? = null,
        // Test build (default there): torrent-only P2P streams rank
        // behind every direct stream at the same regex level and are
        // picked only when no direct stream fits -- a torrent pick has
        // to fetch torrent metadata before it can play, which dwarfs
        // any quality-ranking advantage. Regular builds keep the
        // quality-first ranking for torrents.
        preferDirectOverTorrentOnly: Boolean = BuildConfig.IS_TEST_BUILD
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
            val bingeGroupMatch = selectBingeGroupMatch(streams, targetBingeGroup, maxQuality, maxSizeMb)
            if (bingeGroupMatch != null) return bingeGroupMatch
            // When bingeGroupOnly is set (MANUAL mode with only binge-group
            // preference enabled), don't fall back to a non-matching stream —
            // return null so the caller shows the stream picker instead.
            if (bingeGroupOnly) return null
        }

        if (bingeGroupOnly) return null

        if (candidateStreams.isEmpty()) return null

        if (mode == StreamAutoPlayMode.MANUAL) return null

        // Quality/size caps are hard limits: when caps are set, only
        // streams within them are selectable. If nothing fits, return
        // null (the caller opens the picker) instead of silently playing
        // an oversized stream the user explicitly capped out. Streams
        // with unknown size/quality still pass the caps.
        val cappedPool = if (maxQuality != "ANY" || maxSizeMb > 0L) {
            candidateStreams.filter { stream ->
                stream.matchesStreamConstraints(maxQuality, maxSizeMb) ||
                    // Test build: a warmed torrent (metadata already
                    // fetched on the detail page) is exempt from the
                    // size cap -- the cap exists to skip oversized
                    // releases that open slowly, but a warmed torrent
                    // opens in seconds; filtering it out left autoplay
                    // walking slow direct streams while the same
                    // torrent tapped manually started right away.
                    // The quality cap still applies, and the exemption
                    // itself is ceilinged (see the constant above).
                    (preferDirectOverTorrentOnly &&
                        stream.isWarmedTorrent(warmedInfoHashes) &&
                        stream.matchesStreamConstraints(maxQuality, 0L) &&
                        (stream.streamSizeBytesOrNull()?.let { size ->
                            size <= WARMED_TORRENT_SIZE_EXEMPTION_CEILING_MB * 1024L * 1024L
                        } ?: true))
            }
        } else {
            candidateStreams
        }
        // Test build: never autoplay a trailer/sample (or a tiny
        // sample-sized file) while a real stream exists. Covers the
        // probe lock, the final pick and FIRST_STREAM alike, since
        // all read this pool. If everything is trailer-like the
        // pool is kept unchanged rather than playing nothing.
        val trailerFilteredPool = cappedPool.filterNot { it.isTrailerOrSampleLike() }.ifEmpty { cappedPool }
        // Test build on a device proven unable to decode HEVC
        // 10-bit (decoder list, or a MediaCodec failure learned
        // this session): those streams die at the decoder, so
        // they rank below every decodable stream while one exists.
        // Covers probe, final pick, FIRST_STREAM and fallback.
        val hevcFilteredPool = if (preferDirectOverTorrentOnly && Hevc10BitGate.isBlocked()) {
            trailerFilteredPool.filterNot { it.isHevc10BitLike() }.ifEmpty { trailerFilteredPool }
        } else {
            trailerFilteredPool
        }
        // Never autoplay sub-480p files or runtime-mismatched uploads
        // (wrong/short files) while a plausible alternative exists.
        // Unknown resolution/runtime is kept: cannot prove it bad.
        val sdFilteredPool = hevcFilteredPool.filterNot { it.isBelow480Declared() }.ifEmpty { hevcFilteredPool }
        val runtimeFilteredPool = if (expectedRuntimeMinutes != null && expectedRuntimeMinutes > 0) {
            sdFilteredPool.filterNot { it.isRuntimeMismatched(expectedRuntimeMinutes) }.ifEmpty { sdFilteredPool }
        } else {
            sdFilteredPool
        }
        val selectionPool = if (preferDirectOverTorrentOnly) {
            runtimeFilteredPool.filterNot { Hevc10BitGate.isLearnedFailedName(it) }
                .ifEmpty { runtimeFilteredPool }
        } else {
            runtimeFilteredPool
        }

        return when (mode) {
            StreamAutoPlayMode.MANUAL -> null
            StreamAutoPlayMode.FIRST_STREAM -> {
                // Ranked like REGEX_MATCH (resolution first, then
                // warmed/cached readiness) instead of first-arrived:
                // arrival order is addon speed, not quality, and used
                // to start 360p/566p web streams while a ready 1080p
                // sat later in the pool.
                val playable = selectionPool.filter { isPlayable(it) }
                playable
                    .mapIndexed { index, stream -> stream.toBestMatchCandidate(index, maxSizeMb) }
                    .minWithOrNull(
                        bestMatchComparatorFor(
                            audioLanguages,
                            originalAudioLanguage,
                            warmedInfoHashes,
                            warmedBeforeSizeLimit = preferDirectOverTorrentOnly
                        )
                    )?.stream
                    ?: playable.firstOrNull()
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
                // order — still ahead of opening the picker. Caps, source
                // and playability remain the hard gates (selectionPool
                // above); inside a group the ranking is tier, prefix,
                // resolution, audio language, audio format, then codec
                // — see bestMatchComparator.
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
                // Quality first, readiness breaks ties: the ranking
                // leads with resolution, so a 1080p torrent beats a
                // 720p/566p/360p direct stream. The old direct-first
                // pool filter excluded every non-warmed torrent
                // (debrid-cached 1080p included) and forced those
                // low-resolution picks while better servers sat in
                // the pool. Readiness still matters at equal
                // resolution: among same-height candidates prefer
                // direct links, warmed torrents and debrid-cached
                // files (no metadata wait) over cold torrents.
                fun pickBestPair(
                    candidates: List<Pair<BestMatchCandidate, Boolean>>
                ): Pair<BestMatchCandidate, Boolean>? {
                    if (candidates.isEmpty()) return null
                    val bestOverall = candidates.minWithOrNull(pairRanking) ?: return null
                    if (!preferDirectOverTorrentOnly) return bestOverall
                    val ready = candidates.filter {
                        val s = it.first.stream
                        !s.isTorrent() || s.isWarmedTorrent(warmedInfoHashes) || s.isDebridCached()
                    }
                    val bestReady = ready.minWithOrNull(pairRanking) ?: return bestOverall
                    return if (bestReady.first.effectiveResolution >= bestOverall.first.effectiveResolution) {
                        bestReady
                    } else {
                        bestOverall
                    }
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
                val groupPick = pickBestPair(regexGroup)
                val overallPick = pickBestPair(rankedMatches)
                // The regex group only wins when it reaches the same
                // resolution as the overall best -- a matching 720p
                // must not bury a non-matching 1080p.
                val chosen = if (groupPick != null &&
                    (overallPick == null || groupPick.first.effectiveResolution >= overallPick.first.effectiveResolution)
                ) {
                    groupPick
                } else {
                    overallPick
                }
                chosen?.first?.stream
            }

        }
    }
}
