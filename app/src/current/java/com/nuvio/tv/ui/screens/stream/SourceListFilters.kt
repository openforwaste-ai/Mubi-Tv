package com.nuvio.tv.ui.screens.stream

import com.nuvio.tv.ui.components.tvFocusOutline
import android.content.Context
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.core.streams.StreamReleaseQuality

/**
 * Filter/sort state shared by the fullscreen sources panel, the
 * half-screen (cinema) manual stream list and the main stream selection
 * page. Each dimension supports multiple selections; an empty selection
 * means "All". Quality/prefix/size sort high-to-low by default (arrow
 * up) and the white circle arrow flips the direction when tapped.
 * Language has no sorting.
 */
internal data class SourceListFilters(
    val qualities: Set<String> = emptySet(),
    val prefixes: Set<StreamReleaseQuality> = emptySet(),
    val sizeMbs: Set<Long> = emptySet(),
    val languages: Set<String> = emptySet(),
    val qualityDesc: Boolean = true,
    val prefixDesc: Boolean = true,
    val sizeDesc: Boolean = true
) {
    val isDefault: Boolean
        get() = qualities.isEmpty() && prefixes.isEmpty() && sizeMbs.isEmpty() && languages.isEmpty()
}

/** Same stops as the Max size settings slider, in MB. */
internal val SOURCE_SIZE_STEPS_MB = listOf(
    512L, 1024L, 1536L, 2048L, 2560L, 3072L, 3584L, 4096L,
    6144L, 8192L, 10240L,
    15360L, 20480L, 25600L,
    51200L, 76800L, 102400L
)

private val PREFIX_ORDER = listOf(
    StreamReleaseQuality.REMUX,
    StreamReleaseQuality.BLURAY,
    StreamReleaseQuality.WEB_DL,
    StreamReleaseQuality.WEBRIP,
    StreamReleaseQuality.HDRIP,
    StreamReleaseQuality.HDTV,
    StreamReleaseQuality.DVD,
    StreamReleaseQuality.CAM
)

private fun prefixLabel(prefix: StreamReleaseQuality): String = when (prefix) {
    StreamReleaseQuality.REMUX -> "REMUX"
    StreamReleaseQuality.BLURAY -> "Blu-ray"
    StreamReleaseQuality.WEB_DL -> "WEB-DL"
    StreamReleaseQuality.WEBRIP -> "WEBRip"
    StreamReleaseQuality.HDRIP -> "HDRip"
    StreamReleaseQuality.HDTV -> "HDTV"
    StreamReleaseQuality.DVD -> "DVD"
    StreamReleaseQuality.CAM -> "CAM"
    StreamReleaseQuality.UNKNOWN -> "Unknown"
}

private fun prefixRank(prefix: StreamReleaseQuality): Int {
    val index = PREFIX_ORDER.indexOf(prefix)
    return if (index < 0) PREFIX_ORDER.size else index
}

private val LANGUAGE_ORDER = listOf(
    "hi", "en", "ta", "te", "ml", "kn", "bn", "mr", "pa", "ur",
    "ar", "fr", "de", "es", "it", "pt", "nl", "pl", "tr", "uk",
    "ja", "ko", "zh", "ru", "he"
)

internal fun sourceQualityOptions(sources: List<CinemaSource>): List<String> = buildList {
    add("All")
    if (sources.any { it.height > 1080 }) add("4K")
    addAll(listOf("1080p", "720p", "480p", "360p"))
}

internal fun sourcePrefixOptions(sources: List<CinemaSource>): List<StreamReleaseQuality?> =
    listOf(null) + PREFIX_ORDER.filter { prefix -> sources.any { it.release == prefix } }

internal fun sourceSizeOptions(maxSizeMb: Long): List<Long> {
    if (maxSizeMb <= 0) return SOURCE_SIZE_STEPS_MB
    return (SOURCE_SIZE_STEPS_MB.filter { it <= maxSizeMb } + maxSizeMb).distinct().sorted()
}

internal fun sourceLanguageOptions(sources: List<CinemaSource>): List<String> {
    val present = sources.flatMap { it.languages }.toSet()
    return buildList {
        add("All")
        if ("multi" in present || "dual" in present) add("multi")
        LANGUAGE_ORDER.filter { it in present }.forEach { add(it) }
        (present - LANGUAGE_ORDER.toSet() - setOf("multi", "dual")).sorted().forEach { add(it) }
        // Streams with no recognised audio language group under Others.
        if (sources.any { it.languages.isEmpty() }) add("others")
    }
}

