package com.nuvio.tv.ui.screens.tmdb

/**
 * Curated streaming platforms (TMDB networks) and studios (TMDB
 * production companies) shown by the Discover Studio pill, mirroring
 * the logo sections on the detail page. IDs and logo paths are TMDB's
 * own (verified against TMDB); tapping an entry applies it as one
 * more Discover filter on top of the current Type/Genre/Country/
 * Year/sort/rating/language selections (networks apply to Series/
 * Anime, companies to every type). Entries without a verified logo
 * path fall back to a text card.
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

/** Streaming platforms and TV networks (TMDB TV networks). */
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
        name = "Disney+ Hotstar",
        logoUrl = tmdbLogo("/eBa3TplonEHlR6S2wjJ616KnwIh.png"),
        networkId = 3919,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "JioHotstar",
        logoUrl = tmdbLogo("/f4UwAB8E6DEQfFhyKEH4NEvwYRt.png"),
        networkId = 8036,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "ZEE5",
        logoUrl = tmdbLogo(""),
        networkId = 9513,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "SonyLIV",
        logoUrl = tmdbLogo("/1PAnuglMmNBiUSFn6HWWtE7GOAJ.png"),
        networkId = 2646,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "HBO",
        logoUrl = tmdbLogo("/tuomPhY2UtuPTqqFnKMVHvSb724.png"),
        networkId = 49,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "HBO Max",
        logoUrl = tmdbLogo("/gqWI9y0owo9sxgzZD7TXOeILYI9.png"),
        networkId = 8304,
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
    ),
    DiscoverStudioEntry(
        name = "ABC",
        logoUrl = tmdbLogo("/ndAvF4JLsliGreX87jAc9GdjmJY.png"),
        networkId = 2,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "CBS",
        logoUrl = tmdbLogo("/wju8KhOUsR5y4bH9p3Jc50hhaLO.png"),
        networkId = 16,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "FOX",
        logoUrl = tmdbLogo("/1DSpHrWyOORkL9N2QHX7Adt31mQ.png"),
        networkId = 19,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "The CW",
        logoUrl = tmdbLogo("/hEpcdJ4O6eitG9ADSnDXNUrlovS.png"),
        networkId = 71,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "AMC",
        logoUrl = tmdbLogo("/pmvRmATOCaDykE6JrVoeYxlFHw3.png"),
        networkId = 174,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "Showtime",
        logoUrl = tmdbLogo("/257LvQnSLHJAWf6rtJjJbxRkJhL.png"),
        networkId = 67,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "STARZ",
        logoUrl = tmdbLogo("/qx3Y9LCaK4mq1ykFuDIfjshlo3U.png"),
        networkId = 318,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "Adult Swim",
        logoUrl = tmdbLogo("/tHZPHOLc6iF27G34cAZGPsMtMSy.png"),
        networkId = 80,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "BBC Two",
        logoUrl = tmdbLogo("/7HVPn1p2w1nC5oRKBehXVHpss7e.png"),
        networkId = 332,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "Disney Channel",
        logoUrl = tmdbLogo("/9AxUB1RdRnm0r5ki8Thb69Jo9Ma.png"),
        networkId = 54,
        tab = TmdbFilterTab.TV
    ),
    DiscoverStudioEntry(
        name = "Freeform",
        logoUrl = tmdbLogo("/jk2Z7WH6JnHSZrxouYh4sireM3a.png"),
        networkId = 1267,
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
        name = "Sony Pictures",
        logoUrl = tmdbLogo("/xAb1o9HrSvKBo9mnXC8fJKDNu00.png"),
        companyId = 34,
        tab = TmdbFilterTab.MOVIE
    ),
    DiscoverStudioEntry(
        name = "Lionsgate",
        logoUrl = tmdbLogo("/cisLn1YAUuptXVBa0xjq7ST9cH0.png"),
        companyId = 1632,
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
