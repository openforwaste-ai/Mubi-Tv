package com.nuvio.tv.ui.screens.stream

import android.content.Context
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.core.streams.StreamReleaseQuality

/**
 * Filter/sort state shared by the fullscreen sources panel and the
 * half-screen (cinema) manual stream list. Every dimension defaults to
 * "All"; quality/prefix/size sort high-to-low by default (arrow up) and
 * the dimension pill flips the arrow (and direction) when tapped.
 * Language has no sorting.
 */
internal data class SourceListFilters(
    val quality: String = "All",
    val prefix: StreamReleaseQuality? = null,
    val sizeMb: Long? = null,
    val language: String = "All",
    val qualityDesc: Boolean = true,
    val prefixDesc: Boolean = true,
    val sizeDesc: Boolean = true
) {
    val isDefault: Boolean
        get() = quality == "All" && prefix == null && sizeMb == null && language == "All"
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
    val kept = filter { source ->
        qualityMatches(source.height, filters.quality) &&
            (filters.prefix == null || source.release == filters.prefix) &&
            (filters.sizeMb == null ||
                (source.sizeBytes != null && source.sizeBytes <= filters.sizeMb * 1024L * 1024L)) &&
            (filters.language == "All" ||
                if (filters.language == "multi") {
                    "multi" in source.languages || "dual" in source.languages
                } else {
                    filters.language in source.languages
                })
    }
    val sorted = kept.sortedWith(sourceComparator(filters))
    // An add-on's donation/chat invite is not a source, so it goes under all of them.
    val (asks, rest) = sorted.partition { it.isSupportAsk }
    return if (asks.isEmpty()) sorted else rest + asks
}

private fun sortArrow(descending: Boolean): String = if (descending) " ↑" else " ↓"

/**
 * The four filter rows (Quality, Prefix, Size, Language) shown directly
 * below the server/plugin name chips in both source lists. Tapping a
 * dimension pill flips its sort arrow; language has no arrow.
 */
@Composable
internal fun SourceFilterPills(
    filters: SourceListFilters,
    onFilters: (SourceListFilters) -> Unit,
    sources: List<CinemaSource>,
    maxSizeMb: Long,
    modifier: Modifier = Modifier,
    firstPillFocusRequester: FocusRequester? = null,
    onUpKey: (() -> Unit)? = null
) {
    val qualityOptions = remember(sources) { sourceQualityOptions(sources) }
    val prefixOptions = remember(sources) { sourcePrefixOptions(sources) }
    val sizeOptions = remember(maxSizeMb) { sourceSizeOptions(maxSizeMb) }
    val languageOptions = remember(sources) { sourceLanguageOptions(sources) }
    val all = stringResource(R.string.stream_filter_all)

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
        },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilterDimensionRow(
            label = stringResource(R.string.cinema_sources_quality) + sortArrow(filters.qualityDesc),
            labelSelected = filters.quality != "All",
            onLabelClick = { onFilters(filters.copy(qualityDesc = !filters.qualityDesc)) },
            labelFocusRequester = firstPillFocusRequester,
            options = qualityOptions,
            optionKey = { "quality:$it" },
            optionSelected = { it == filters.quality },
            optionLabel = { if (it == "All") all else it },
            onOption = { onFilters(filters.copy(quality = it)) }
        )
        FilterDimensionRow(
            label = stringResource(R.string.source_filter_prefix) + sortArrow(filters.prefixDesc),
            labelSelected = filters.prefix != null,
            onLabelClick = { onFilters(filters.copy(prefixDesc = !filters.prefixDesc)) },
            options = prefixOptions,
            optionKey = { "prefix:${it?.name ?: "all"}" },
            optionSelected = { it == filters.prefix },
            optionLabel = { it?.let { prefix -> prefixLabel(prefix) } ?: all },
            onOption = { onFilters(filters.copy(prefix = it)) }
        )
        FilterDimensionRow(
            label = stringResource(R.string.source_filter_size) + sortArrow(filters.sizeDesc),
            labelSelected = filters.sizeMb != null,
            onLabelClick = { onFilters(filters.copy(sizeDesc = !filters.sizeDesc)) },
            options = listOf<Long?>(null) + sizeOptions,
            optionKey = { "size:${it ?: "all"}" },
            optionSelected = { it == filters.sizeMb },
            optionLabel = { it?.let { mb -> sourceSizeLabel(mb) } ?: all },
            onOption = { onFilters(filters.copy(sizeMb = it)) }
        )
        FilterDimensionRow(
            label = stringResource(R.string.cinema_player_language),
            labelSelected = filters.language != "All",
            onLabelClick = { onFilters(filters.copy(language = "All")) },
            options = languageOptions,
            optionKey = { "language:$it" },
            optionSelected = { it == filters.language },
            optionLabel = { code ->
                when (code) {
                    "All" -> all
                    "multi" -> stringResource(R.string.cinema_sources_multi)
                    else -> languageName(code)
                }
            },
            onOption = { onFilters(filters.copy(language = it)) }
        )
    }
}

