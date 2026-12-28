package com.nuvio.tv.domain.model

import androidx.compose.runtime.Immutable

@Immutable
data class CollectionCatalogSource(
    val addonId: String,
    val type: String,
    val catalogId: String,
    val genre: String? = null
)

@Immutable
sealed interface CollectionSource

@Immutable
data class AddonCatalogCollectionSource(
    val addonId: String,
    val type: String,
    val catalogId: String,
    val genre: String? = null
) : CollectionSource

@Immutable
data class TmdbCollectionSource(
    val sourceType: TmdbCollectionSourceType,
    val title: String,
    val tmdbId: Int? = null,
    val mediaType: TmdbCollectionMediaType = TmdbCollectionMediaType.MOVIE,
    val sortBy: String = TmdbCollectionSort.POPULAR_DESC.value,
    val filters: TmdbCollectionFilters = TmdbCollectionFilters()
) : CollectionSource

@Immutable
data class TraktCollectionSource(
    val title: String,
    val traktListId: Long,
    val mediaType: TmdbCollectionMediaType = TmdbCollectionMediaType.MOVIE,
    val sortBy: String = TraktListSort.RANK.value,
    val sortHow: String = TraktSortHow.ASC.value
) : CollectionSource

enum class TmdbCollectionSourceType {
    LIST,
    COLLECTION,
    COMPANY,
    NETWORK,
    DISCOVER,
    PERSON,
    DIRECTOR
}

enum class TmdbCollectionMediaType(val value: String) {
    MOVIE("movie"),
    TV("tv")
}

enum class TmdbCollectionSort(val value: String) {
    ORIGINAL("original"),
    // Sentinel, not a TMDB Discover sort: the resolver routes sources
    // with this sort to the real trending/{media_type}/day endpoint.
    TRENDING("trending"),
    POPULAR_DESC("popularity.desc"),
    VOTE_AVERAGE_DESC("vote_average.desc"),
    VOTE_COUNT_DESC("vote_count.desc"),
    RELEASE_DATE_DESC("primary_release_date.desc"),
    FIRST_AIR_DATE_DESC("first_air_date.desc")
}

enum class TraktListSort(val value: String) {
    RANK("rank"),
    ADDED("added"),
    TITLE("title"),
    RELEASED("released"),
    RUNTIME("runtime"),
    POPULARITY("popularity"),
    PERCENTAGE("percentage"),
    VOTES("votes");

    companion object {
        fun normalize(value: String?): String {
            val raw = value?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.value == raw }?.value ?: RANK.value
        }
    }
}

enum class TraktSortHow(val value: String) {
    ASC("asc"),
    DESC("desc");

    companion object {
        fun normalize(value: String?): String {
            val raw = value?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.value == raw }?.value ?: ASC.value
        }
    }
}

@Immutable
data class TmdbCollectionFilters(
    val withGenres: String? = null,
    val withoutGenres: String? = null,
    val releaseDateGte: String? = null,
    val releaseDateLte: String? = null,
    val voteAverageGte: Double? = null,
    val voteAverageLte: Double? = null,
    val voteCountGte: Int? = null,
    val withOriginalLanguage: String? = null,
    val withOriginCountry: String? = null,
    val withKeywords: String? = null,
    val withoutKeywords: String? = null,
    val withCompanies: String? = null,
    val withoutCompanies: String? = null,
    val withNetworks: String? = null,
    val year: Int? = null,
    val watchRegion: String? = null,
    val withWatchProviders: String? = null,
    val withoutWatchProviders: String? = null
)

/**
 * One-tap TMDB preset rows (title to source), all filtered through TMDB
 * Discover/company/network/trending endpoints. Content rows follow the
 * ClipBox home sequence: Trending Now, Popular TV Shows, then
 * genre rails Anime, Action, Comedy, Horror, Sci-Fi, Drama, Animation,
 * Romance, Thriller, followed by Top Rated/Latest/Adventure/Crime
 * extras. Network and studio rows come near the end: ClipBox renders those as
 * logo strips, while here each is a full poster row, so they no longer
 * lead the catalog. Popular Movies sits last of all and starts disabled
 * (v4 migration in the home pipeline) since Trending covers it. Used for the "Discover" pack collection and as
 * extra presets in the collection editor.
 */
