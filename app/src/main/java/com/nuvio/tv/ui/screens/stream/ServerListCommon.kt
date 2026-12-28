package com.nuvio.tv.ui.screens.stream

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.core.player.AUTO_PLAY_AUDIO_MULTI_LABEL
import com.nuvio.tv.core.player.WARMED_TORRENT_SIZE_EXEMPTION_CEILING_MB
import com.nuvio.tv.core.player.normalizeOriginalAudioLanguageCode
import com.nuvio.tv.core.player.streamSizeBytesOrNull
import com.nuvio.tv.data.repository.StreamSourceHealth
import com.nuvio.tv.data.repository.ServerHealthStore
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamDebridCacheState

/**
 * ClipBox-style server list presentation shared by the pre-playback
 * stream page and the in-player sources panel: three tabs (FastLoad /
 * Standard / More languages) and simple "Server 1, Server 2, …" rows.
 * The underlying sources never change — long release/add-on names are
 * only presented short.
 */
internal enum class ServerTab { FASTLOAD, STANDARD, MORE_LANGUAGES }

/** Ready to play right now without a metadata fetch: a direct/server
 *  link, a Usenet link, or a torrent whose metadata is already warmed. */
internal fun CinemaSource.isServerFastLoadReady(warmedHashes: Set<String>): Boolean {
    val stream = stream
    if (stream.getStreamUrl() != null) return true
    if (stream.serverTarget != null) return true
    if (stream.isUsenet()) return true
    val hash = stream.getEffectiveInfoHash()?.lowercase() ?: return false
    return hash in warmedHashes
}

/** The language a source is filed under in the More-languages tab:
 *  its first concrete language, else multi/dual, else English (most
 *  files never label their English audio). */
internal fun CinemaSource.primaryServerLanguage(): String {
    val codes = languages
    return codes.firstOrNull { it != "multi" && it != "dual" }
        ?: if ("multi" in codes) "multi" else if ("dual" in codes) "dual" else "en"
}

/** English group first, then the rest by size (largest first). */
internal fun List<CinemaSource>.groupedByServerLanguage(): List<CinemaSource> {
    if (isEmpty()) return this
    val groups = groupBy { it.primaryServerLanguage() }
    val codes = buildList {
        // Language priority: Hindi, English, Marathi, then the rest
        // by group size (largest first).
        val priorityCodes = listOf("hi", "en", "mr")
        for (priority in priorityCodes) {
            if (priority in groups) add(priority)
        }
        groups.keys
            .filter { it !in priorityCodes }
            .sortedWith(compareByDescending<String> { groups[it]?.size ?: 0 }.thenBy { it })
            .forEach { add(it) }
    }
    return codes.flatMap { groups[it].orEmpty() }
}

internal fun serverLanguageName(code: String): String = when (code) {
    "multi", "dual" -> AUTO_PLAY_AUDIO_MULTI_LABEL
    else -> {
        val name = java.util.Locale.forLanguageTag(code)
            .getDisplayLanguage(java.util.Locale.ENGLISH)
        name.replaceFirstChar { it.titlecase(java.util.Locale.ENGLISH) }
            .ifBlank { code.uppercase(java.util.Locale.ENGLISH) }
    }
}

@Composable
internal fun serverDescriptorStandard(source: CinemaSource, verified: Boolean): String {
    val ready = if (verified) stringResource(R.string.server_ready_to_load) else null
    return listOfNotNull(source.heightLabel, source.picture.firstOrNull(), ready)
        .joinToString(" · ")
}

@Composable
internal fun serverDescriptorFastLoad(isCurrent: Boolean): String =
    if (isCurrent) {
        stringResource(R.string.server_best_match_ready)
    } else {
        stringResource(R.string.server_ready_to_load)
    }

@Composable
internal fun serverDescriptorLanguage(
    source: CinemaSource,
    optionIndex: Int,
    languageName: String,
    verified: Boolean
): String {
    val ready = if (verified) stringResource(R.string.server_ready_to_load) else null
    val option = stringResource(R.string.server_option_n, optionIndex)
    return listOfNotNull(source.heightLabel, option, languageName, ready)
        .joinToString(" · ")
}

