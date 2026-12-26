package com.nuvio.tv.ui.screens.tmdb

import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.components.tvKeyClick
import com.nuvio.tv.ui.components.LightweightBoxCard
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
fun TmdbFilterBrowseScreen(
    onBackPress: () -> Unit,
    onNavigateToDetail: (String, String, String) -> Unit,
    onSearchClick: () -> Unit,
    viewModel: TmdbFilterBrowseViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var dropdownSheet by remember { mutableStateOf<TmdbDropdownSheet?>(null) }
    var showMoreFilters by remember { mutableStateOf(false) }

    BackHandler { onBackPress() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TmdbPillIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back)) { onBackPress() }
                Text(
                    text = state.title,
                    color = NuvioTheme.colors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TmdbPillIconButton(Icons.Filled.Search, stringResource(R.string.search_title)) { onSearchClick() }
            }

            // Movie / Anime / TV tabs
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(26.dp)
            ) {
                TmdbFilterTabItem(
                    label = stringResource(R.string.type_movie),
                    selected = state.tab == TmdbFilterTab.MOVIE,
                    onClick = { viewModel.onTabSelected(TmdbFilterTab.MOVIE) }
                )
                TmdbFilterTabItem(
                    label = stringResource(R.string.tmdb_filter_anime),
                    selected = state.tab == TmdbFilterTab.ANIME,
                    onClick = { viewModel.onTabSelected(TmdbFilterTab.ANIME) }
                )
                TmdbFilterTabItem(
                    label = stringResource(R.string.tmdb_filter_tv),
                    selected = state.tab == TmdbFilterTab.TV,
                    onClick = { viewModel.onTabSelected(TmdbFilterTab.TV) }
                )
            }

            // Filter chips + more-filters button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TmdbFilterChip(
                    label = state.selectedGenreName ?: stringResource(R.string.tmdb_filter_genre)
                ) { dropdownSheet = TmdbDropdownSheet.GENRE }
                TmdbFilterChip(
                    label = state.countryCode?.let { code ->
                        tmdbFilterCountryOptions.firstOrNull { it.code == code }?.name ?: code
                    } ?: stringResource(R.string.tmdb_filter_country)
                ) { dropdownSheet = TmdbDropdownSheet.COUNTRY }
                TmdbFilterChip(
                    label = state.year?.toString() ?: stringResource(R.string.tmdb_filter_year)
                ) { dropdownSheet = TmdbDropdownSheet.YEAR }
                Spacer(modifier = Modifier.weight(1f))
                TmdbPillIconButton(Icons.Filled.FilterList, stringResource(R.string.tmdb_filter_more_filters)) { showMoreFilters = true }
            }

            // Results grid / states
            when {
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
                    LaunchedEffect(shouldLoadMore) {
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
private fun TmdbFilterTabItem(label: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // TV builds invert the focused tab (black on white) so D-pad position is obvious.
    val inverted = isTvFlavorBuild && focused
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(if (isTvFlavorBuild) RoundedCornerShape(50) else RoundedCornerShape(10.dp))
            .background(
                if (inverted) Color.White
                else if (isTvFlavorBuild && selected) Color.White.copy(alpha = 0.16f)
                else Color.Transparent
            )
            .then(
                if (isTvFlavorBuild && !inverted) Modifier.border(1.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(50))
                else Modifier
            )
            .then(if (isTvFlavorBuild) Modifier.tvKeyClick(onClick = onClick) else Modifier)
            .clickable { onClick() }
            .padding(horizontal = if (inverted) 12.dp else if (isTvFlavorBuild) 16.dp else 0.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = if (inverted) Color.Black else if (selected) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
            fontSize = 16.sp,
            fontWeight = if (selected || inverted) FontWeight.Bold else FontWeight.Normal
        )
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .width(30.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (inverted) Color.Black else if (selected) NuvioTheme.colors.TextPrimary else Color.Transparent)
        )
    }
}

/**
 * Icon button in a pill (TV): focused = white pill/black glyph so the remote
 * position is always visible; unfocused gets a faint outline on TV.
 */
