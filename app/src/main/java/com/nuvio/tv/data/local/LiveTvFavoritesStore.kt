package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class LiveChannel(
    val id: String,
    val type: String,
    val name: String,
    val logo: String?,
    val addonBaseUrl: String
) {
    val key: String get() = "$type:$id"
}

/** Favourite channels, per profile. Synced to the account with the profile settings. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class LiveTvFavoritesStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    private val favoritesKey = stringPreferencesKey("favorites")

    val favorites: Flow<List<LiveChannel>> = profileManager.activeProfileId.flatMapLatest { profileId ->
        factory.get(profileId, FEATURE).data.map { parse(it[favoritesKey]) }
    }

    /** Adds or removes the channel; true when it is now a favourite. */
    suspend fun toggle(channel: LiveChannel): Boolean {
        var added = false
        factory.get(profileManager.activeProfileId.value, FEATURE).edit { prefs ->
            val current = parse(prefs[favoritesKey])
            added = current.none { it.key == channel.key }
            val updated = if (added) current + channel else current.filterNot { it.key == channel.key }
            prefs[favoritesKey] = JSONArray(updated.map { it.toJson() }).toString()
        }
        return added
    }

    /** Puts the favourite at [index], shifting the others along. */
    suspend fun move(key: String, index: Int) {
        factory.get(profileManager.activeProfileId.value, FEATURE).edit { prefs ->
            val list = parse(prefs[favoritesKey]).toMutableList()
            val from = list.indexOfFirst { it.key == key }
            if (from < 0) return@edit
            val channel = list.removeAt(from)
            list.add(index.coerceIn(0, list.size), channel)
            prefs[favoritesKey] = JSONArray(list.map { it.toJson() }).toString()
        }
    }

    private fun LiveChannel.toJson() = JSONObject()
        .put("id", id)
        .put("type", type)
        .put("name", name)
        .put("logo", logo.orEmpty())
        .put("addon", addonBaseUrl)

    private fun parse(json: String?): List<LiveChannel> = runCatching {
        val array = JSONArray(json ?: return emptyList())
        List(array.length()) { index ->
            val item = array.getJSONObject(index)
            LiveChannel(
                id = item.getString("id"),
                type = item.getString("type"),
                name = item.getString("name"),
                logo = item.optString("logo").ifBlank { null },
                addonBaseUrl = item.optString("addon")
            )
        }
    }.getOrDefault(emptyList())

    companion object {
        const val FEATURE = "live_tv"
    }
}