@Composable
internal fun ClipServerTabs(
    selected: ServerTab,
    onSelected: (ServerTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        ServerTab.FASTLOAD to stringResource(R.string.server_tab_fastload),
        ServerTab.STANDARD to stringResource(R.string.server_tab_standard),
        ServerTab.MORE_LANGUAGES to stringResource(R.string.server_tab_more_languages)
    )
    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            tabs.forEach { (tab, label) ->
                val isSelected = tab == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelected(tab) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.55f),
                        fontSize = 15.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (isSelected) Color(0xFFE8112D) else Color.Transparent)
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.10f))
        )
    }
}

@Composable
internal fun ServerQualityBadge(
    label: String,
    modifier: Modifier = Modifier,
    dark: Boolean = false
) {
    val is4k = label.equals("4K", ignoreCase = true)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (is4k) Color(0xFFFFC907) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (is4k) {
                    Color.Transparent
                } else if (dark) {
                    Color.Black.copy(alpha = 0.55f)
                } else {
                    Color.White.copy(alpha = 0.45f)
                },
                shape = RoundedCornerShape(7.dp)
            )
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = if (is4k) Color.Black else if (dark) Color.Black else Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
internal fun ClipServerRow(
    number: Int,
    title: String,
    descriptor: String,
    qualityBadge: String?,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (isCurrent) Color(0xFFE8112D) else Color.White.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number.toString(),
                color = Color.White,
                fontSize = if (number >= 100) 12.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            if (descriptor.isNotEmpty()) {
                Text(
                    text = descriptor,
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 12.5.sp,
                    maxLines = 1
                )
            }
        }
        if (qualityBadge != null) {
            ServerQualityBadge(qualityBadge)
        }
        if (isCurrent) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = Color(0xFFE8112D),
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(20.dp)
            )
        }
    }
}

/** FastLoad shows at most this many servers (ClipBox-style short list). */
internal const val MAX_FAST_SERVERS = 10

/** Standard lists at most this many servers, fastest first. */
internal const val MAX_STANDARD_SERVERS = 25

/**
 * One underlying playable source, however many add-ons mirror it:
 * the same torrent (infohash + file) served by five add-ons is ONE
 * server, as is one direct URL. Mirrors with distinct URLs stay
 * distinct servers.
 */
internal fun serverDedupeId(stream: Stream): String =
    stream.getEffectiveInfoHash()?.lowercase()?.let { hash ->
        "h:$hash:${stream.getEffectiveFileIdx() ?: -1}"
    } ?: stream.getStreamUrl()?.let { url -> "u:$url" }
        ?: "m:${stream.addonName}:${stream.name.orEmpty()}:${stream.streamSizeBytesOrNull() ?: -1L}"

/**
 * How fast this server is expected to reach its first frame, best
 * first. A warmed torrent (metadata already fetched) leads; direct
 * links follow (no metadata step); cold torrents trail, lifted by
 * seeds. The add-on's remembered responsiveness and failure streak
 * adjust the score, as does a giant file (slow first stable frame
 * even when warmed).
 */
internal fun CinemaSource.serverSpeedScore(warmedTorrentHashes: Set<String>): Int {
    val stream = this.stream
    val hash = stream.getEffectiveInfoHash()?.lowercase()
    val warmed = hash != null && hash in warmedTorrentHashes
    var score = when {
        warmed -> 100
        // Debrid-cached means the provider already holds the file:
        // known-playable instantly, no probing or waiting needed.
        stream.debridCacheStatus?.state == StreamDebridCacheState.CACHED -> 95
        stream.isUsenet() || stream.serverTarget != null -> 65
        stream.isTorrent() -> 40
        else -> 70
    }
    if (warmed) {
        val sizeMb = sizeBytes?.div(1024L * 1024L)
        if (sizeMb != null && sizeMb > WARMED_TORRENT_SIZE_EXEMPTION_CEILING_MB) score -= 35
    }
    if (!warmed && stream.isTorrent()) {
        score += (seeders ?: 0).coerceIn(0, 200) / 10
    }
    val failures = StreamSourceHealth.consecutiveFailures(stream.addonName)
    score -= failures * 12
    val latency = StreamSourceHealth.latencyMs(stream.addonName)
    if (latency != null) {
        score += when {
            latency < 700.0 -> 12
            latency < 2_000.0 -> 6
            latency < 5_000.0 -> 0
            else -> -10
        }
    }
    if (height in 1..479) score -= 25
    // Per-server memory: fast + recently verified lifts, failure
    // streaks/dead servers sink (see ServerHealthStore).
    score += ServerHealthStore.scoreAdjustment(ServerHealthStore.serverKey(stream))
    return score
}

