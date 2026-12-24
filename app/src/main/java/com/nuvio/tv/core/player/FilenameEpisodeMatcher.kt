package com.nuvio.tv.core.player

import com.nuvio.tv.domain.model.Stream
import java.net.URLDecoder

object FilenameEpisodeMatcher {

    /**
     * Recognized patterns (case-insensitive):
     *  - S01E03, S1E3, s01e03
     *  - S 01 E 03, S 1 E 3
     *  - 1x03, 01x03
     *  - E03, EP03, Ep 03, EP.03 (episode-only, no season)
     */
    fun buildNextFilename(
        filename: String,
        currentSeason: Int?,
        currentEpisode: Int,
        nextSeason: Int?,
        nextEpisode: Int
    ): String? {
        if (filename.isBlank()) return null

        // Try each pattern from most specific to least specific.
        // Return on first match to avoid replacing unrelated numbers.
        for (pattern in patterns) {
            val result = pattern.replace(
                filename, currentSeason, currentEpisode, nextSeason, nextEpisode
            )
            if (result != null) return result
        }
        return null
    }

    /**
     * Checks whether a candidate filename matches the expected next filename.
     * Comparison is case-insensitive.
     */
    fun matches(candidateFilename: String?, expectedFilename: String?): Boolean {
        if (candidateFilename.isNullOrBlank() || expectedFilename.isNullOrBlank()) return false
        return candidateFilename.equals(expectedFilename, ignoreCase = true)
    }


    private interface EpisodePattern {
        fun replace(
            filename: String,
            currentSeason: Int?,
            currentEpisode: Int,
            nextSeason: Int?,
            nextEpisode: Int
        ): String?
    }

    private val sXeY = object : EpisodePattern {
        // Matches S, optional space, season digits, E, optional space, episode digits
        private val regex = Regex(
            """(?i)(S)\s*(\d{1,3})\s*(E)\s*(\d{1,4})"""
        )

        override fun replace(
            filename: String,
            currentSeason: Int?,
            currentEpisode: Int,
            nextSeason: Int?,
            nextEpisode: Int
        ): String? {
            if (currentSeason == null) return null
            val match = regex.find(filename) ?: return null
            val matchedSeason = match.groupValues[2].toIntOrNull() ?: return null
            val matchedEpisode = match.groupValues[4].toIntOrNull() ?: return null
            if (matchedSeason != currentSeason || matchedEpisode != currentEpisode) return null

            // Preserve the original zero-padding width
            val seasonWidth = match.groupValues[2].length
            val episodeWidth = match.groupValues[4].length
            val nextSeasonStr = (nextSeason ?: currentSeason).toString().padStart(seasonWidth, '0')
            val nextEpisodeStr = nextEpisode.toString().padStart(episodeWidth, '0')

            // Reconstruct with same S/E casing and spacing
            val replacement = "${match.groupValues[1]}${nextSeasonStr}${match.groupValues[3]}${nextEpisodeStr}"
            return filename.replaceRange(match.range, replacement)
        }
    }

    private val seasonXepisode = object : EpisodePattern {
        private val regex = Regex("""(?<!\d)(\d{1,2})[xX](\d{1,4})""")

        override fun replace(
            filename: String,
            currentSeason: Int?,
            currentEpisode: Int,
            nextSeason: Int?,
            nextEpisode: Int
        ): String? {
            if (currentSeason == null) return null
            val match = regex.find(filename) ?: return null
            val matchedSeason = match.groupValues[1].toIntOrNull() ?: return null
            val matchedEpisode = match.groupValues[2].toIntOrNull() ?: return null
            if (matchedSeason != currentSeason || matchedEpisode != currentEpisode) return null

            val seasonWidth = match.groupValues[1].length
            val episodeWidth = match.groupValues[2].length
            val sep = filename[match.range.first + match.groupValues[1].length]
            val replacement = "${(nextSeason ?: currentSeason).toString().padStart(seasonWidth, '0')}${sep}${nextEpisode.toString().padStart(episodeWidth, '0')}"
            return filename.replaceRange(match.range, replacement)
        }
    }

