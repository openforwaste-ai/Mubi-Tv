package com.nuvio.tv.ui.screens.history

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.repository.WatchProgressRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class HistorySort {
    RECENT,
    NAME
}

@Immutable
data class HistoryUiState(
    val items: List<WatchProgress> = emptyList(),
    val query: String = "",
    val showMovies: Boolean = true,
    val showSeries: Boolean = true,
    val sort: HistorySort = HistorySort.RECENT,
    val isLoaded: Boolean = false
)

/**
 * Watch history built from the same progress store as Continue Watching:
 * one entry per title (its most recent watch), most recent first.
 */
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val watchProgressRepository: WatchProgressRepository
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val showMoviesFlow = MutableStateFlow(true)
    private val showSeriesFlow = MutableStateFlow(true)
    private val sortFlow = MutableStateFlow(HistorySort.RECENT)

    val uiState: StateFlow<HistoryUiState> = combine(
        watchProgressRepository.allProgress,
        queryFlow,
        showMoviesFlow,
        showSeriesFlow,
        sortFlow
    ) { progress, query, showMovies, showSeries, sort ->
        val deduped = progress
            .sortedByDescending { it.lastWatched }
            .distinctBy { it.contentId }
        val trimmedQuery = query.trim()
        val filtered = deduped.filter { item ->
            val isSeries = item.contentType == "series"
            val typeMatches = if (isSeries) showSeries else showMovies
            typeMatches && (
                trimmedQuery.isEmpty() ||
                    item.name.contains(trimmedQuery, ignoreCase = true)
                )
        }
        val sorted = when (sort) {
            HistorySort.RECENT -> filtered
            HistorySort.NAME -> filtered.sortedBy { it.name.lowercase() }
        }
        HistoryUiState(
            items = sorted,
            query = query,
            showMovies = showMovies,
            showSeries = showSeries,
            sort = sort,
            isLoaded = true
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HistoryUiState()
    )

    fun onQueryChange(query: String) {
        queryFlow.value = query
    }

    fun onToggleMovies() {
        showMoviesFlow.value = !showMoviesFlow.value
    }

    fun onToggleSeries() {
        showSeriesFlow.value = !showSeriesFlow.value
    }

    fun cycleSort() {
        sortFlow.value = if (sortFlow.value == HistorySort.RECENT) {
            HistorySort.NAME
        } else {
            HistorySort.RECENT
        }
    }

    fun clearAll(onCleared: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching { watchProgressRepository.clearAll() }
            onCleared()
        }
    }
}
