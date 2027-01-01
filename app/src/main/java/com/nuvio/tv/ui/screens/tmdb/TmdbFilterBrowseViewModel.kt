package com.nuvio.tv.ui.screens.tmdb

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.domain.model.TmdbCollectionMediaType
import com.nuvio.tv.core.tmdb.TmdbCollectionSourceResolver
import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbDiscoverResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject

enum class TmdbFilterTab { MOVIE, ANIME, TV }

enum class TmdbFilterSort { HOTTEST, LATEST, TOP_RATED, MOST_VOTED }

/** The "South Indian" language choice: Tamil, Telugu, Malayalam, Kannada and Tulu. */
internal const val SOUTH_INDIAN_LANGUAGES = "ta|te|ml|kn|tcy"

/** TMDB is asked once per language, so one page of each is put back into the chosen order. */
internal fun mergeByLanguage(
    pages: List<List<TmdbDiscoverResult>>,
    sort: TmdbFilterSort
): List<TmdbDiscoverResult> {
    if (pages.size == 1) return pages.first()
    val all = pages.flatten().distinctBy { it.id }
    return when (sort) {
        TmdbFilterSort.HOTTEST -> all.sortedByDescending { it.popularity ?: 0.0 }
        TmdbFilterSort.LATEST -> all.sortedByDescending { it.releaseDate ?: it.firstAirDate ?: "" }
        TmdbFilterSort.TOP_RATED -> all.sortedByDescending { it.voteAverage ?: 0.0 }
        TmdbFilterSort.MOST_VOTED -> all.sortedByDescending { it.voteCount ?: 0 }
    }
}

data class TmdbFilterItem(
    val id: Int,
    /** Detail id in the form the rest of the app understands ("tmdb:123"). */
    val detailId: String,
    /** "movie" or "series" for detail routing. */
    val mediaType: String,
    val title: String,
    val posterUrl: String?,
    val rating: Double?,
    /** "Action, Adventure • United States" style subtitle (may be empty). */
    val subtitle: String
)

data class TmdbFilterBrowseUiState(
    val title: String = "Filter",
    val tab: TmdbFilterTab = TmdbFilterTab.MOVIE,
    val items: List<TmdbFilterItem> = emptyList(),
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val endReached: Boolean = false,
    val error: Boolean = false,
    val genreId: Int? = null,
    val countryCode: String? = null,
    val year: Int? = null,
    val ratingMin: Float = 0f,
    val ratingMax: Float = 10f,
    val language: String? = null,
    val companyId: Int? = null,
    val networkId: Int? = null,
    val studioName: String? = null,
    val sort: TmdbFilterSort = TmdbFilterSort.HOTTEST,
    val movieGenres: Map<Int, String> = emptyMap(),
    val tvGenres: Map<Int, String> = emptyMap()
) {
    val genres: Map<Int, String>
        get() = if (tab == TmdbFilterTab.MOVIE) movieGenres else tvGenres

    val selectedGenreName: String?
        get() = genreId?.let { genres[it] }

    /** True while a network/company filter from the Studio pill is active. */
    val hasStudioFilter: Boolean
        get() = companyId != null || networkId != null

    /** The curated Studio picker entry matching the active ids, if any. */
    internal val selectedStudioEntry: DiscoverStudioEntry?
        get() = (discoverStudioNetworks + discoverStudios).firstOrNull { entry ->
            (companyId != null && entry.companyId == companyId) ||
                (networkId != null && entry.networkId == networkId)
        }

    /** Active studio/platform name for the Studio pill label. */
    val selectedStudioName: String?
        get() = studioName?.takeIf { it.isNotBlank() } ?: selectedStudioEntry?.name
}

data class TmdbCountryOption(val code: String, val name: String)

/** Country filter options: common countries first, then the rest A–Z. */
val tmdbFilterCountryOptions: List<TmdbCountryOption> by lazy {
    val popular = listOf(
        "US", "IN", "JP", "KR", "GB", "CN", "FR", "DE", "ES", "IT", "CA", "AU",
        "BR", "MX", "RU", "TR", "ID", "TH", "PH", "NL", "SE", "NO", "DK", "FI",
        "PL", "NZ", "ZA", "EG", "AE", "SA", "AR", "CL", "CO", "PK", "BD", "LK", "NP"
    )
    fun option(code: String): TmdbCountryOption {
        val name = Locale("", code).getDisplayCountry(Locale.ENGLISH)
        return TmdbCountryOption(code, name.ifBlank { code })
    }
    val rest = Locale.getISOCountries()
        .filter { it !in popular }
        .map { option(it) }
        .sortedBy { it.name }
    popular.map { option(it) } + rest
}

