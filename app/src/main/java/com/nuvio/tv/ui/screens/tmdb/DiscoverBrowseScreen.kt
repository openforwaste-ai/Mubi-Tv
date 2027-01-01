package com.nuvio.tv.ui.screens.tmdb

import com.nuvio.tv.ui.screens.livetv.LiveTvScreen

import com.nuvio.tv.data.local.LiveChannel

import com.nuvio.tv.domain.model.TmdbCollectionSourceType

import com.nuvio.tv.domain.model.TmdbCollectionSource

import com.nuvio.tv.domain.model.TmdbCollectionMediaType

import androidx.compose.animation.core.animateFloatAsState

import androidx.compose.ui.draw.alpha

import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.foundation.horizontalScroll

import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.components.tvKeyClick
import com.nuvio.tv.ui.components.LightweightBoxCard
import com.nuvio.tv.ui.components.FixedSheetWindow
import com.nuvio.tv.ui.components.SheetOptionRow
import androidx.tv.material3.Border
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.ui.mobile.isTvFlavorBuild
import com.nuvio.tv.ui.theme.NuvioTheme
import java.time.LocalDate
import java.util.Locale

private data class TmdbLanguageOption(val id: String, val label: String, val code: String?)

private enum class TmdbDropdownSheet { GENRE, COUNTRY, YEAR }