internal fun sourceSizeLabel(mb: Long): String = when {
    mb < 1024 -> "$mb MB"
    mb % 1024L == 0L -> "${mb / 1024} GB"
    else -> {
        val tenths = mb * 10 / 1024
        if (tenths % 10L == 0L) "${tenths / 10} GB" else "${tenths / 10}.${tenths % 10} GB"
    }
}

/** Bucket ranges so in-between heights (566p, 880p...) land in the nearest band. */
private fun qualityMatches(height: Int, quality: String): Boolean = when (quality) {
    "All" -> true
    "4K" -> height > 1080
    "1080p" -> height in 721..1080
    "720p" -> height in 481..720
    "480p" -> height in 361..480
    "360p" -> height in 1..360
    else -> true
}

private fun sourceComparator(filters: SourceListFilters): Comparator<CinemaSource> =
    // Smart ranking: best quality first, then size, then prefix.
    // Each arrow flips only its own dimension.
    compareBy<CinemaSource> { if (filters.qualityDesc) -it.height else it.height }
        .thenBy {
            val size = it.sizeBytes ?: -1L
            if (filters.sizeDesc) -size else size
        }
        .thenBy { prefixRank(it.release) * if (filters.prefixDesc) 1 else -1 }

internal fun List<CinemaSource>.applySourceFilters(
    filters: SourceListFilters
): List<CinemaSource> {
    // Size keeps its "up to" meaning: with several sizes picked, the
    // largest picked size is the limit.
    val maxSizeMb = filters.sizeMbs.maxOrNull()
    val kept = filter { source ->
        (filters.qualities.isEmpty() || filters.qualities.any { qualityMatches(source.height, it) }) &&
            (filters.prefixes.isEmpty() || source.release in filters.prefixes) &&
            (maxSizeMb == null ||
                (source.sizeBytes != null && source.sizeBytes <= maxSizeMb * 1024L * 1024L)) &&
            (filters.languages.isEmpty() || filters.languages.any { language ->
                if (language == "multi") {
                    "multi" in source.languages || "dual" in source.languages
                } else if (language == "others") {
                    source.languages.isEmpty()
                } else {
                    language in source.languages
                }
            })
    }
    val sorted = kept.sortedWith(sourceComparator(filters))
    // An add-on's donation/chat invite is not a source, so it goes under all of them.
    val (asks, rest) = sorted.partition { it.isSupportAsk }
    return if (asks.isEmpty()) sorted else rest + asks
}

private fun <T> Set<T>.toggled(item: T): Set<T> =
    if (item in this) this - item else this + item

/**
 * The four filter pills — Quality, Prefix, Size, Language — in a single
 * row directly below the server/plugin name chips, in both source lists
 * and on the main stream selection page. All four pills are the same
 * size; tapping one opens a popup where multiple options can be toggled
 * (the popup stays open while toggling; "All" clears the dimension).
 * The sort arrows sit
 * outside the pills as separate white circles and flip only their own
 * dimension (language has no arrow).
 */
