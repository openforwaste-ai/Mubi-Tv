package com.nuvio.tv.data.repository

import android.content.Context
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.torrent.TorrentService
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import com.nuvio.tv.domain.repository.StreamRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gentle background catalog verifier (test builds): walks titles in
 * the requested order — homepage catalogs first, then deeper catalog
 * pages, newest release year first within each tier — and for each
 * title fetches its stream list and probes up to a few servers
 * (direct links via a tiny range request, torrents via warmed
 * metadata). Nothing is *played*: no player, no decoding, no media
 * download beyond a 0–1 byte range. The run pauses the moment the
 * user is actually playing something (see
 * [ServerHealthStore.isUserPlaying]) and resumes when playback ends;
 * the queue and done-set persist, so an app kill simply resumes on
 * the next launch. Bounded everywhere (per-title timeouts, few
 * probes, delays between titles, 7-day done freshness) so it warms
 * the server-health ledger for faster future plays instead of
 * competing with the user for network or battery.
 */
@Singleton
class CatalogHealthCrawler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val streamRepository: StreamRepository,
    private val catalogRepository: CatalogRepository,
    private val addonRepository: AddonRepository,
    private val torrentService: TorrentService
) {

    private data class QueueItem(
        val id: String,
        val type: String,
        val name: String,
        val year: Int,
        val tier: Int
    )

    private val running = AtomicBoolean(false)
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    suspend fun start() {
        if (!running.compareAndSet(false, true)) return
        try {
            runLoop()
        } finally {
            running.set(false)
        }
    }

    private suspend fun runLoop() {
        while (currentCoroutineContext().isActive) {
            if (ServerHealthStore.isUserPlaying()) {
                delay(USER_PLAY_POLL_MS)
                continue
            }
            if (processOneStep()) {
                delay(TITLE_DELAY_MS)
            } else {
                delay(EMPTY_QUEUE_DELAY_MS)
            }
        }
    }

    /**
     * Bounded background burst used by the JobScheduler runner when
     * the app process is not in the foreground: processes up to
     * [maxTitles] titles or [deadlineMs], whichever comes first, and
     * stops immediately if the user starts playing. Shares the
     * [running] guard with [start] so foreground and background runs
     * never double-run the queue.
     */
    suspend fun runBurst(maxTitles: Int = 60, deadlineMs: Long = 8L * 60L * 1000L): Int {
        if (!running.compareAndSet(false, true)) return 0
        var processed = 0
        try {
            val deadline = System.currentTimeMillis() + deadlineMs
            while (processed < maxTitles &&
                System.currentTimeMillis() < deadline &&
                currentCoroutineContext().isActive
            ) {
                if (ServerHealthStore.isUserPlaying()) break
                val item = nextItem()
                if (item == null) {
                    buildQueue()
                    if (loadQueue().isEmpty()) break
                    continue
                }
                runCatching { processItem(item) }
                processed++
                delay(TITLE_DELAY_MS)
            }
        } finally {
            running.set(false)
        }
        return processed
    }

    /** One queue step: process the next title, or rebuild the queue. */
    private suspend fun processOneStep(): Boolean {
        val item = nextItem()
        if (item == null) {
            buildQueue()
            return loadQueue().isNotEmpty()
        }
        runCatching { processItem(item) }
        return true
    }

    private suspend fun processItem(item: QueueItem) {
        markDone(item.id)
        if (ServerHealthStore.isUserPlaying()) return
        val isSeries = item.type == ContentType.SERIES.toApiString()
        val videoId = if (isSeries) "${item.id}:1:1" else item.id
        val grouped = withTimeoutOrNull(STREAM_SEARCH_TIMEOUT_MS) {
            streamRepository.getStreamsFromAllAddons(
                type = item.type,
                videoId = videoId,
                season = if (isSeries) 1 else null,
                episode = if (isSeries) 1 else null,
                contentId = item.id
            ).firstOrNull { it is NetworkResult.Success }
        } ?: return
        val flat = (grouped as? NetworkResult.Success)?.data?.flatMap { it.streams }.orEmpty()
        if (flat.isEmpty()) return
        ServerHealthStore.registerPool(flat)
        val warmed = runCatching { torrentService.warmedInfoHashesSnapshot() }
            .getOrDefault(emptySet())
        // Directs are cheap to probe; torrents only confirm via warmed
        // metadata, so prefer directs, else the first few streams.
        val targets = flat.filter { !it.isTorrent() }.take(MAX_PROBES_PER_TITLE)
            .ifEmpty { flat.take(MAX_PROBES_PER_TITLE) }
        for (stream in targets) {
            if (ServerHealthStore.isUserPlaying()) break
            ServerHealthStore.probeStream(stream, warmed)
        }
    }

    /**
     * Refills the queue from installed add-ons' movie/series catalogs:
     * first pages (the homepage rails) as tier 0, deeper pages as
     * tier 1, newest release year first inside a tier.
     */
    private suspend fun buildQueue() {
        val addons = withTimeoutOrNull(ADDONS_TIMEOUT_MS) {
            addonRepository.getInstalledAddons().firstOrNull { it.isNotEmpty() }
        }.orEmpty()
        if (addons.isEmpty()) return
        val skip = prefs.getInt(KEY_CATALOG_SKIP, 0)
        val tier = if (skip == 0) 0 else 1
        val pending = loadQueue().toMutableList()
        val known = pending.mapTo(HashSet()) { it.id }
        val collected = mutableListOf<QueueItem>()
        for (addon in addons.take(MAX_ADDONS_PER_BUILD)) {
            val catalogs = addon.catalogs.filter {
                it.type == ContentType.MOVIE || it.type == ContentType.SERIES
            }
            for (catalog in catalogs.take(MAX_CATALOGS_PER_ADDON)) {
                val row = withTimeoutOrNull(CATALOG_TIMEOUT_MS) {
                    catalogRepository.getCatalog(
                        addonBaseUrl = addon.baseUrl,
                        addonId = addon.id,
                        addonName = addon.displayName,
                        catalogId = catalog.id,
                        catalogName = catalog.name,
                        type = catalog.type.toApiString(),
                        skip = skip,
                        supportsSkip = true
                    ).firstOrNull { it is NetworkResult.Success }
                } ?: continue
                val items = (row as? NetworkResult.Success)?.data?.items.orEmpty()
                for (meta in items) {
                    if (!known.add(meta.id)) continue
                    if (isDoneRecently(meta.id)) continue
                    collected += QueueItem(
                        id = meta.id,
                        type = catalog.type.toApiString(),
                        name = meta.name,
                        year = yearOf(meta),
                        tier = tier
                    )
                }
            }
        }
        val sorted = collected.sortedWith(
            compareBy<QueueItem> { it.tier }.thenByDescending { it.year }
        )
        pending += sorted
        saveQueue(pending.take(MAX_PENDING))
        prefs.edit()
            .putInt(KEY_CATALOG_SKIP, if (skip >= MAX_CATALOG_SKIP) 0 else skip + CATALOG_PAGE)
            .apply()
    }

    private fun yearOf(meta: MetaPreview): Int {
        val text = meta.releaseInfo.orEmpty().ifBlank { meta.released.orEmpty() }
        return Regex("(\\d{4})").find(text)?.value?.toIntOrNull() ?: 0
    }

    private fun nextItem(): QueueItem? {
        val queue = loadQueue().toMutableList()
        while (queue.isNotEmpty()) {
            val item = queue.removeAt(0)
            saveQueue(queue)
            if (!isDoneRecently(item.id)) return item
        }
        return null
    }

    private fun loadQueue(): List<QueueItem> {
        val raw = prefs.getString(KEY_QUEUE, null) ?: return emptyList()
        val result = mutableListOf<QueueItem>()
        runCatching {
            val array = JSONArray(raw)
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                result += QueueItem(
                    id = id,
                    type = item.optString("t", ContentType.MOVIE.toApiString()),
                    name = item.optString("n"),
                    year = item.optInt("y"),
                    tier = item.optInt("tier")
                )
            }
        }
        return result
    }

    private fun saveQueue(queue: List<QueueItem>) {
        val array = JSONArray()
        for (item in queue) {
            val entry = JSONObject()
            entry.put("id", item.id)
            entry.put("t", item.type)
            entry.put("n", item.name)
            entry.put("y", item.year)
            entry.put("tier", item.tier)
            array.put(entry)
        }
        prefs.edit().putString(KEY_QUEUE, array.toString()).apply()
    }

    private fun isDoneRecently(id: String): Boolean {
        val at = doneMap()[id] ?: return false
        return System.currentTimeMillis() - at < DONE_FRESH_MS
    }

    private fun markDone(id: String) {
        val done = doneMap()
        done[id] = System.currentTimeMillis()
        if (done.size > MAX_DONE) {
            val excess = done.size - MAX_DONE
            done.entries.sortedBy { it.value }.take(excess).forEach { done.remove(it.key) }
        }
        prefs.edit().putString(KEY_DONE, JSONObject(done).toString()).apply()
    }

    private fun doneMap(): MutableMap<String, Long> {
        val raw = prefs.getString(KEY_DONE, null) ?: return mutableMapOf()
        val result = mutableMapOf<String, Long>()
        runCatching {
            val json = JSONObject(raw)
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                result[key] = json.optLong(key)
            }
        }
        return result
    }

    private companion object {
        const val PREFS_NAME = "catalog_health_crawler"
        const val KEY_QUEUE = "queue"
        const val KEY_DONE = "done"
        const val KEY_CATALOG_SKIP = "catalog_skip"

        const val USER_PLAY_POLL_MS = 30_000L
        const val EMPTY_QUEUE_DELAY_MS = 10L * 60L * 1000L
        const val TITLE_DELAY_MS = 1200L
        const val STREAM_SEARCH_TIMEOUT_MS = 45_000L
        const val ADDONS_TIMEOUT_MS = 20_000L
        const val CATALOG_TIMEOUT_MS = 20_000L
        const val DONE_FRESH_MS = 7L * 24L * 60L * 60L * 1000L

        const val MAX_PROBES_PER_TITLE = 5
        const val MAX_ADDONS_PER_BUILD = 4
        const val MAX_CATALOGS_PER_ADDON = 6
        const val MAX_PENDING = 1_000
        const val MAX_DONE = 5_000
        const val CATALOG_PAGE = 100
        const val MAX_CATALOG_SKIP = 1_000
    }
}