@Composable
private fun <T> FilterDimensionRow(
    label: String,
    labelSelected: Boolean,
    onLabelClick: () -> Unit,
    labelFocusRequester: FocusRequester? = null,
    options: List<T>,
    optionKey: (T) -> String,
    optionSelected: (T) -> Boolean,
    optionLabel: @Composable (T) -> String,
    onOption: (T) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SourcePill(
            onClick = onLabelClick,
            selected = labelSelected,
            inset = 10.dp,
            modifier = labelFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier
        ) { ink ->
            Text(label, style = SourceText.Pill, color = ink)
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(end = 10.dp)
        ) {
            items(options, key = optionKey) { option ->
                SourcePill(
                    onClick = { onOption(option) },
                    selected = optionSelected(option),
                    inset = 10.dp
                ) { ink ->
                    Text(optionLabel(option), style = SourceText.Pill, color = ink)
                }
            }
        }
    }
}

/**
 * Remembers the source-list filters (and sort arrows) on device, so both
 * lists reopen with the last choices instead of resetting to All.
 */
internal object SourceFilterPreferences {
    private const val PREFS = "source_list_filters"
    private const val KEY_QUALITY = "quality"
    private const val KEY_PREFIX = "prefix"
    private const val KEY_SIZE_MB = "size_mb"
    private const val KEY_LANGUAGE = "language"
    private const val KEY_QUALITY_DESC = "quality_desc"
    private const val KEY_PREFIX_DESC = "prefix_desc"
    private const val KEY_SIZE_DESC = "size_desc"

    fun load(context: Context): SourceListFilters {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return SourceListFilters(
            quality = prefs.getString(KEY_QUALITY, "All") ?: "All",
            prefix = prefs.getString(KEY_PREFIX, null)?.let { stored ->
                runCatching { StreamReleaseQuality.valueOf(stored) }.getOrNull()
            },
            sizeMb = prefs.getLong(KEY_SIZE_MB, -1L).takeIf { it >= 0 },
            language = prefs.getString(KEY_LANGUAGE, "All") ?: "All",
            qualityDesc = prefs.getBoolean(KEY_QUALITY_DESC, true),
            prefixDesc = prefs.getBoolean(KEY_PREFIX_DESC, true),
            sizeDesc = prefs.getBoolean(KEY_SIZE_DESC, true)
        )
    }

    fun save(context: Context, filters: SourceListFilters) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_QUALITY, filters.quality)
            .putString(KEY_PREFIX, filters.prefix?.name)
            .putLong(KEY_SIZE_MB, filters.sizeMb ?: -1L)
            .putString(KEY_LANGUAGE, filters.language)
            .putBoolean(KEY_QUALITY_DESC, filters.qualityDesc)
            .putBoolean(KEY_PREFIX_DESC, filters.prefixDesc)
            .putBoolean(KEY_SIZE_DESC, filters.sizeDesc)
            .apply()
    }
}
