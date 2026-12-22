// use an integer for version numbers (bump on every published build)
version = 1

cloudstream {
    language = "hi"

    description = "NetMirror (netmirror.movie) - Netflix, Prime Video and Hotstar mirrors in multiple languages"
    authors = listOf("Nuvio")

    /**
     * Status int as the following:
     * 0: Down
     * 1: Ok
     * 2: Slow
     * 3: Beta only
     * */
    status = 1
    tvTypes = listOf(
        "Movie",
        "TvSeries"
    )

    iconUrl = "https://netmirror.movie/images/og-netmirror.jpg?v=1"
}
