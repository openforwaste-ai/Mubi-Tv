package com.nuvio.tv.ui.screens.history

import com.nuvio.tv.ui.components.tvFocusOutline
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.ui.components.LightweightBoxCard
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.tvKeyClick
import com.nuvio.tv.ui.components.FixedSheetWindow
import com.nuvio.tv.ui.components.SheetOptionRow
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.mobile.isTvFlavorBuild
import com.nuvio.tv.ui.screens.library.LibraryTop
import com.nuvio.tv.ui.theme.CinemaGlyphs
import com.nuvio.tv.ui.theme.CinemaTokens
import com.nuvio.tv.ui.theme.LocalCinemaStyle
import com.nuvio.tv.ui.theme.NuvioTheme

private val HistoryProgressColor = Color(0xFFE8262F)

/**
 * Watch history: every title with playback progress (in-progress or
 * completed), most recently watched first, as a poster grid with the same
 * filters as the reference: text filter, Movies/Series toggles, sort, and a
 * clear-all (trash) action.
 */
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel = hiltViewModel(),
    showBuiltInHeader: Boolean = true,
    onNavigateToDetail: (String, String, String?) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val cinema = LocalCinemaStyle.current
    var showClearConfirm by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    val firstPosterRequester = remember { FocusRequester() }
    var autoFocusDone by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.isLoaded, uiState.items.size) {
        if (!autoFocusDone && uiState.isLoaded && uiState.items.isNotEmpty()) {
            autoFocusDone = true
            if (isTvFlavorBuild) {
                runCatching { firstPosterRequester.requestFocus() }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (cinema) CinemaTokens.Page else NuvioTheme.colors.Background)
            .padding(
                top = if (cinema) LibraryTop else NuvioTheme.spacing.xl,
                start = if (cinema) CinemaTokens.SideMargin else NuvioTheme.spacing.xxxl,
                end = if (cinema) CinemaTokens.SideMargin else NuvioTheme.spacing.xxxl
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.nav_history),
                style = MaterialTheme.typography.headlineMedium,
                color = if (showBuiltInHeader) NuvioTheme.colors.TextPrimary else Color.Transparent,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Spacer(Modifier.weight(1f))
            if (uiState.isLoaded) {
                val canClear = uiState.items.isNotEmpty()
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(50))
                        .then(if (isTvFlavorBuild) Modifier.tvKeyClick(enabled = canClear) { showClearConfirm = true } else Modifier)
                        .tvFocusOutline()
                        .clickable(enabled = canClear) { showClearConfirm = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        CinemaGlyphs.Trash,
                        contentDescription = stringResource(R.string.history_clear_action),
                        tint = NuvioTheme.colors.TextSecondary.copy(alpha = if (canClear) 1f else 0.35f),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HistorySearchField(
                query = uiState.query,
                onQueryChange = viewModel::onQueryChange,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HistoryFilterChip(
                label = stringResource(R.string.type_movies),
                selected = uiState.showMovies,
                showTick = true,
                onClick = viewModel::onToggleMovies
            )
            HistoryFilterChip(
                label = stringResource(R.string.type_series),
                selected = uiState.showSeries,
                showTick = true,
                onClick = viewModel::onToggleSeries
            )
            HistoryFilterChip(
                label = stringResource(
                    when (uiState.sort) {
                        HistorySort.RECENT -> R.string.history_sort_recent
                        HistorySort.NAME -> R.string.history_sort_name
                        HistorySort.NAME_DESC -> R.string.history_sort_name_desc
                    }
                ),
                selected = false,
                showTick = false,
                showChevron = true,
                onClick = { showSortSheet = true }
            )
        }

        Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))

        if (uiState.isLoaded && uiState.items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        CinemaGlyphs.History,
                        contentDescription = null,
                        tint = NuvioTheme.colors.TextTertiary,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))
                    Text(
                        text = stringResource(R.string.history_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = NuvioTheme.colors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(NuvioTheme.spacing.xs))
                    Text(
                        text = stringResource(R.string.history_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextSecondary
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(124.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = NuvioTheme.spacing.xl),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                itemsIndexed(
                    items = uiState.items,
                    key = { _, item -> item.contentId }
                ) { index, item ->
                    HistoryPosterCard(
                        item = item,
                        focusRequester = if (index == 0) firstPosterRequester else null,
                        onClick = {
                            onNavigateToDetail(item.contentId, item.contentType, item.addonBaseUrl)
                        }
                    )
                }
            }
        }
    }

    if (showClearConfirm) {
        NuvioDialog(
            onDismiss = { showClearConfirm = false },
            title = stringResource(R.string.history_clear_action),
            subtitle = stringResource(R.string.history_clear_body)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = { showClearConfirm = false }) {
                    Text(text = stringResource(android.R.string.cancel))
                }
                Spacer(modifier = Modifier.width(NuvioTheme.spacing.sm))
                Button(
                    onClick = {
                        showClearConfirm = false
                        viewModel.clearAll()
                    }
                ) {
                    Text(text = stringResource(R.string.history_clear_action))
                }
            }
        }
    }

    if (showSortSheet) {
        val selectedRowFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { selectedRowFocus.requestFocusAfterFrames() }
        FixedSheetWindow(
            title = stringResource(R.string.history_sort_title),
            onDismiss = { showSortSheet = false }
        ) {
            SheetOptionRow(
                label = stringResource(R.string.history_sort_recent),
                selected = uiState.sort == HistorySort.RECENT,
                focusRequester = if (uiState.sort == HistorySort.RECENT) selectedRowFocus else null,
                onClick = { viewModel.onSelectSort(HistorySort.RECENT); showSortSheet = false }
            )
            SheetOptionRow(
                label = stringResource(R.string.history_sort_name),
                selected = uiState.sort == HistorySort.NAME,
                focusRequester = if (uiState.sort == HistorySort.NAME) selectedRowFocus else null,
                onClick = { viewModel.onSelectSort(HistorySort.NAME); showSortSheet = false }
            )
            SheetOptionRow(
                label = stringResource(R.string.history_sort_name_desc),
                selected = uiState.sort == HistorySort.NAME_DESC,
                focusRequester = if (uiState.sort == HistorySort.NAME_DESC) selectedRowFocus else null,
                onClick = { viewModel.onSelectSort(HistorySort.NAME_DESC); showSortSheet = false }
            )
        }
    }
}