val tmdbDiscoverPresetSources: List<Pair<String, TmdbCollectionSource>> = listOf(
    "Trending Now" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Trending Now",
        mediaType = TmdbCollectionMediaType.MOVIE,
        sortBy = TmdbCollectionSort.TRENDING.value
    ),
    "Popular TV Shows" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Popular TV Shows",
        mediaType = TmdbCollectionMediaType.TV,
        sortBy = TmdbCollectionSort.POPULAR_DESC.value
    ),
    "Anime" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Anime",
        mediaType = TmdbCollectionMediaType.MOVIE,
        filters = TmdbCollectionFilters(withGenres = "16", withOriginalLanguage = "ja")
    ),
    "Action" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Action",
        mediaType = TmdbCollectionMediaType.MOVIE,
        filters = TmdbCollectionFilters(withGenres = "28")
    ),
    "Comedy" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Comedy",
        mediaType = TmdbCollectionMediaType.MOVIE,
        filters = TmdbCollectionFilters(withGenres = "35")
    ),
    "Horror" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Horror",
        mediaType = TmdbCollectionMediaType.MOVIE,
        filters = TmdbCollectionFilters(withGenres = "27")
    ),
    "Sci-Fi" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Sci-Fi",
        mediaType = TmdbCollectionMediaType.MOVIE,
        filters = TmdbCollectionFilters(withGenres = "878")
    ),
    "Drama" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Drama",
        mediaType = TmdbCollectionMediaType.MOVIE,
        filters = TmdbCollectionFilters(withGenres = "18")
    ),
    "Animation" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Animation",
        mediaType = TmdbCollectionMediaType.MOVIE,
        filters = TmdbCollectionFilters(withGenres = "16")
    ),
    "Romance" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Romance",
        mediaType = TmdbCollectionMediaType.MOVIE,
        filters = TmdbCollectionFilters(withGenres = "10749")
    ),
    "Thriller" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Thriller",
        mediaType = TmdbCollectionMediaType.MOVIE,
        filters = TmdbCollectionFilters(withGenres = "53")
    ),
    "Top Rated Movies" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Top Rated Movies",
        mediaType = TmdbCollectionMediaType.MOVIE,
        sortBy = TmdbCollectionSort.VOTE_AVERAGE_DESC.value,
        filters = TmdbCollectionFilters(voteCountGte = 1000)
    ),
    "Top Rated TV Shows" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Top Rated TV Shows",
        mediaType = TmdbCollectionMediaType.TV,
        sortBy = TmdbCollectionSort.VOTE_AVERAGE_DESC.value,
        filters = TmdbCollectionFilters(voteCountGte = 300)
    ),
    "Latest Movies" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Latest Movies",
        mediaType = TmdbCollectionMediaType.MOVIE,
        sortBy = TmdbCollectionSort.RELEASE_DATE_DESC.value,
        filters = TmdbCollectionFilters(voteCountGte = 100)
    ),
    "Latest TV Shows" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Latest TV Shows",
        mediaType = TmdbCollectionMediaType.TV,
        sortBy = TmdbCollectionSort.FIRST_AIR_DATE_DESC.value,
        filters = TmdbCollectionFilters(voteCountGte = 50)
    ),
    "Adventure" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Adventure",
        mediaType = TmdbCollectionMediaType.MOVIE,
        filters = TmdbCollectionFilters(withGenres = "12")
    ),
    "Crime" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Crime",
        mediaType = TmdbCollectionMediaType.MOVIE,
        filters = TmdbCollectionFilters(withGenres = "80")
    ),
    "Netflix" to TmdbCollectionSource(
        TmdbCollectionSourceType.NETWORK, "Netflix", 213, TmdbCollectionMediaType.TV
    ),
    "Apple TV+" to TmdbCollectionSource(
        TmdbCollectionSourceType.NETWORK, "Apple TV+", 2552, TmdbCollectionMediaType.TV
    ),
    "Prime Video" to TmdbCollectionSource(
        TmdbCollectionSourceType.NETWORK, "Prime Video", 1024, TmdbCollectionMediaType.TV
    ),
    "Hulu" to TmdbCollectionSource(
        TmdbCollectionSourceType.NETWORK, "Hulu", 453, TmdbCollectionMediaType.TV
    ),
    "Disney+" to TmdbCollectionSource(
        TmdbCollectionSourceType.NETWORK, "Disney+", 2739, TmdbCollectionMediaType.TV
    ),
    "HBO" to TmdbCollectionSource(
        TmdbCollectionSourceType.NETWORK, "HBO", 49, TmdbCollectionMediaType.TV
    ),
    "Marvel Studios" to TmdbCollectionSource(
        TmdbCollectionSourceType.COMPANY, "Marvel Studios", 420, TmdbCollectionMediaType.MOVIE
    ),
    "Walt Disney Pictures" to TmdbCollectionSource(
        TmdbCollectionSourceType.COMPANY, "Walt Disney Pictures", 2, TmdbCollectionMediaType.MOVIE
    ),
    "Pixar" to TmdbCollectionSource(
        TmdbCollectionSourceType.COMPANY, "Pixar", 3, TmdbCollectionMediaType.MOVIE
    ),
    "Lucasfilm" to TmdbCollectionSource(
        TmdbCollectionSourceType.COMPANY, "Lucasfilm", 1, TmdbCollectionMediaType.MOVIE
    ),
    "Warner Bros." to TmdbCollectionSource(
        TmdbCollectionSourceType.COMPANY, "Warner Bros.", 174, TmdbCollectionMediaType.MOVIE
    ),
    "Paramount Pictures" to TmdbCollectionSource(
        TmdbCollectionSourceType.COMPANY, "Paramount Pictures", 4, TmdbCollectionMediaType.MOVIE
    ),
    "Universal Pictures" to TmdbCollectionSource(
        TmdbCollectionSourceType.COMPANY, "Universal Pictures", 33, TmdbCollectionMediaType.MOVIE
    ),
    // Popular Movies comes last and starts disabled (one-time v4 migration
    // in the home pipeline): Trending Now covers the same ground, so the
    // duplicate row no longer leads Home or wastes a fetch.
    "Popular Movies" to TmdbCollectionSource(
        TmdbCollectionSourceType.DISCOVER, "Popular Movies",
        mediaType = TmdbCollectionMediaType.MOVIE,
        sortBy = TmdbCollectionSort.POPULAR_DESC.value
    ),
)

@Immutable
data class CollectionFolder(
    val id: String,
    val title: String,
    val coverImageUrl: String? = null,
    val focusGifUrl: String? = null,
    val focusGifEnabled: Boolean = true,
    val coverEmoji: String? = null,
    val tileShape: PosterShape = PosterShape.SQUARE,
    val hideTitle: Boolean = false,
    val sources: List<CollectionSource> = emptyList(),
    val heroBackdropUrl: String? = null,
    val heroVideoUrl: String? = null,
    val titleLogoUrl: String? = null
) {
    val catalogSources: List<CollectionCatalogSource>
        get() = sources.mapNotNull { source ->
            (source as? AddonCatalogCollectionSource)?.let {
                CollectionCatalogSource(
                    addonId = it.addonId,
                    type = it.type,
                    catalogId = it.catalogId,
                    genre = it.genre
                )
            }
        }
}

@Immutable
data class Collection(
    val id: String,
    val title: String,
    val backdropImageUrl: String? = null,
    val pinToTop: Boolean = false,
    val focusGlowEnabled: Boolean = true,
    val viewMode: FolderViewMode = FolderViewMode.TABBED_GRID,
    val showAllTab: Boolean = true,
    val folders: List<CollectionFolder> = emptyList()
)
