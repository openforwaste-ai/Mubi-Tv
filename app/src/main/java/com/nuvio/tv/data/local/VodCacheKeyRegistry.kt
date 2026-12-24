package com.nuvio.tv.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Maps continue-watching entries to the disk-cache keys written for them
 * during playback, so removing an entry can also delete its cached bytes.
 *
 * Keys are the effective cache resource keys the player writes under: the
 * custom torrent key when one exists, otherwise the stream URL. The map is
 * capped per entry and overall; queued evictions are drained by the player
 * the next time it opens the cache.
 */
object VodCacheKeyRegistry {
    private const val PREFS_NAME = "vod_cache_keys"
    private const val MAP_KEY = "content_keys_json"
    private const val PENDING_KEY = "pending_evictions_json"
    private const val MAX_KEYS_PER_CONTENT = 8
    private const val MAX_CONTENT_ENTRIES = 1000

    private val gson = Gson()
    private val lock = Any()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun loadMap(context: Context): LinkedHashMap<String, MutableList<String>> {
        val json = prefs(context).getString(MAP_KEY, null) ?: return LinkedHashMap()
        return try {
            val type = object : TypeToken<LinkedHashMap<String, MutableList<String>>>() {}.type
            gson.fromJson<LinkedHashMap<String, MutableList<String>>>(json, type) ?: LinkedHashMap()
        } catch (e: Exception) {
            LinkedHashMap()
        }
    }

    private fun loadPending(context: Context): LinkedHashSet<String> {
        val json = prefs(context).getString(PENDING_KEY, null) ?: return LinkedHashSet()
        return try {
            val type = object : TypeToken<LinkedHashSet<String>>() {}.type
            gson.fromJson<LinkedHashSet<String>>(json, type) ?: LinkedHashSet()
        } catch (e: Exception) {
            LinkedHashSet()
        }
    }

    private fun save(context: Context, map: Map<String, List<String>>, pending: Set<String>) {
        prefs(context).edit()
            .putString(MAP_KEY, gson.toJson(map))
            .putString(PENDING_KEY, gson.toJson(pending))
            .apply()
    }

    fun record(context: Context, contentKey: String, cacheKey: String) {
        if (contentKey.isBlank() || cacheKey.isBlank()) return
        synchronized(lock) {
            val map = loadMap(context)
            val keys = map.getOrPut(contentKey) { mutableListOf() }
            keys.remove(cacheKey)
            keys.add(cacheKey)
            while (keys.size > MAX_KEYS_PER_CONTENT) keys.removeAt(0)
            while (map.size > MAX_CONTENT_ENTRIES) {
                map.remove(map.keys.first())
            }
            save(context, map, loadPending(context))
        }
    }

    fun queueEvictionForContent(context: Context, contentId: String, season: Int?, episode: Int?) {
        if (season != null && episode != null) {
            val targets = setOf("${contentId}_s${season}e${episode}", contentId)
            queueEviction(context) { keys -> keys.filter { it in targets } }
        } else {
            queueEviction(context) { keys ->
                keys.filter { it == contentId || it.startsWith("${contentId}_s") }
            }
        }
    }

    fun queueEvictionForEpisodes(context: Context, contentId: String, episodes: List<Pair<Int, Int>>) {
        val targets = episodes.map { (season, episode) -> "${contentId}_s${season}e${episode}" }.toSet() + contentId
        queueEviction(context) { keys -> keys.filter { it in targets } }
    }

    private fun queueEviction(context: Context, select: (Set<String>) -> List<String>) {
        synchronized(lock) {
            val map = loadMap(context)
            val selected = select(map.keys.toSet())
            if (selected.isEmpty()) return
            val pending = loadPending(context)
            for (key in selected) {
                map.remove(key)?.let { pending.addAll(it) }
            }
            save(context, map, pending)
        }
    }

    fun drainPendingEvictions(context: Context): Set<String> {
        synchronized(lock) {
            val pending = loadPending(context)
            if (pending.isEmpty()) return emptySet()
            save(context, loadMap(context), emptySet())
            return pending
        }
    }
}