@HiltViewModel
class TmdbFilterBrowseViewModel @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val tmdbCollectionSourceResolver: TmdbCollectionSourceResolver,
    private val tmdbSettingsDataStore: TmdbSettingsDataStore,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val initialTab = when (savedStateHandle.get<String>("tab")) {
        "anime" -> TmdbFilterTab.ANIME
        "tv" -> TmdbFilterTab.TV
        else -> TmdbFilterTab.MOVIE
    }
    private val initialGenreId = savedStateHandle.get<Int>("genreId")?.takeIf { it > 0 }
    private val initialLanguage = savedStateHandle.get<String>("language")?.takeIf { it.isNotBlank() }
    private val companyId = savedStateHandle.get<Int>("companyId")?.takeIf { it > 0 }
    private val networkId = savedStateHandle.get<Int>("networkId")?.takeIf { it > 0 }
    private val initialSort = when (savedStateHandle.get<String>("sort")) {
        "latest" -> TmdbFilterSort.LATEST
        "top_rated" -> TmdbFilterSort.TOP_RATED
        "most_voted" -> TmdbFilterSort.MOST_VOTED
        else -> TmdbFilterSort.HOTTEST
    }
    private val initialYear = savedStateHandle.get<Int>("year")?.takeIf { it > 0 }
    private val initialRatingGte = savedStateHandle.get<Float>("ratingGte")?.takeIf { it >= 0f }
    private val initialRatingLte = savedStateHandle.get<Float>("ratingLte")?.takeIf { it >= 0f }
    private val initialTitle = savedStateHandle.get<String>("title")?.takeIf { it.isNotBlank() }

    private val _uiState = MutableStateFlow(
        TmdbFilterBrowseUiState(
            title = initialTitle ?: "Filter",
            tab = initialTab,
            genreId = initialGenreId?.takeIf { !(initialTab == TmdbFilterTab.ANIME && it == ANIME_GENRE_ID) },
            year = initialYear,
            ratingMin = initialRatingGte ?: 0f,
            ratingMax = initialRatingLte ?: 10f,
            language = initialLanguage?.takeIf { !(initialTab == TmdbFilterTab.ANIME && it == "ja") },
            sort = initialSort,
            companyId = companyId,
            networkId = networkId
        )
    )
    val uiState: StateFlow<TmdbFilterBrowseUiState> = _uiState.asStateFlow()

    private var currentPage = 1
    private var requestGeneration = 0

    init {
        viewModelScope.launch {
            val movieGenres = runCatching {
                tmdbCollectionSourceResolver.genres(TmdbCollectionMediaType.MOVIE)
            }.getOrDefault(emptyMap())
            val tvGenres = runCatching {
                tmdbCollectionSourceResolver.genres(TmdbCollectionMediaType.TV)
            }.getOrDefault(emptyMap())
            _uiState.update { it.copy(movieGenres = movieGenres, tvGenres = tvGenres) }
            load(reset = true)
        }
    }

    fun onTabSelected(tab: TmdbFilterTab) {
        if (_uiState.value.tab == tab) return
        _uiState.update { state ->
            state.copy(
                tab = tab,
                // Genre ids differ between movie and TV lists.
                genreId = null
            )
        }
        load(reset = true)
    }

    fun onGenreSelected(genreId: Int?) {
        _uiState.update { it.copy(genreId = genreId) }
        load(reset = true)
    }

    fun onCountrySelected(code: String?) {
        _uiState.update { it.copy(countryCode = code) }
        load(reset = true)
    }

    fun onYearSelected(year: Int?) {
        _uiState.update { it.copy(year = year) }
        load(reset = true)
    }

    fun onMoreFiltersConfirmed(sort: TmdbFilterSort, ratingMin: Float, ratingMax: Float, language: String?) {
        _uiState.update {
            it.copy(sort = sort, ratingMin = ratingMin, ratingMax = ratingMax, language = language)
        }
        load(reset = true)
    }

    /** Applies a See All preset in one update (single reload). */
    fun applyDiscoverPreset(
        tab: TmdbFilterTab,
        genreId: Int?,
        countryCode: String?,
        year: Int?,
        sort: TmdbFilterSort,
        ratingMin: Float,
        ratingMax: Float,
        language: String?,
        companyId: Int?,
        networkId: Int?,
        studioName: String? = null
    ) {
        _uiState.update {
            it.copy(
                tab = tab,
                genreId = genreId?.takeIf { id -> !(tab == TmdbFilterTab.ANIME && id == ANIME_GENRE_ID) },
                countryCode = countryCode,
                year = year,
                sort = sort,
                ratingMin = ratingMin,
                ratingMax = ratingMax,
                language = language?.takeIf { lang -> !(tab == TmdbFilterTab.ANIME && lang == "ja") },
                companyId = companyId,
                networkId = networkId,
                studioName = studioName?.takeIf { it.isNotBlank() }
            )
        }
        load(reset = true)
    }

    /**
     * Applies a Studio picker entry as one more filter dimension alongside
     * Type / Genre / Country / Year / sort / rating / language instead of
     * resetting them. The current Type is kept (so a company can filter
     * movies, series or anime); the only exception is a TV network picked
     * while Movie is selected, which switches to Series because TMDB
     * networks only exist on the TV endpoint (the genre is cleared then,
     * as genre ids differ between the movie and TV lists).
     */
    internal fun onStudioSelected(entry: DiscoverStudioEntry) {
        val current = _uiState.value
        val nextTab = if (entry.networkId != null && current.tab == TmdbFilterTab.MOVIE) {
            TmdbFilterTab.TV
        } else {
            current.tab
        }
        _uiState.update { state ->
            state.copy(
                tab = nextTab,
                genreId = if (nextTab == state.tab) state.genreId else null,
                companyId = entry.companyId,
                networkId = entry.networkId,
                studioName = entry.name
            )
        }
        load(reset = true)
    }

    /** Removes only the Studio filter; every other filter stays as-is. */
    fun onStudioCleared() {
        val current = _uiState.value
        if (!current.hasStudioFilter && current.studioName == null) return
        _uiState.update {
            it.copy(companyId = null, networkId = null, studioName = null)
        }
        load(reset = true)
    }

    /** Leaving Discover returns the sort to Hottest; the other filters stay. */
    fun resetSort() {
        if (_uiState.value.sort == TmdbFilterSort.HOTTEST) return
        _uiState.update { it.copy(sort = TmdbFilterSort.HOTTEST) }
        load(reset = true)
    }

    fun onRetry() = load(reset = true)

    fun onLoadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || state.endReached || state.items.isEmpty()) return
        load(reset = false)
    }

    private fun load(reset: Boolean) {
        viewModelScope.launch {
            val generation = if (reset) ++requestGeneration else requestGeneration
            if (reset) {
                currentPage = 1
                _uiState.update {
                    it.copy(items = emptyList(), isLoading = true, isLoadingMore = false, endReached = false, error = false)
                }
            } else {
                _uiState.update { it.copy(isLoadingMore = true) }
            }
            val state = _uiState.value
            val page = currentPage
            val result = runCatching {
                withContext(Dispatchers.IO) { fetchPage(state, page) }
            }
            if (generation != requestGeneration) return@launch
            val success = result.getOrNull()
            if (success == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        error = it.items.isEmpty()
                    )
                }
                if (!reset) currentPage--
                return@launch
            }
            val (items, hasMore) = success
            currentPage = page + 1
            _uiState.update {
                val merged = if (reset) items else (it.items + items).distinctBy { item -> item.detailId }
                it.copy(
                    items = merged,
                    isLoading = false,
                    isLoadingMore = false,
                    endReached = !hasMore,
                    error = false
                )
            }
        }
    }

    private suspend fun fetchPage(
        state: TmdbFilterBrowseUiState,
        page: Int
    ): Pair<List<TmdbFilterItem>, Boolean> {
        val language = tmdbSettingsDataStore.settings.first().language
        val isMovie = state.tab == TmdbFilterTab.MOVIE
        val sortBy = when (state.sort) {
            TmdbFilterSort.HOTTEST -> "popularity.desc"
            TmdbFilterSort.LATEST -> if (isMovie) "primary_release_date.desc" else "first_air_date.desc"
            TmdbFilterSort.TOP_RATED -> "vote_average.desc"
            TmdbFilterSort.MOST_VOTED -> "vote_count.desc"
        }
        val genreIds = buildList {
            if (state.tab == TmdbFilterTab.ANIME) add(ANIME_GENRE_ID)
            state.genreId?.let { if (it !in this) add(it) }
        }.takeIf { it.isNotEmpty() }?.joinToString(",")
        val originalLanguage = when {
            state.tab == TmdbFilterTab.ANIME -> state.language ?: "ja"
            else -> state.language
        }
        // TMDB networks only exist on the TV discover endpoint, so a
        // network filter combined with the Movie tab matches nothing.
        // Return an empty page instead of silently dropping the network
        // filter and showing unrelated movies.
        if (isMovie && state.networkId != null) {
            return emptyList<TmdbFilterItem>() to false
        }
        val ratingGte = state.ratingMin.takeIf { it > 0f }?.toDouble()
        val ratingLte = state.ratingMax.takeIf { it < 10f }?.toDouble()
        // Regional titles rarely collect hundreds of votes: the worldwide bar would leave a handful.
        val narrowed = originalLanguage != null || state.countryCode != null || state.hasStudioFilter
        val voteCountGte = when {
            state.sort != TmdbFilterSort.TOP_RATED -> null
            narrowed -> REGIONAL_MIN_VOTES
            else -> WORLDWIDE_MIN_VOTES
        }
        suspend fun discover(forLanguage: String?) = if (isMovie) {
            tmdbApi.discoverMovies(
                apiKey = BuildConfig.TMDB_API_KEY,
                language = language,
                page = page,
                sortBy = sortBy,
                withCompanies = state.companyId?.toString(),
                voteCountGte = voteCountGte,
                withGenres = genreIds,
                voteAverageGte = ratingGte,
                voteAverageLte = ratingLte,
                withOriginalLanguage = forLanguage,
                withOriginCountry = state.countryCode,
                year = state.year
            ).body()
        } else {
            tmdbApi.discoverTv(
                apiKey = BuildConfig.TMDB_API_KEY,
                language = language,
                page = page,
                sortBy = sortBy,
                withCompanies = state.companyId?.toString(),
                withNetworks = state.networkId?.toString(),
                voteCountGte = voteCountGte,
                withGenres = genreIds,
                voteAverageGte = ratingGte,
                voteAverageLte = ratingLte,
                withOriginalLanguage = forLanguage,
                withOriginCountry = state.countryCode,
                firstAirDateYear = state.year
            ).body()
        } ?: error("Empty TMDB discover response")
        val responses = coroutineScope {
            (originalLanguage?.split("|") ?: listOf(null)).map { async { discover(it) } }.awaitAll()
        }
        val genreMap = state.genres
        val items = mergeByLanguage(responses.map { it.results.orEmpty() }, state.sort).mapNotNull { result ->
            result.toFilterItem(isMovieTab = isMovie, genreMap = genreMap)
        }
        val hasMore = items.isNotEmpty() &&
            responses.any { (it.page ?: page) < (it.totalPages ?: page) }
        return items to hasMore
    }

    private fun TmdbDiscoverResult.toFilterItem(
        isMovieTab: Boolean,
        genreMap: Map<Int, String>
    ): TmdbFilterItem? {
        val title = title?.takeIf { it.isNotBlank() }
            ?: name?.takeIf { it.isNotBlank() }
            ?: originalTitle?.takeIf { it.isNotBlank() }
            ?: originalName?.takeIf { it.isNotBlank() }
            ?: return null
        val genreNames = genreIds.orEmpty().mapNotNull { genreMap[it] }.take(3)
        val countryName = originCountry?.firstOrNull()?.let { code ->
            Locale("", code).getDisplayCountry(Locale.ENGLISH).takeIf { it.isNotBlank() } ?: code
        }
        val subtitle = buildList {
            if (genreNames.isNotEmpty()) add(genreNames.joinToString(", "))
            if (!countryName.isNullOrBlank()) add(countryName)
        }.joinToString(" • ")
        return TmdbFilterItem(
            id = id,
            detailId = "tmdb:$id",
            mediaType = if (isMovieTab) "movie" else "series",
            title = title,
            posterUrl = posterPath?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w500$it" },
            rating = voteAverage?.takeIf { it > 0.0 },
            subtitle = subtitle
        )
    }

    private companion object {
        const val ANIME_GENRE_ID = 16
        const val WORLDWIDE_MIN_VOTES = 300
        const val REGIONAL_MIN_VOTES = 10
    }
}