@Composable
internal fun SourceFilterPills(
    filters: SourceListFilters,
    onFilters: (SourceListFilters) -> Unit,
    sources: List<CinemaSource>,
    maxSizeMb: Long,
    modifier: Modifier = Modifier,
    firstPillFocusRequester: FocusRequester? = null,
    onUpKey: (() -> Unit)? = null,
    onPlayNextBestSource: (() -> Unit)? = null
) {
    val filterContext = androidx.compose.ui.platform.LocalContext.current
    val qualityOptions = remember(sources) { sourceQualityOptions(sources) }
    val prefixOptions = remember(sources) { sourcePrefixOptions(sources) }
    val sizeOptions = remember(maxSizeMb) { sourceSizeOptions(maxSizeMb) }
    val languageOptions = remember(sources) { sourceLanguageOptions(sources) }
    val all = stringResource(R.string.stream_filter_all)
    val multi = stringResource(R.string.cinema_sources_multi)
    var openMenu by remember { mutableStateOf<String?>(null) }

    Column(
        modifier.onPreviewKeyEvent { event ->
            if (onUpKey != null && event.key == Key.DirectionUp &&
                event.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN
            ) {
                onUpKey.invoke()
                true
            } else {
                false
            }
        }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SourceFilterPillWithMenu(
                label = stringResource(R.string.cinema_sources_quality),
                selected = filters.qualities.isNotEmpty(),
                modifier = Modifier.weight(1f),
                focusRequester = firstPillFocusRequester,
                expanded = openMenu == "quality",
                onExpandedChange = { openMenu = if (it) "quality" else null },
                onClick = { openMenu = "quality" }
            ) {
                qualityOptions.forEach { option ->
                    SourceFilterMenuItem(
                        label = if (option == "All") all else option,
                        selected = if (option == "All") filters.qualities.isEmpty()
                        else option in filters.qualities
                    ) {
                        onFilters(
                            filters.copy(
                                qualities = if (option == "All") emptySet()
                                else filters.qualities.toggled(option)
                            )
                        )
                    }
                }
            }
            SourceFilterArrow(descending = filters.qualityDesc) {
                onFilters(filters.copy(qualityDesc = !filters.qualityDesc))
            }
            SourceFilterPillWithMenu(
                label = stringResource(R.string.source_filter_prefix),
                selected = filters.prefixes.isNotEmpty(),
                modifier = Modifier.weight(1f),
                expanded = openMenu == "prefix",
                onExpandedChange = { openMenu = if (it) "prefix" else null },
                onClick = { openMenu = "prefix" }
            ) {
                prefixOptions.forEach { option ->
                    SourceFilterMenuItem(
                        label = option?.let { prefix -> prefixLabel(prefix) } ?: all,
                        selected = if (option == null) filters.prefixes.isEmpty()
                        else option in filters.prefixes
                    ) {
                        onFilters(
                            filters.copy(
                                prefixes = if (option == null) emptySet()
                                else filters.prefixes.toggled(option)
                            )
                        )
                    }
                }
            }
            SourceFilterArrow(descending = filters.prefixDesc) {
                onFilters(filters.copy(prefixDesc = !filters.prefixDesc))
            }
            SourceFilterPillWithMenu(
                label = stringResource(R.string.source_filter_size),
                selected = filters.sizeMbs.isNotEmpty(),
                modifier = Modifier.weight(1f),
                expanded = openMenu == "size",
                onExpandedChange = { openMenu = if (it) "size" else null },
                onClick = { openMenu = "size" }
            ) {
                (sizeOptions as List<Long?>).let { options ->
                    listOf<Long?>(null).plus(options).forEach { option ->
                        SourceFilterMenuItem(
                            label = option?.let { mb -> sourceSizeLabel(mb) } ?: all,
                            selected = if (option == null) filters.sizeMbs.isEmpty()
                            else option in filters.sizeMbs
                        ) {
                            onFilters(
                                filters.copy(
                                    sizeMbs = if (option == null) emptySet()
                                    else filters.sizeMbs.toggled(option)
                                )
                            )
                        }
                    }
                }
            }
            SourceFilterArrow(descending = filters.sizeDesc) {
                onFilters(filters.copy(sizeDesc = !filters.sizeDesc))
            }
            SourceFilterPillWithMenu(
                label = stringResource(R.string.stream_filter_language_short),
                selected = filters.languages.isNotEmpty(),
                modifier = Modifier.weight(1f),
                expanded = openMenu == "language",
                onExpandedChange = { openMenu = if (it) "language" else null },
                onClick = { openMenu = "language" }
            ) {
                languageOptions.forEach { option ->
                    SourceFilterMenuItem(
                        label = when (option) {
                            "All" -> all
                            "multi" -> multi
                            "others" -> "Others"
                            else -> languageName(option)
                        },
                        selected = if (option == "All") filters.languages.isEmpty()
                        else option in filters.languages
                    ) {
                        val languages = if (option == "All") emptySet()
                        else filters.languages.toggled(option)
                        // The same choice drives playback: Play, the dustbin and fallbacks.
                        com.nuvio.tv.core.player.rememberAudioLanguageChoice(filterContext, languages)
                        onFilters(filters.copy(languages = languages))
                    }
                }
            }
            onPlayNextBestSource?.let { SourceFilterPlayButton(it) }
        }
    }
}

@Composable
private fun SourceFilterPillWithMenu(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    menuContent: @Composable () -> Unit
) {
    Box(modifier) {
        SourcePill(
            onClick = onClick,
            selected = selected,
            inset = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
        ) { ink ->
            Text(label, style = SourceText.Pill, color = ink, maxLines = 1)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier.heightIn(max = 300.dp)
        ) {
            menuContent()
        }
    }
}

@Composable
private fun SourceFilterMenuItem(label: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                label,
                style = SourceText.Pill.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold)
            )
        },
        onClick = onClick,
        trailingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            null
        }
    )
}