/**
 * ClipBox-style filter browser backed purely by TMDB Discover: Movie /
 * Anime / TV tabs, Genre / Country / Year dropdown chips, and a "More
 * filters" sheet (sort, rating range, original language).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverBrowseScreen(
    onNavigateToDetail: (String, String, String) -> Unit,
    onPlayLiveChannel: (LiveChannel) -> Unit,
    onPlayDirectUrl: (String, String, String?) -> Unit = { _, _, _ -> },
    viewModel: TmdbFilterBrowseViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var dropdownSheet by remember { mutableStateOf<TmdbDropdownSheet?>(null) }
    var showMoreFilters by remember { mutableStateOf(false) }
    var showTypeSheet by remember { mutableStateOf(false) }
    var liveTv by remember { mutableStateOf(false) }
    var studioMode by remember { mutableStateOf(false) }
    val typePillFocusRequester = remember { FocusRequester() }

    // Opening a title keeps the sort, so coming back lands on the same list.
    var openingTitle by remember { mutableStateOf(false) }
    val activity = LocalContext.current as? android.app.Activity
    DisposableEffect(Unit) {
        onDispose {
            // A rotation also disposes the page without leaving it.
            if (!openingTitle && activity?.isChangingConfigurations != true) viewModel.resetSort()
        }
    }

    // See All presets (handed over by NavHost) + initial TV focus on the Type pill.
    LaunchedEffect(Unit) {
        DiscoverPresets.consume()?.let { preset ->
            liveTv = false
            studioMode = false
            viewModel.applyDiscoverPreset(
                tab = preset.tab,
                genreId = preset.genreId,
                countryCode = preset.countryCode,
                year = preset.year,
                sort = preset.sort,
                ratingMin = preset.ratingMin,
                ratingMax = preset.ratingMax,
                language = preset.language,
                companyId = preset.companyId,
                networkId = preset.networkId,
                studioName = preset.studioName
            )
        }
        if (com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
            runCatching { typePillFocusRequester.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Type / Genre / Country / Year pills + filters & sort symbol pill,
            // styled like the Discover page pickers (card surface, hairline
            // border, inverted + zoomed when focused so the remote shows).
            val typeLabel = when {
                liveTv -> stringResource(R.string.nav_live_tv)
                state.tab == TmdbFilterTab.MOVIE -> stringResource(R.string.type_movie)
                state.tab == TmdbFilterTab.ANIME -> stringResource(R.string.tmdb_filter_anime)
                else -> stringResource(R.string.type_series)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DiscoverPill(
                    label = typeLabel,
                    selected = true,
                    focusRequester = typePillFocusRequester,
                    onClick = { showTypeSheet = true }
                )
                DiscoverPill(
                    label = state.selectedStudioName ?: stringResource(R.string.discover_filter_studio),
                    selected = studioMode || state.hasStudioFilter,
                    enabled = !liveTv
                ) { studioMode = !studioMode }
                DiscoverPill(
                    label = state.selectedGenreName ?: stringResource(R.string.tmdb_filter_genre),
                    selected = state.genreId != null,
                    enabled = !liveTv
                ) {
                    studioMode = false
                    dropdownSheet = TmdbDropdownSheet.GENRE
                }
                DiscoverPill(
                    label = state.countryCode?.let { code ->
                        tmdbFilterCountryOptions.firstOrNull { it.code == code }?.name ?: code
                    } ?: stringResource(R.string.tmdb_filter_country),
                    selected = state.countryCode != null,
                    enabled = !liveTv
                ) {
                    studioMode = false
                    dropdownSheet = TmdbDropdownSheet.COUNTRY
                }
                DiscoverPill(
                    label = state.year?.toString() ?: stringResource(R.string.tmdb_filter_year),
                    selected = state.year != null,
                    enabled = !liveTv
                ) {
                    studioMode = false
                    dropdownSheet = TmdbDropdownSheet.YEAR
                }
                DiscoverIconPill(
                    imageVector = Icons.Filled.FilterList,
                    contentDescription = stringResource(R.string.tmdb_filter_more_filters),
                    enabled = !liveTv
                ) {
                    studioMode = false
                    showMoreFilters = true
                }
            }

            // The Studio picker swaps the TMDB grid for the studio logo
            // picker while it is open; picking a studio applies it as one
            // more filter on top of Type/Genre/Country/Year/sort/etc.
            // Live TV type swaps the grid for the channel browser.
            when {
                studioMode -> DiscoverStudioGrid(
                    selectedCompanyId = state.companyId,
                    selectedNetworkId = state.networkId,
                    onEntryClick = { entry ->
                        studioMode = false
                        viewModel.onStudioSelected(entry)
                    },
                    onClearClick = {
                        studioMode = false
                        viewModel.onStudioCleared()
                    },
                    modifier = Modifier.fillMaxSize()
                )
                liveTv -> LiveTvScreen(onPlay = onPlayLiveChannel, onPlayDirectUrl = onPlayDirectUrl)
                state.error && state.items.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.tmdb_filter_load_failed),
                            color = NuvioTheme.colors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = viewModel::onRetry) {
                            Text(stringResource(R.string.tmdb_filter_retry))
                        }
                    }
                }
                state.isLoading && state.items.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = NuvioTheme.colors.TextPrimary)
                    }
                }
                state.items.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.tmdb_filter_no_results),
                            color = NuvioTheme.colors.TextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(32.dp)
                        )
                    }
                }
                else -> {
                    val gridState = rememberLazyGridState()
                    val shouldLoadMore by remember(gridState, state.items.size) {
                        derivedStateOf {
                            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            lastVisible >= state.items.size - 6
                        }
                    }
                    LaunchedEffect(shouldLoadMore, state.items.size) {
                        if (shouldLoadMore) viewModel.onLoadMore()
                    }
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 96.dp),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(state.items, key = { it.detailId }) { item ->
                            TmdbFilterGridItem(item) { clicked ->
                                openingTitle = true
                                onNavigateToDetail(clicked.detailId, clicked.mediaType, "")
                            }
                        }
                        if (state.isLoadingMore) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 20.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = NuvioTheme.colors.TextPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }

        when (dropdownSheet) {
            TmdbDropdownSheet.GENRE -> TmdbGenreSheet(
                state = state,
                onDismiss = { dropdownSheet = null },
                onSelect = { genreId ->
                    viewModel.onGenreSelected(genreId)
                    dropdownSheet = null
                }
            )
            TmdbDropdownSheet.COUNTRY -> TmdbCountrySheet(
                state = state,
                onDismiss = { dropdownSheet = null },
                onSelect = { code ->
                    viewModel.onCountrySelected(code)
                    dropdownSheet = null
                }
            )
            TmdbDropdownSheet.YEAR -> TmdbYearSheet(
                state = state,
                onDismiss = { dropdownSheet = null },
                onSelect = { year ->
                    viewModel.onYearSelected(year)
                    dropdownSheet = null
                }
            )
            null -> Unit
        }

        if (showTypeSheet) {
            TmdbOptionSheet(
                title = stringResource(R.string.discover_filter_type),
                onDismiss = { showTypeSheet = false }
            ) {
                SheetOptionRow(
                    label = stringResource(R.string.type_movie),
                    selected = !liveTv && state.tab == TmdbFilterTab.MOVIE
                ) {
                    viewModel.onTabSelected(TmdbFilterTab.MOVIE)
                    liveTv = false
                    studioMode = false
                    showTypeSheet = false
                }
                SheetOptionRow(
                    label = stringResource(R.string.type_series),
                    selected = !liveTv && state.tab == TmdbFilterTab.TV
                ) {
                    viewModel.onTabSelected(TmdbFilterTab.TV)
                    liveTv = false
                    studioMode = false
                    showTypeSheet = false
                }
                SheetOptionRow(
                    label = stringResource(R.string.tmdb_filter_anime),
                    selected = !liveTv && state.tab == TmdbFilterTab.ANIME
                ) {
                    viewModel.onTabSelected(TmdbFilterTab.ANIME)
                    liveTv = false
                    studioMode = false
                    showTypeSheet = false
                }
                SheetOptionRow(
                    label = stringResource(R.string.nav_live_tv),
                    selected = liveTv
                ) {
                    liveTv = true
                    studioMode = false
                    showTypeSheet = false
                }
            }
        }

        if (showMoreFilters) {
            TmdbMoreFiltersSheet(
                state = state,
                onDismiss = { showMoreFilters = false },
                onConfirm = { sort, min, max, language ->
                    viewModel.onMoreFiltersConfirmed(sort, min, max, language)
                    showMoreFilters = false
                }
            )
        }
    }
}




@Composable
private fun TmdbFilterGridItem(item: TmdbFilterItem, onClick: (TmdbFilterItem) -> Unit) {
    Column {
        LightweightBoxCard(
            onClick = { onClick(item) },
            shape = RoundedCornerShape(8.dp),
            containerColor = Color(0xFF232324),
            focusedBorder = if (isTvFlavorBuild) {
                Border(border = BorderStroke(3.5.dp, Color.White), shape = RoundedCornerShape(8.dp))
            } else {
                Border.None
            },
            focusedScale = if (isTvFlavorBuild) 1.06f else 1f,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
        ) {
            if (!item.posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            item.rating?.let { rating ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = Color(0xFFFFC94D),
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", rating),
                        color = Color(0xFFFFC94D),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.title,
            color = NuvioTheme.colors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (item.subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.subtitle,
                color = NuvioTheme.colors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TmdbOptionSheet(
    title: String,
    onDismiss: () -> Unit,
    searchQuery: String? = null,
    onSearchChange: ((String) -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    FixedSheetWindow(
        title = title,
        onDismiss = onDismiss,
        searchQuery = searchQuery,
        onSearchChange = onSearchChange,
        searchHint = stringResource(R.string.sheet_filter_hint)
    ) {
        content()
    }
}

@Composable
private fun TmdbOptionRow(label: String, selected: Boolean, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    SheetOptionRow(label = label, selected = selected, focusRequester = focusRequester, onClick = onClick)
}

@Composable
private fun TmdbGenreSheet(
    state: TmdbFilterBrowseUiState,
    onDismiss: () -> Unit,
    onSelect: (Int?) -> Unit
) {
    val genres = remember(state.genres) {
        state.genres.entries.sortedBy { it.value }
    }
    var query by remember { mutableStateOf("") }
    val filteredGenres = remember(genres, query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) genres else genres.filter { it.value.contains(trimmed, ignoreCase = true) }
    }
    val firstRowFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (isTvFlavorBuild) firstRowFocus.requestFocusAfterFrames() }
    TmdbOptionSheet(
        title = stringResource(R.string.tmdb_filter_genre),
        onDismiss = onDismiss,
        searchQuery = query,
        onSearchChange = { query = it }
    ) {
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            item {
                TmdbOptionRow(
                    label = stringResource(R.string.tmdb_filter_all_genres),
                    selected = state.genreId == null,
                    focusRequester = firstRowFocus,
                    onClick = { onSelect(null) }
                )
            }
            items(filteredGenres, key = { it.key }) { (id, name) ->
                TmdbOptionRow(
                    label = name,
                    selected = state.genreId == id,
                    onClick = { onSelect(id) }
                )
            }
        }
    }
}

@Composable
private fun TmdbCountrySheet(
    state: TmdbFilterBrowseUiState,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filteredCountries = remember(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) tmdbFilterCountryOptions
        else tmdbFilterCountryOptions.filter { it.name.contains(trimmed, ignoreCase = true) }
    }
    val firstRowFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (isTvFlavorBuild) firstRowFocus.requestFocusAfterFrames() }
    TmdbOptionSheet(
        title = stringResource(R.string.tmdb_filter_country),
        onDismiss = onDismiss,
        searchQuery = query,
        onSearchChange = { query = it }
    ) {
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            item {
                TmdbOptionRow(
                    label = stringResource(R.string.tmdb_filter_all_countries),
                    selected = state.countryCode == null,
                    focusRequester = firstRowFocus,
                    onClick = { onSelect(null) }
                )
            }
            items(filteredCountries, key = { it.code }) { option ->
                TmdbOptionRow(
                    label = option.name,
                    selected = state.countryCode == option.code,
                    onClick = { onSelect(option.code) }
                )
            }
        }
    }
}

@Composable
private fun TmdbYearSheet(
    state: TmdbFilterBrowseUiState,
    onDismiss: () -> Unit,
    onSelect: (Int?) -> Unit
) {
    val firstRowFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (isTvFlavorBuild) firstRowFocus.requestFocusAfterFrames() }
    val currentYear = remember { runCatching { LocalDate.now().year }.getOrDefault(2026) }
    val years = remember(currentYear) { (currentYear downTo 1970).toList() }
    TmdbOptionSheet(
        title = stringResource(R.string.tmdb_filter_year),
        onDismiss = onDismiss
    ) {
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            item {
                TmdbOptionRow(
                    label = stringResource(R.string.tmdb_filter_all_years),
                    selected = state.year == null,
                    focusRequester = firstRowFocus,
                    onClick = { onSelect(null) }
                )
            }
            items(years, key = { it }) { year ->
                TmdbOptionRow(
                    label = year.toString(),
                    selected = state.year == year,
                    onClick = { onSelect(year) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TmdbMoreFiltersSheet(
    state: TmdbFilterBrowseUiState,
    onDismiss: () -> Unit,
    onConfirm: (TmdbFilterSort, Float, Float, String?) -> Unit
) {
    var draftSort by remember { mutableStateOf(state.sort) }
    var draftRatingMin by remember { mutableStateOf(state.ratingMin) }
    var draftRatingMax by remember { mutableStateOf(state.ratingMax) }
    var draftLanguageId by remember { mutableStateOf(state.language ?: "all") }

    val languageOptions = remember {
        listOf(
            TmdbLanguageOption("all", "All", null),
            TmdbLanguageOption("original", "Original Audio", null),
            TmdbLanguageOption("en", "English", "en"),
            TmdbLanguageOption("fr", "French", "fr"),
            TmdbLanguageOption("hi", "Hindi", "hi"),
            TmdbLanguageOption(SOUTH_INDIAN_LANGUAGES, "South Indian", SOUTH_INDIAN_LANGUAGES),
            TmdbLanguageOption("bn", "Bengali", "bn"),
            TmdbLanguageOption("ur", "Urdu", "ur"),
            TmdbLanguageOption("pa", "Punjabi", "pa"),
            TmdbLanguageOption("ta", "Tamil", "ta"),
            TmdbLanguageOption("te", "Telugu", "te"),
            TmdbLanguageOption("ml", "Malayalam", "ml"),
            TmdbLanguageOption("kn", "Kannada", "kn"),
            TmdbLanguageOption("ar", "Arabic", "ar"),
            TmdbLanguageOption("tl", "Tagalog", "tl"),
            TmdbLanguageOption("id", "Indonesian", "id"),
            TmdbLanguageOption("ru", "Russian", "ru"),
            TmdbLanguageOption("es", "Spanish", "es"),
        )
    }
    val sortOptions = listOf(
        TmdbFilterSort.HOTTEST to stringResource(R.string.tmdb_filter_sort_hottest),
        TmdbFilterSort.LATEST to stringResource(R.string.tmdb_filter_sort_latest),
        TmdbFilterSort.TOP_RATED to stringResource(R.string.tmdb_filter_sort_top_rated),
        TmdbFilterSort.MOST_VOTED to stringResource(R.string.tmdb_filter_sort_most_voted)
    )

    val sortFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (isTvFlavorBuild) sortFocus.requestFocusAfterFrames() }

    FixedSheetWindow(
        title = stringResource(R.string.tmdb_filter_more_filters),
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = stringResource(R.string.tmdb_filter_sort_by),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(12.dp))
            sortOptions.chunked(2).forEachIndexed { rowIndex, pair ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    pair.forEachIndexed { colIndex, (sort, label) ->
                        TmdbFilterPill(
                            text = label,
                            selected = draftSort == sort,
                            modifier = Modifier.weight(1f)
                                .then(
                                    if (isTvFlavorBuild && rowIndex == 0 && colIndex == 0)
                                        Modifier.focusRequester(sortFocus)
                                    else Modifier
                                )
                        ) { draftSort = sort }
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.tmdb_filter_rating),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            RangeSlider(
                value = draftRatingMin..draftRatingMax,
                onValueChange = { range ->
                    draftRatingMin = range.start
                    draftRatingMax = range.endInclusive
                },
                valueRange = 0f..10f,
                steps = 19
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = draftRatingMin.toInt().toString(),
                    color = Color(0xFFB8B8BC),
                    fontSize = 13.sp
                )
                Text(
                    text = draftRatingMax.toInt().toString(),
                    color = Color(0xFFB8B8BC),
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(22.dp))
            Text(
                text = stringResource(R.string.tmdb_filter_language),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(12.dp))
            languageOptions.chunked(2).forEach { pair ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    pair.forEach { option ->
                        TmdbFilterPill(
                            text = option.label,
                            selected = draftLanguageId == option.id,
                            modifier = Modifier.weight(1f)
                        ) { draftLanguageId = option.id }
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

        }
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                    onClick = {
                        draftSort = TmdbFilterSort.HOTTEST
                        draftRatingMin = 0f
                        draftRatingMax = 10f
                        draftLanguageId = "all"
                    },
                    shape = RoundedCornerShape(26.dp),
                    modifier = Modifier
                        .width(110.dp)
                        .height(52.dp)
                ) {
                    Text(
                        text = stringResource(R.string.tmdb_filter_reset),
                        color = Color.White,
                        fontSize = 15.sp
                    )
                }
                Button(
                    onClick = {
                        val language = languageOptions.firstOrNull { it.id == draftLanguageId }?.code
                        onConfirm(draftSort, draftRatingMin, draftRatingMax, language)
                    },
                    shape = RoundedCornerShape(26.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Text(
                        text = stringResource(R.string.tmdb_filter_confirm),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
    }
}

@Composable
private fun TmdbFilterPill(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    // The focused pill inverts in every build so D-pad position is obvious.
    val inverted = focused
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .height(46.dp)
            .clip(RoundedCornerShape(23.dp))
            .background(if (inverted) Color.White else if (selected) Color(0xFFE8E8EA) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected || inverted) Color.Transparent else Color(0xFF5A5A5E),
                shape = RoundedCornerShape(23.dp)
            )
            .tvKeyClick(onClick = onClick)
            .clickable { onClick() }
            .padding(horizontal = 12.dp)
    ) {
        Text(
            text = text,
            color = if (selected || inverted) Color.Black else Color.White,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DiscoverPill(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val focusScale by animateFloatAsState(
        targetValue = if (focused) 1.06f else 1f,
        label = "discoverPillFocus"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .graphicsLayer {
                scaleX = focusScale
                scaleY = focusScale
            }
            .alpha(if (enabled) 1f else 0.38f)
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .background(if (focused) Color.White else NuvioTheme.colors.BackgroundCard)
            .border(
                width = 1.dp,
                color = if (focused) Color.Transparent else NuvioTheme.colors.Border,
                shape = RoundedCornerShape(50)
            )
            .then(if (enabled) Modifier.tvKeyClick(onClick = onClick) else Modifier)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 18.dp)
    ) {
        Text(
            text = label,
            color = when {
                focused -> Color.Black
                selected -> NuvioTheme.colors.TextPrimary
                else -> NuvioTheme.colors.TextSecondary
            },
            fontSize = 15.sp,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DiscoverIconPill(
    imageVector: ImageVector,
    contentDescription: String?,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val focusScale by animateFloatAsState(
        targetValue = if (focused) 1.06f else 1f,
        label = "discoverIconPillFocus"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .graphicsLayer {
                scaleX = focusScale
                scaleY = focusScale
            }
            .alpha(if (enabled) 1f else 0.38f)
            .height(44.dp)
            .width(56.dp)
            .clip(RoundedCornerShape(50))
            .background(if (focused) Color.White else NuvioTheme.colors.BackgroundCard)
            .border(
                width = 1.dp,
                color = if (focused) Color.Transparent else NuvioTheme.colors.Border,
                shape = RoundedCornerShape(50)
            )
            .then(if (enabled) Modifier.tvKeyClick(onClick = onClick) else Modifier)
            .clickable(enabled = enabled) { onClick() }
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = if (focused) Color.Black else NuvioTheme.colors.TextPrimary,
            modifier = Modifier.size(22.dp)
        )
    }
}

/**
 * One-shot preset handed from a home See All tap to the Discover page.
 * Mirrors the old TmdbFilterBrowse route-arg mapping (Screen.createRoute):
 * type from the row's media type (network rows and ja+genre-16 discover rows
 * become Series/Anime), sort from the row's sort (trending/popular fall back
 * to Hottest, release-date rows to Latest, vote rows to Top Rated / Most
 * Voted), plus genre / country / year / ratings / company / network.
 */
