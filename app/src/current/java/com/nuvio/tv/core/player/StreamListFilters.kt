package com.nuvio.tv.core.player

import com.nuvio.tv.core.streams.StreamRankingFacts
import com.nuvio.tv.domain.model.Stream

/* Filters used by the test app's server lists. */

/** Warmed torrents up to this size stay eligible above the quality cap. */
internal const val WARMED_TORRENT_SIZE_EXEMPTION_CEILING_MB = 2_560L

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