/**
 * Believed to actually play quickly ("at any cost" in 2-3s): warmed
 * torrent within the size ceiling, a direct/Usenet/server link from
 * an add-on with no recorded failure streak, or a well-seeded cold
 * torrent from a healthy add-on. Gates the FastLoad tab and the
 * verified-only More-languages groups.
 */
internal fun CinemaSource.isFastLoadConfident(warmedTorrentHashes: Set<String>): Boolean {
    val stream = this.stream
    if (ServerHealthStore.isDead(ServerHealthStore.serverKey(stream))) return false
    val failures = StreamSourceHealth.consecutiveFailures(stream.addonName)
    if (failures >= 3) return false
    val hash = stream.getEffectiveInfoHash()?.lowercase()
    val warmed = hash != null && hash in warmedTorrentHashes
    val withinCeiling = sizeBytes?.let { size ->
        size <= WARMED_TORRENT_SIZE_EXEMPTION_CEILING_MB * 1024L * 1024L
    } ?: true
    return when {
        stream.debridCacheStatus?.state == StreamDebridCacheState.CACHED -> true
        warmed -> withinCeiling
        stream.isTorrent() -> withinCeiling && failures == 0 &&
            (ServerHealthStore.isVerifiedOk(ServerHealthStore.serverKey(stream)) || (seeders ?: 0) >= 100)
        stream.isUsenet() || stream.serverTarget != null -> withinCeiling
        else -> failures == 0
    }
}

/** The curated server view of one title's pool. */
internal class ServerCuration(
    /** Deduped servers, fastest first (Standard shows the first [MAX_STANDARD_SERVERS]). */
    val ordered: List<CinemaSource>,
    /** The believed-instant subset, fastest first, at most [MAX_FAST_SERVERS]. */
    val fastLoad: List<CinemaSource>,
    /** Stable 1-based numbers over [ordered], by CinemaSource key. */
    val numberByKey: Map<String, Int>,
    /** Verified servers grouped by audio language (English first, then by group size). */
    val languageGroups: List<Pair<String, List<CinemaSource>>>
)

/**
 * Builds the curated lists from the raw pool: mirrored copies
 * collapse to one server each (the fastest copy represents it), the
 * survivors order by expected start speed, and only confident
 * servers (FastLoad predicate) appear in FastLoad / More-languages.
 * A multi-audio verified server appears in every language group it
 * carries. Sub-HD servers only surface when nothing HD exists.
 */