internal object DiscoverPresets {
    internal data class Preset(
        val tab: TmdbFilterTab,
        val genreId: Int?,
        val countryCode: String?,
        val year: Int?,
        val sort: TmdbFilterSort,
        val ratingMin: Float,
        val ratingMax: Float,
        val language: String?,
        val companyId: Int?,
        val networkId: Int?,
        val studioName: String?
    )

    private var pending: Preset? = null

    fun set(source: TmdbCollectionSource) {
        val filters = source.filters
        fun firstInt(csv: String?): Int? =
            csv?.split(",")?.firstNotNullOfOrNull { it.trim().toIntOrNull() }?.takeIf { it > 0 }
        val tab = when {
            source.sourceType == TmdbCollectionSourceType.NETWORK -> TmdbFilterTab.TV
            source.sourceType == TmdbCollectionSourceType.DISCOVER &&
                filters.withOriginalLanguage == "ja" &&
                filters.withGenres?.split(",")?.map { it.trim() }?.contains("16") == true -> TmdbFilterTab.ANIME
            source.mediaType == TmdbCollectionMediaType.TV -> TmdbFilterTab.TV
            else -> TmdbFilterTab.MOVIE
        }
        val genreId = firstInt(filters.withGenres)
            ?.takeIf { !(tab == TmdbFilterTab.ANIME && it == 16) }
        val language = filters.withOriginalLanguage?.takeIf { it.isNotBlank() }
            ?.takeIf { !(tab == TmdbFilterTab.ANIME && it == "ja") }
        val companyId = if (source.sourceType == TmdbCollectionSourceType.COMPANY) {
            source.tmdbId?.takeIf { it > 0 }
        } else {
            firstInt(filters.withCompanies)
        }
        val networkId = if (source.sourceType == TmdbCollectionSourceType.NETWORK) {
            source.tmdbId?.takeIf { it > 0 }
        } else {
            firstInt(filters.withNetworks)
        }
        val sort = when (source.sortBy) {
            "vote_average.desc" -> TmdbFilterSort.TOP_RATED
            "vote_count.desc" -> TmdbFilterSort.MOST_VOTED
            "primary_release_date.desc", "first_air_date.desc",
            "primary_release_date.asc", "first_air_date.asc" -> TmdbFilterSort.LATEST
            else -> TmdbFilterSort.HOTTEST
        }
        val studioName = when (source.sourceType) {
            TmdbCollectionSourceType.COMPANY ->
                companyId?.let { source.title.takeIf { title -> title.isNotBlank() } }
            TmdbCollectionSourceType.NETWORK ->
                networkId?.let { source.title.takeIf { title -> title.isNotBlank() } }
            else -> null
        }
        pending = Preset(
            tab = tab,
            genreId = genreId,
            countryCode = filters.withOriginCountry?.takeIf { it.isNotBlank() },
            year = filters.year,
            sort = sort,
            ratingMin = filters.voteAverageGte?.toFloat() ?: 0f,
            ratingMax = filters.voteAverageLte?.toFloat() ?: 10f,
            language = language,
            companyId = companyId,
            networkId = networkId,
            studioName = studioName
        )
    }

