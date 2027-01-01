package com.nuvio.tv.data.local

import com.nuvio.tv.core.profile.ProfileManager
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The Discover choice of each profile, held only while the app is open:
 * after a complete close, Discover starts from its default again.
 */
@Singleton
class DiscoverSelectionDataStore @Inject constructor(
    private val profileManager: ProfileManager
) {
    private companion object {
        const val DEFAULT_CATALOG_KEY = "com.linvo.cinemeta_movie_top"
    }

    private val selectedCatalogKeys = ConcurrentHashMap<Int, String>()

    fun getSelectedCatalogKey(): String =
        selectedCatalogKeys[profileManager.activeProfileId.value] ?: DEFAULT_CATALOG_KEY

    fun setSelectedCatalogKey(catalogKey: String) {
        val normalized = catalogKey.trim()
        if (normalized.isEmpty()) return
        selectedCatalogKeys[profileManager.activeProfileId.value] = normalized
    }
}