/** Play-next-best button: a separate white circle with a black play arrow, after the filter strip. */
@Composable
private fun SourceFilterPlayButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(Color.White)
            .tvFocusOutline(color = androidx.compose.ui.graphics.Color(0xFF4B5363))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = stringResource(R.string.source_filter_play_next_best),
            tint = Color.Black,
            modifier = Modifier.size(16.dp)
        )
    }
}

/** Sort-direction button: a separate white circle with a black arrow, next to its pill. */
@Composable
private fun SourceFilterArrow(descending: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(Color.White)
            .tvFocusOutline(color = androidx.compose.ui.graphics.Color(0xFF4B5363))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (descending) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
            contentDescription = null,
            tint = Color.Black,
            modifier = Modifier.size(16.dp)
        )
    }
}

/**
 * Remembers the source-list filters (and sort arrows) on device, so both
 * lists reopen with the last choices instead of resetting to All.
 */
internal object SourceFilterPreferences {
    private const val PREFS = "source_list_filters"
    private const val KEY_QUALITIES = "qualities"
    private const val KEY_PREFIXES = "prefixes"
    private const val KEY_SIZE_MBS = "size_mbs"
    private const val KEY_LANGUAGES = "languages"
    private const val KEY_QUALITY_DESC = "quality_desc"
    private const val KEY_PREFIX_DESC = "prefix_desc"
    private const val KEY_SIZE_DESC = "size_desc"
    // Legacy single-value keys, read once so existing picks migrate.
    private const val LEGACY_KEY_QUALITY = "quality"
    private const val LEGACY_KEY_PREFIX = "prefix"
    private const val LEGACY_KEY_SIZE_MB = "size_mb"
    private const val LEGACY_KEY_LANGUAGE = "language"

    fun load(context: Context): SourceListFilters {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var qualities = prefs.getStringSet(KEY_QUALITIES, null).orEmpty().toSet()
        if (qualities.isEmpty()) {
            prefs.getString(LEGACY_KEY_QUALITY, null)
                ?.takeIf { it != "All" }
                ?.let { qualities = setOf(it) }
        }
        var prefixes = prefs.getStringSet(KEY_PREFIXES, null).orEmpty()
            .mapNotNull { stored -> runCatching { StreamReleaseQuality.valueOf(stored) }.getOrNull() }
            .toSet()
        if (prefixes.isEmpty()) {
            prefs.getString(LEGACY_KEY_PREFIX, null)
                ?.let { stored -> runCatching { StreamReleaseQuality.valueOf(stored) }.getOrNull() }
                ?.let { prefixes = setOf(it) }
        }
        var sizeMbs = prefs.getStringSet(KEY_SIZE_MBS, null).orEmpty()
            .mapNotNull { it.toLongOrNull() }
            .toSet()
        if (sizeMbs.isEmpty()) {
            val legacySizeMb = prefs.getLong(LEGACY_KEY_SIZE_MB, -1L)
            if (legacySizeMb >= 0) sizeMbs = setOf(legacySizeMb)
        }
        var languages = prefs.getStringSet(KEY_LANGUAGES, null).orEmpty().toSet()
        if (languages.isEmpty()) {
            prefs.getString(LEGACY_KEY_LANGUAGE, null)
                ?.takeIf { it != "All" }
                ?.let { languages = setOf(it) }
        }
        return SourceListFilters(
            qualities = qualities,
            prefixes = prefixes,
            sizeMbs = sizeMbs,
            languages = languages,
            qualityDesc = prefs.getBoolean(KEY_QUALITY_DESC, true),
            prefixDesc = prefs.getBoolean(KEY_PREFIX_DESC, true),
            sizeDesc = prefs.getBoolean(KEY_SIZE_DESC, true)
        )
    }

    fun save(context: Context, filters: SourceListFilters) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(KEY_QUALITIES, filters.qualities)
            .putStringSet(KEY_PREFIXES, filters.prefixes.map { it.name }.toSet())
            .putStringSet(KEY_SIZE_MBS, filters.sizeMbs.map { it.toString() }.toSet())
            .putStringSet(KEY_LANGUAGES, filters.languages)
            .putBoolean(KEY_QUALITY_DESC, filters.qualityDesc)
            .putBoolean(KEY_PREFIX_DESC, filters.prefixDesc)
            .putBoolean(KEY_SIZE_DESC, filters.sizeDesc)
            .remove(LEGACY_KEY_QUALITY)
            .remove(LEGACY_KEY_PREFIX)
            .remove(LEGACY_KEY_SIZE_MB)
            .remove(LEGACY_KEY_LANGUAGE)
            .apply()
    }
}