    fun consume(): Preset? {
        val result = pending
        pending = null
        return result
    }
}

/** Studio picker shown when the Discover type is Studio: logo cards for
 *  streaming platforms and film studios, styled like the detail page's
 *  Networks / Production sections. Tapping an entry opens Discover
 *  filtered by that network/company. */
@Composable
private fun DiscoverStudioGrid(
    selectedCompanyId: Int?,
    selectedNetworkId: Int?,
    onEntryClick: (DiscoverStudioEntry) -> Unit,
    onClearClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            DiscoverStudioClearCard(
                selected = selectedCompanyId == null && selectedNetworkId == null,
                onClick = onClearClick
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = stringResource(R.string.discover_studio_networks_title),
                color = NuvioTheme.colors.TextPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        items(discoverStudioNetworks) { entry ->
            DiscoverStudioCard(
                entry = entry,
                selected = entry.isSelectedStudio(selectedCompanyId, selectedNetworkId),
                focusRequester = if (entry == discoverStudioNetworks.first()) focusRequester else null,
                onEntryClick = onEntryClick
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = stringResource(R.string.discover_studio_companies_title),
                color = NuvioTheme.colors.TextPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
            )
        }
        items(discoverStudios) { entry ->
            DiscoverStudioCard(
                entry = entry,
                selected = entry.isSelectedStudio(selectedCompanyId, selectedNetworkId),
                focusRequester = null,
                onEntryClick = onEntryClick
            )
        }
    }
}