internal fun curateServers(
    sources: List<CinemaSource>,
    warmedTorrentHashes: Set<String>,
    title: String? = null,
    originalLanguageCode: String? = null
): ServerCuration {
    val originalCode = normalizeOriginalAudioLanguageCode(originalLanguageCode)
    val titleTokens = titleTokenSet(title)
    fun effectiveScore(source: CinemaSource): Int {
        var score = source.serverSpeedScore(warmedTorrentHashes) -
            titleMismatchPenalty(source.stream, titleTokens)
        // The server that successfully played this exact title before
        // goes first next time (per-title last-good memory).
        if (ServerHealthStore.isTitleGood(title, ServerHealthStore.serverKey(source.stream))) {
            score += 50
        }
        return score
    }
    if (sources.isEmpty()) return ServerCuration(emptyList(), emptyList(), emptyMap(), emptyList())
    val byId = LinkedHashMap<String, CinemaSource>()
    for (source in sources) {
        val id = serverDedupeId(source.stream)
        val existing = byId[id]
        if (existing == null || effectiveScore(source) > effectiveScore(existing)) {
            byId[id] = source
        }
    }
    val ranked = byId.values.sortedByDescending { effectiveScore(it) }
    // Dead servers (repeated play/probe failures over time) are
    // removed from every curated list unless that empties the pool.
    val alive = ranked.filterNot {
        ServerHealthStore.isDead(ServerHealthStore.serverKey(it.stream))
    }
    val ordered = if (alive.isNotEmpty()) alive else ranked
    val numberByKey = ordered.mapIndexed { index, source -> source.key to index + 1 }.toMap()
    val hdPool = ordered.filter { it.height >= 720 }
    val hdConfident = hdPool.filter { it.isFastLoadConfident(warmedTorrentHashes) }
    // Prefer HD confident servers; never leave the verified lists
    // empty while lower-resolution confident servers exist.
    val confidentPool = if (hdConfident.isNotEmpty()) {
        hdConfident
    } else {
        ordered.filter { it.isFastLoadConfident(warmedTorrentHashes) }
    }
    val fastLoad = confidentPool.take(MAX_FAST_SERVERS)
    val byLanguage = LinkedHashMap<String, MutableList<CinemaSource>>()
    for (source in confidentPool) {
        val langs = source.languages.ifEmpty { listOf("en") }
        for (lang in langs) {
            byLanguage.getOrPut(lang) { mutableListOf() }.add(source)
        }
    }
    // Priority languages (Original, Hindi, English, Marathi) must
    // never show an empty group while servers for them exist: fill
    // a missing group with the best remaining servers for that
    // language. Fill rows are NOT marked Ready in the UI (the
    // descriptors only claim that for confident servers), so the
    // list stays honest about what is verified vs on-demand.
    val priorityCodes = listOfNotNull(originalCode, "hi", "en", "mr").distinct()
    for (code in priorityCodes) {
        if (byLanguage[code].isNullOrEmpty()) {
            val fill = ordered.filter { source ->
                source !in confidentPool && (
                    code in source.languages ||
                        (code == "en" && source.languages.isEmpty())
                    )
            }.take(5)
            if (fill.isNotEmpty()) byLanguage[code] = fill.toMutableList()
        }
    }
    val groupOrder = buildList {
        for (code in priorityCodes) {
            if (code in byLanguage) add(code)
        }
        byLanguage.keys
            .filter { it !in priorityCodes }
            .sortedWith(compareByDescending<String> { byLanguage[it]?.size ?: 0 }.thenBy { it })
            .forEach { add(it) }
    }
    val languageGroups = groupOrder.map { lang -> lang to byLanguage[lang].orEmpty() }
    return ServerCuration(ordered, fastLoad, numberByKey, languageGroups)
}

private val TITLE_TOKEN_STOPWORDS = setOf("the", "and", "for", "of", "a", "an", "in", "on", "at", "to")

/** Significant words of a title/filename for wrong-title detection. */
internal fun titleTokenSet(text: String?): Set<String> =
    text.orEmpty().lowercase().split(Regex("[^a-z0-9]+"))
        .filter { it.length >= 3 && it !in TITLE_TOKEN_STOPWORDS }
        .toSet()

/**
 * Penalty when a stream's real filename shares no significant word
 * with the requested title: a different film's file in a pack (or a
 * mislabeled upload) sinks below matching servers instead of being
 * tapped into. No filename/title words -> no penalty (coded names
 * are left alone).
 */
internal fun titleMismatchPenalty(stream: Stream, titleTokens: Set<String>): Int {
    if (titleTokens.isEmpty()) return 0
    val fileTokens = titleTokenSet(
        listOfNotNull(
            stream.behaviorHints?.filename,
            stream.clientResolve?.filename,
            stream.name,
            stream.title
        ).joinToString(" ")
    )
    if (fileTokens.isEmpty()) return 0
    return if (fileTokens.any { it in titleTokens }) 0 else 60
}

/** One visible server row: the source, its number and (in More-languages) its group language. */
internal class ServerRowUi(
    val source: CinemaSource,
    val number: Int,
    val language: String?
)

/** The curated "Server N" of the stream currently playing, or null when unknown. */
internal fun curatedServerNumberFor(
    sources: List<CinemaSource>,
    warmedTorrentHashes: Set<String>,
    current: Stream?,
    title: String? = null
): Int? {
    if (current == null || sources.isEmpty()) return null
    val curation = curateServers(sources, warmedTorrentHashes, title)
    val wanted = serverDedupeId(current)
    val rep = curation.ordered.firstOrNull { serverDedupeId(it.stream) == wanted } ?: return null
    return curation.numberByKey[rep.key]
}