    private val episodeOnly = object : EpisodePattern {
        private val regex = Regex("""(?i)\b(E[Pp]?)[.\s]?(\d{1,4})\b""")

        override fun replace(
            filename: String,
            currentSeason: Int?,
            currentEpisode: Int,
            nextSeason: Int?,
            nextEpisode: Int
        ): String? {
            val match = regex.find(filename) ?: return null
            val matchedEpisode = match.groupValues[2].toIntOrNull() ?: return null
            if (matchedEpisode != currentEpisode) return null

            val episodeWidth = match.groupValues[2].length
            val prefix = match.groupValues[1]
            val separator = filename.substring(
                match.range.first + prefix.length,
                match.range.first + prefix.length + (match.value.length - prefix.length - match.groupValues[2].length)
            )
            val replacement = "$prefix$separator${nextEpisode.toString().padStart(episodeWidth, '0')}"
            return filename.replaceRange(match.range, replacement)
        }
    }

    /**
     * Best available filename for a stream: the addon declared filename,
     * then the last URL path segment (extension required so API endpoints
     * do not pose as filenames), then the first line of the stream name.
     * Many addons leave behaviorHints.filename empty while the URL still
     * carries the release name.
     */
    fun streamFilename(stream: Stream): String? {
        stream.behaviorHints?.filename?.takeIf { it.isNotBlank() }?.let { return it }
        val url = stream.getStreamUrl() ?: stream.url
        if (!url.isNullOrBlank()) {
            val last = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
            if (last.isNotBlank()) {
                val decoded = runCatching { URLDecoder.decode(last, "UTF-8") }.getOrDefault(last)
                if (decoded.contains('.')) return decoded
            }
        }
        return stream.name?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
    }

    /**
     * Release-identity tokens of a filename: lowercase alphanumeric words
     * with the extension, episode-number tokens and bare numbers removed
     * (years kept). Two episodes of one release share almost all tokens;
     * only the episode number and the per-episode title differ.
     */
    fun releaseTokens(filename: String?): Set<String> {
        if (filename.isNullOrBlank()) return emptySet()
        val base = filename.substringBeforeLast('.', filename).lowercase()
        return base.split(Regex("[^a-z0-9]+")).filterTo(LinkedHashSet()) { token ->
            token.isNotEmpty() && !isEpisodeToken(token) && !isBareNumberToken(token)
        }
    }

    /** Jaccard similarity of two release-token sets (0=unrelated, 1=identical). */
    fun releaseTokenScore(a: Set<String>, b: Set<String>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val union = a.union(b).size
        if (union == 0) return 0f
        return a.intersect(b).size.toFloat() / union.toFloat()
    }

    private val seasonEpisodeToken = Regex("""^s\d{1,3}e\d{1,4}$""")
    private val episodeToken = Regex("""^e\d{1,4}$""")
    private val episodePrefixToken = Regex("""^ep\d{1,4}$""")
    private val seasonXEpisodeToken = Regex("""^\d{1,2}x\d{1,4}$""")
    private val seasonOnlyToken = Regex("""^s\d{1,3}$""")

    private fun isEpisodeToken(token: String): Boolean =
        seasonEpisodeToken.matches(token) || episodeToken.matches(token) ||
            episodePrefixToken.matches(token) || seasonXEpisodeToken.matches(token) ||
            seasonOnlyToken.matches(token)

    private fun isBareNumberToken(token: String): Boolean {
        if (!token.all { it.isDigit() }) return false
        val year = token.toIntOrNull()
        return !(token.length == 4 && year != null && year in 1900..2099)
    }

    fun extractSeasonEpisode(filename: String): Pair<Int?, Int>? {
        if (filename.isBlank()) return null
        // S01E03 pattern
        Regex("""(?i)S\s*(\d{1,3})\s*E\s*(\d{1,4})""").find(filename)?.let { match ->
            val season = match.groupValues[1].toIntOrNull()
            val episode = match.groupValues[2].toIntOrNull() ?: return null
            return season to episode
        }
        // 01x03 pattern
        Regex("""(?<!\d)(\d{1,2})[xX](\d{1,4})""").find(filename)?.let { match ->
            val season = match.groupValues[1].toIntOrNull()
            val episode = match.groupValues[2].toIntOrNull() ?: return null
            return season to episode
        }
        // E03, EP03, EP.03 pattern (no season)
        Regex("""(?i)\bE[Pp]?[.\s]?(\d{1,4})\b""").find(filename)?.let { match ->
            val episode = match.groupValues[1].toIntOrNull() ?: return null
            return null to episode
        }
        return null
    }

    private val patterns = listOf(sXeY, seasonXepisode, episodeOnly)
}