private fun DiscoverStudioEntry.isSelectedStudio(companyId: Int?, networkId: Int?): Boolean =
    (this.companyId != null && this.companyId == companyId) ||
        (this.networkId != null && this.networkId == networkId)

@Composable
private fun DiscoverStudioClearCard(
    selected: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color(0xFFE8E8EA) else Color(0xFFF2F2F2))
            .border(
                width = if (focused || selected) 2.dp else 1.dp,
                color = if (focused) Color(0xFFFFC94D) else if (selected) Color(0xFF1A1A1A) else Color(0x14000000),
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable { onClick() }
            .tvKeyClick { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.discover_filter_all_studios),
                color = Color(0xFF1A1A1A),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            if (selected) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = Color(0xFF1A1A1A),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun DiscoverStudioCard(
    entry: DiscoverStudioEntry,
    selected: Boolean,
    focusRequester: FocusRequester?,
    onEntryClick: (DiscoverStudioEntry) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused && isTvFlavorBuild) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "discoverStudioCardScale"
    )
    var logoFailed by remember(entry.name) { mutableStateOf(false) }
    val focusModifier = if (focusRequester != null) {
        Modifier.focusRequester(focusRequester)
    } else {
        Modifier
    }
    Box(
        modifier = focusModifier
            .graphicsLayer {
                val s = scale
                scaleX = s
                scaleY = s
            }
            .height(72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFF2F2F2))
            .border(
                width = if (focused || selected) 2.dp else 1.dp,
                color = if (focused) Color(0xFFFFC94D) else if (selected) Color(0xFF1A1A1A) else Color(0x14000000),
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable { onEntryClick(entry) }
            .tvKeyClick { onEntryClick(entry) },
        contentAlignment = Alignment.Center
    ) {
        if (!logoFailed) {
            AsyncImage(
                model = entry.logoUrl,
                contentDescription = entry.name,
                contentScale = ContentScale.Fit,
                onError = { logoFailed = true },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
        if (logoFailed) {
            Text(
                text = entry.name,
                color = Color(0xFF1A1A1A),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1A1A1A)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}
