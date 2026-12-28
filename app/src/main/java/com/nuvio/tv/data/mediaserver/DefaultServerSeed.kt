package com.nuvio.tv.data.mediaserver

/**
 * Personal-build default Jellyfin server, signed in automatically on
 * first launch (one-time, see NuvioApplication.seedDefaultServerIfNeeded)
 * so the server is connected and preferred out of the box. Removing the
 * server in Media servers settings is respected: the seed never re-runs.
 */
internal object DefaultServerSeed {
    const val PROVIDER_ID = "jellyfin"
    const val ADDRESS = "https://pengu.uk"
    const val USERNAME = "pengu-wmgeud"
    const val PASSWORD = "M7j7bWuocGsVgF_RPj4tnGYZ"
}
