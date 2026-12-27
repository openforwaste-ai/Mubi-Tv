package com.nuvio.tv.ui.screens.tmdb

/**
 * Curated streaming platforms (TMDB networks) and studios (TMDB
 * production companies) shown by the Discover "Studio" type, mirroring
 * the logo sections on the detail page. IDs and logo paths are TMDB's
 * own; tapping an entry opens Discover filtered by that network/company
 * (networks filter TV, companies filter movies first — the type pill
 * can switch between them afterwards).
 */
internal data class DiscoverStudioEntry(
    val name: String,
    val logoUrl: String,
    /** TMDB company id for studios, null for networks. */
    val companyId: Int? = null,
    /** TMDB network id for streaming platforms, null for companies. */
    val networkId: Int? = null,
    val tab: TmdbFilterTab
)

private fun tmdbLogo(path: String): String = "https://image.tmdb.org/t/p/w500$path"

/** Streaming platforms (TMDB TV networks). */
internal val discoverStudioNetworks: List<DiscoverStudioEntry> = listOf(
    DiscoverStudioEntry(
        name = "Netflix",
        logoUrl = tmdbLogo("/wwemzKWzjKYJFfCeiB57q3r4Bcm.png"),
        networkId = 213,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "Prime Video",
        logoUrl = tmdbLogo("/w7HfLNm9CWwRmAMU58udl2L7We7.png"),
        networkId = 1024,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "Disney+",
        logoUrl = tmdbLogo("/1edZOYAfoyZyZ3rklNSiUpXX30Q.png"),
        networkId = 2739,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "HBO",
        logoUrl = tmdbLogo("/tuomPhY2UtuPTqqFnKMVHvSb724.png"),
        networkId = 49,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "Apple TV",
        logoUrl = tmdbLogo("/bngHRFi794mnMq34gfVcm9nDxN1.png"),
        networkId = 2552,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "Hulu",
        logoUrl = tmdbLogo("/pqUTCleNUiTLAVlelGxUgWn1ELh.png"),
        networkId = 453,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "Paramount+",
        logoUrl = tmdbLogo("/fi83B1oztoS47xxcemFdPMhIzK.png"),
        networkId = 4330,
        tab = TmdbFilterTab.TV
    )
)

/** Film studios and production companies (TMDB companies). */
internal val discoverStudios: List<DiscoverStudioEntry> = listOf(
    DiscoverStudioEntry(
        name = "Netflix",
        logoUrl = tmdbLogo("/tyHnxjQJLH6h4iDQKhN5iqebWmX.png"),
        companyId = 178464,
        tab = TmdbFilterTab.MOVIE
    ),
    DiscoverStudioEntry(
        name = "Walt Disney Pictures",
        logoUrl = tmdbLogo("/wdrCwmRnLFJhEoH8GSfymY85KHT.png"),
        companyId = 2,
        tab = TmdbFilterTab.MOVIE
    ),
    DiscoverStudioEntry(
        name = "Pixar",
        logoUrl = tmdbLogo("/1TjvGVDMYsj6JBxOAkUHpPEwLf7.png"),
        companyId = 3,
        tab = TmdbFilterTab.MOVIE
    ),
    DiscoverStudioEntry(
        name = "Marvel Studios",
        logoUrl = tmdbLogo("/mIkZDuulwMPzESbzF9lg3rD8CcO.png"),
        companyId = 420,
        tab = TmdbFilterTab.MOVIE
    ),
    DiscoverStudioEntry(
        name = "Warner Bros. Pictures",
        logoUrl = tmdbLogo("/zhD3hhtKB5qyv7ZeL4uLpNxgMVU.png"),
        companyId = 174,
        tab = TmdbFilterTab.MOVIE
    ),
    DiscoverStudioEntry(
        name = "Universal Pictures",
        logoUrl = tmdbLogo("/8lvHyhjr8oUKOOy2dKXoALWKdp0.png"),
        companyId = 33,
        tab = TmdbFilterTab.MOVIE
    ),
    DiscoverStudioEntry(
        name = "Paramount Pictures",
        logoUrl = tmdbLogo("/mMr8s78RBL5nzBzkvak9YtwjWQO.png"),
        companyId = 4,
        tab = TmdbFilterTab.MOVIE
    ),
    DiscoverStudioEntry(
        name = "Columbia Pictures",
        logoUrl = tmdbLogo("/71BqEFAF4V3qjjMPCpLuyJFB9A.png"),
        companyId = 5,
        tab = TmdbFilterTab.MOVIE
    ),
    DiscoverStudioEntry(
        name = "DreamWorks Animation",
        logoUrl = tmdbLogo("/3BPX5VGBov8SDqTV7wC1L1xShAS.png"),
        companyId = 521,
        tab = TmdbFilterTab.MOVIE
    ),
    DiscoverStudioEntry(
        name = "Studio Ghibli",
        logoUrl = tmdbLogo("/uFuxPEZRUcBTEiYIxjHJq62Vr77.png"),
        companyId = 10342,
        tab = TmdbFilterTab.MOVIE
    ),
    DiscoverStudioEntry(
        name = "A24",
        logoUrl = tmdbLogo("/1ZXsGaFPgrgS6ZZGS37AqD5uU12.png"),
        companyId = 41077,
        tab = TmdbFilterTab.MOVIE
    ),
    DiscoverStudioEntry(
        name = "Amazon Studios",
        logoUrl = tmdbLogo("/oRR9EXVoKP9szDkVKlze5HVJS7g.png"),
        companyId = 20580,
        tab = TmdbFilterTab.MOVIE
    )
)
