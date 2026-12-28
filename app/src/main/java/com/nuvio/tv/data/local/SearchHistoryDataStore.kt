package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.nuvio.tv.core.profile.ProfileManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** A poster tapped in search results, kept in history beside the searched text. */
data class RecentPosterEntry(
    val id: String,
    val type: String,
    val source: String,
    val posterUrl: String,
    val name: String,
    val backdropUrl: String? = null
)

@Singleton
class SearchHistoryDataStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    companion object {
        private const val FEATURE = "search_history"
        private const val DEFAULT_MAX_RECENT_SEARCHES = 8
        private const val DEFAULT_MAX_RECENT_POSTERS = 12
    }

    private fun store(profileId: Int = profileManager.activeProfileId.value) =
        factory.get(profileId, FEATURE)

    private val gson = Gson()
    private val recentSearchesKey = stringPreferencesKey("recent_searches")
    private val recentPostersKey = stringPreferencesKey("recent_posters")

    val recentSearches: Flow<List<String>> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { prefs ->
            parseRecentSearches(prefs[recentSearchesKey])
        }
    }

    val recentPosters: Flow<List<RecentPosterEntry>> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { prefs ->
            parseRecentPosters(prefs[recentPostersKey])
        }
    }

    suspend fun saveRecentSearch(query: String, maxItems: Int = DEFAULT_MAX_RECENT_SEARCHES) {
        val normalized = query.trim()
        if (normalized.isEmpty()) return

        val current = recentSearches.first()
        val updated = buildList {
            add(normalized)
            addAll(
                current.filterNot { existing ->
                    existing.equals(normalized, ignoreCase = true) ||
                        // Live search saves each query the user pauses on, and on a remote every
                        // prefix of a word is one of those. Collapse them into the query actually
                        // landed on instead of listing "f", "fr", "fri" alongside "frieren".
                        normalized.startsWith(existing, ignoreCase = true)
                }
            )
        }.take(maxItems.coerceAtLeast(1))

        store().edit { prefs ->
            prefs[recentSearchesKey] = gson.toJson(updated)
        }
    }

    suspend fun clearRecentSearches() {
        store().edit { prefs ->
            prefs.remove(recentSearchesKey)
        }
    }

    suspend fun removeRecentSearch(query: String) {
        val normalized = query.trim()
        if (normalized.isEmpty()) return

        store().edit { prefs ->
            val updated = parseRecentSearches(prefs[recentSearchesKey])
                .filterNot { it.equals(normalized, ignoreCase = true) }

            if (updated.isEmpty()) {
                prefs.remove(recentSearchesKey)
            } else {
                prefs[recentSearchesKey] = gson.toJson(updated)
            }
        }
    }

    suspend fun saveRecentPoster(entry: RecentPosterEntry, maxItems: Int = DEFAULT_MAX_RECENT_POSTERS) {
        if (entry.id.isBlank() || entry.posterUrl.isBlank()) return
        val current = recentPosters.first()
        val updated = buildList {
            add(entry)
            addAll(current.filterNot { it.id == entry.id && it.source == entry.source })
        }.take(maxItems.coerceAtLeast(1))

        store().edit { prefs ->
            prefs[recentPostersKey] = gson.toJson(updated)
        }
    }

    suspend fun clearRecentPosters() {
        store().edit { prefs ->
            prefs.remove(recentPostersKey)
        }
    }

    private fun parseRecentSearches(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val type = object : TypeToken<List<String>>() {}.type
            val parsed = gson.fromJson<List<String>>(raw, type).orEmpty()
            normalizeRecentSearches(parsed)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseRecentPosters(raw: String?): List<RecentPosterEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val type = object : TypeToken<List<RecentPosterEntry>>() {}.type
            val parsed = gson.fromJson<List<RecentPosterEntry>>(raw, type).orEmpty()
            val seen = linkedSetOf<String>()
            parsed.filter { it.id.isNotBlank() && it.posterUrl.isNotBlank() }
                .filter { seen.add(it.source + "|" + it.id) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun normalizeRecentSearches(items: List<String>): List<String> {
        val seen = linkedSetOf<String>()
        return items.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter { value -> seen.add(value.lowercase()) }
            .toList()
    }
}
