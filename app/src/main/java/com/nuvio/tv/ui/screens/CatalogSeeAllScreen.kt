package com.nuvio.tv.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.catalogRowLegacyKey
import com.nuvio.tv.domain.model.legacyKey
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsViewModel
import com.nuvio.tv.ui.screens.home.HomeEvent
import com.nuvio.tv.ui.screens.home.HomeViewModel
import com.nuvio.tv.ui.screens.home.cinema.CinemaShelfPosters
import com.nuvio.tv.ui.screens.home.cinema.CinemaShelvesContent
import com.nuvio.tv.ui.screens.home.cinema.CinemaShelvesState
import com.nuvio.tv.ui.screens.home.cinema.collectionShelves
import com.nuvio.tv.ui.screens.home.homeItemStatusKey
import com.nuvio.tv.ui.screens.search.SearchEvent
import com.nuvio.tv.ui.screens.search.SearchViewModel

@Composable
fun CatalogSeeAllScreen(
    catalogId: String,
    addonId: String,
    type: String,
    collectionColour: Int = -1,
    searchViewModel: SearchViewModel? = null,
    serverCatalog: ServerCatalogViewModel? = null,
    viewModel: HomeViewModel = hiltViewModel(),
    posterOptionsViewModel: PosterOptionsViewModel = hiltViewModel(),
    onNavigateToDetail: (String, String, String) -> Unit,
    onBackPress: () -> Unit
) {
    val posterOptionsController = searchViewModel?.posterOptions ?: posterOptionsViewModel.controller
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val fullCatalogRows by viewModel.fullCatalogRows.collectAsStateWithLifecycle()

    val catalogKey = catalogRowLegacyKey(addonId, type, catalogId)
    val watchedMovies = searchViewModel?.watchedMovieIds?.collectAsStateWithLifecycle()
    val watchedSeries = searchViewModel?.watchedSeriesIds?.collectAsStateWithLifecycle()
    val row = when {
        serverCatalog != null -> serverCatalog.row.collectAsStateWithLifecycle().value
        searchViewModel != null -> searchViewModel.uiState.collectAsStateWithLifecycle().value
            .catalogRows.find { it.legacyKey() == catalogKey }
        else -> fullCatalogRows.find { it.legacyKey() == catalogKey }
    }
    val failed = serverCatalog?.failed?.collectAsStateWithLifecycle()?.value == true
    LaunchedEffect(catalogKey, row == null) {
        if (serverCatalog == null && searchViewModel == null && row == null) {
            viewModel.requestLazyCatalogLoad(catalogKey)
        }
    }

    val shelves = remember(row) { row?.let(::collectionShelves).orEmpty() }
    val state = CinemaShelvesState(
        title = row?.catalogName ?: stringResource(R.string.catalog_see_all_empty_title),
        colour = collectionColour.takeIf { it >= 0 } ?: (row?.legacyKey() ?: catalogKey).hashCode(),
        rows = shelves,
        loading = row?.isLoading ?: !failed
    )
    CinemaShelvesContent(
        state = state,
        posterCardStyle = CinemaShelfPosters,
        onNavigateToDetail = onNavigateToDetail,
        onBackPress = onBackPress,
        posterOptions = posterOptionsController,
        isItemWatched = { item ->
            when {
                searchViewModel == null -> uiState.movieWatchedStatus[homeItemStatusKey(item.id, item.apiType)] == true
                item.apiType.equals("series", true) || item.apiType.equals("tv", true) ->
                    watchedSeries?.value?.contains(item.id) == true
                else -> watchedMovies?.value?.contains(item.id) == true
            }
        },
        onNearEnd = {
            if (row != null && row.hasMore && !row.isLoading) {
                when {
                    serverCatalog != null -> serverCatalog.loadMore()
                    searchViewModel != null -> searchViewModel.onEvent(
                        SearchEvent.LoadMoreCatalog(row.catalogId, row.addonId, row.apiType)
                    )
                    else -> viewModel.onEvent(HomeEvent.OnLoadMoreCatalog(catalogId, addonId, type))
                }
            }
        }
    )
}