@Composable
private fun HistorySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .clip(shape)
            .background(NuvioTheme.colors.BackgroundCard)
            .border(1.dp, NuvioTheme.colors.Border, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            CinemaGlyphs.Search,
            contentDescription = null,
            tint = NuvioTheme.colors.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.history_filter_hint),
                    style = MaterialTheme.typography.bodyLarge,
                    color = NuvioTheme.colors.TextSecondary,
                    maxLines = 1
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = NuvioTheme.colors.TextPrimary),
                cursorBrush = SolidColor(NuvioTheme.colors.TextPrimary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
            )
        }
    }
}

@Composable
private fun HistoryFilterChip(
    label: String,
    selected: Boolean,
    showTick: Boolean,
    showChevron: Boolean = false,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(50)
    val foreground = if (selected) Color.Black else NuvioTheme.colors.TextPrimary
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) Color.White else Color.Transparent)
            .then(
                if (selected) {
                    Modifier
                } else {
                    Modifier.border(1.dp, NuvioTheme.colors.Border, shape)
                }
            )
            .tvKeyClick { onClick() }
            .tvFocusOutline(color = androidx.compose.ui.graphics.Color(0xFF4B5363))
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showTick && selected) {
            Icon(
                CinemaGlyphs.Tick,
                contentDescription = null,
                tint = foreground,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = label,
            color = foreground,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
        if (showChevron) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                CinemaGlyphs.ChevronDown,
                contentDescription = null,
                tint = foreground,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun HistoryPosterCard(
    item: WatchProgress,
    focusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val imageUrl = item.poster?.takeIf { it.isNotBlank() } ?: item.backdrop
    val progressFraction = item.progressPercentage

    Column {
        LightweightBoxCard(
            onClick = onClick,
            shape = shape,
            containerColor = Color.Transparent,
            focusedBorder = if (isTvFlavorBuild) {
                Border(border = BorderStroke(3.5.dp, Color.White), shape = shape)
            } else {
                Border.None
            },
            focusedScale = if (isTvFlavorBuild) 1.06f else 1f,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(shape)
                    .background(NuvioTheme.colors.BackgroundCard),
                contentAlignment = Alignment.Center
            ) {
                if (!imageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        CinemaGlyphs.Film,
                        contentDescription = null,
                        tint = NuvioTheme.colors.TextTertiary,
                        modifier = Modifier.size(40.dp)
                    )
                }
                if (progressFraction > 0.001f && progressFraction < 0.999f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(progressFraction)
                            .height(3.dp)
                            .background(HistoryProgressColor)
                    )
                }
            }
        }
        Text(
            text = item.name,
            style = MaterialTheme.typography.titleSmall,
            color = NuvioTheme.colors.TextPrimary,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp)
        )
        if (item.contentType == "series" && item.season != null && item.episode != null) {
            Text(
                text = "S${item.season} · E${item.episode}",
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextSecondary,
                maxLines = 1,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp)
            )
        }
    }
}
