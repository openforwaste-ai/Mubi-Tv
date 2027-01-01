package com.nuvio.tv.core

/** Independent LRU stores. Keep first-party and add-on traffic isolated. */
internal object DiskCacheBudget {
    private const val MiB = 1024L * 1024L
    const val ARTWORK = 48 * MiB
    // TV posters and backdrops are large: 48 MiB evicted Home's own artwork between launches.
    const val TV_ARTWORK = 128 * MiB
    const val BADGES = 4 * MiB
    const val HTTP = 6 * MiB
    const val ADDON_HTTP = 6 * MiB
}