@Composable
private fun TmdbPillIconButton(
    icon: ImageVector,
    contentDescription: String?,
    tint: Color = NuvioTheme.colors.TextPrimary,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val inverted = isTvFlavorBuild && focused
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .onFocusChanged { focused = it.isFocused }
            .then(if (isTvFlavorBuild) Modifier.tvKeyClick(onClick = onClick) else Modifier)
            .clip(RoundedCornerShape(50))
            .background(
                if (inverted) Color.White
                else if (isTvFlavorBuild) Color.White.copy(alpha = 0.08f)
                else Color.Transparent
            )
            .then(
                if (isTvFlavorBuild && !inverted) Modifier.border(1.dp, NuvioTheme.colors.Border, RoundedCornerShape(50))
                else Modifier
            )
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (inverted) Color.Black else tint,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun TmdbFilterChip(label: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // TV builds invert the focused chip (black on white) so D-pad position is obvious.
    val inverted = isTvFlavorBuild && focused
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(20.dp))
            .background(if (inverted) Color.White else Color.Transparent)
            .border(1.dp, if (inverted) Color.Transparent else NuvioTheme.colors.Border, RoundedCornerShape(20.dp))
            .then(if (isTvFlavorBuild) Modifier.tvKeyClick(onClick = onClick) else Modifier)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = if (inverted) Color.Black else NuvioTheme.colors.TextPrimary,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = if (inverted) Color.Black else NuvioTheme.colors.TextSecondary,
            modifier = Modifier.size(16.dp)
        )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TmdbOptionSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = isTvFlavorBuild),
        containerColor = Color(0xFF1C1C1F)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TmdbPillIconButton(Icons.Filled.Close, stringResource(R.string.cd_close), tint = Color.White) { onDismiss() }
            }
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun TmdbOptionRow(label: String, selected: Boolean, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // TV builds invert the focused row (black on white) so D-pad position is obvious.
    val inverted = isTvFlavorBuild && focused
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(RoundedCornerShape(12.dp))
            .background(if (inverted) Color.White else Color.Transparent)
            .then(if (isTvFlavorBuild) Modifier.tvKeyClick(onClick = onClick) else Modifier)
            .clickable { onClick() }
            .padding(horizontal = if (inverted) 12.dp else 0.dp, vertical = 13.dp)
    ) {
        Text(
            text = label,
            color = if (inverted) Color.Black else if (selected) Color.White else Color(0xFFB8B8BC),
            fontSize = 15.sp,
            fontWeight = if (selected || inverted) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = if (inverted) Color.Black else Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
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
    val firstRowFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (isTvFlavorBuild) firstRowFocus.requestFocusAfterFrames() }
    TmdbOptionSheet(
        title = stringResource(R.string.tmdb_filter_genre),
        onDismiss = onDismiss
    ) {
        LazyColumn(modifier = Modifier.heightIn(max = 440.dp)) {
            item {
                TmdbOptionRow(
                    label = stringResource(R.string.tmdb_filter_all_genres),
                    selected = state.genreId == null,
                    focusRequester = firstRowFocus,
                    onClick = { onSelect(null) }
                )
            }
            items(genres, key = { it.key }) { (id, name) ->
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
    val firstRowFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (isTvFlavorBuild) firstRowFocus.requestFocusAfterFrames() }
    TmdbOptionSheet(
        title = stringResource(R.string.tmdb_filter_country),
        onDismiss = onDismiss
    ) {
        LazyColumn(modifier = Modifier.heightIn(max = 440.dp)) {
            item {
                TmdbOptionRow(
                    label = stringResource(R.string.tmdb_filter_all_countries),
                    selected = state.countryCode == null,
                    focusRequester = firstRowFocus,
                    onClick = { onSelect(null) }
                )
            }
            items(tmdbFilterCountryOptions, key = { it.code }) { option ->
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
        LazyColumn(modifier = Modifier.heightIn(max = 440.dp)) {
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = isTvFlavorBuild),
        containerColor = Color(0xFF1C1C1F)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isTvFlavorBuild) Modifier.fillMaxHeight() else Modifier)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.tmdb_filter_more_filters),
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TmdbPillIconButton(Icons.Filled.Close, stringResource(R.string.cd_close), tint = Color.White) { onDismiss() }
            }

            Spacer(modifier = Modifier.height(18.dp))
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

            Spacer(modifier = Modifier.height(10.dp))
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
}

@Composable
private fun TmdbFilterPill(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    // TV builds invert the focused pill so D-pad position is obvious.
    val inverted = isTvFlavorBuild && focused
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
            .then(if (isTvFlavorBuild) Modifier.tvKeyClick(onClick = onClick) else Modifier)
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
