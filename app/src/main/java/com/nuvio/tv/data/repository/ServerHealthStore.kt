package com.nuvio.tv.data.repository

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.File

/**
 * Continuous per-server health memory (ClipBox-style verified lists):
 * every real play records an outcome per underlying server, and a
 * background check runs at most every [VERIFY_INTERVAL_MS] (4 hours)
 * probing the most-used servers — direct links get a small range
 * request, torrents are verified by their metadata still being
 * warmed. Fast, recently verified servers are boosted in the server
 * lists; servers with [DEAD_STREAK] consecutive failures are treated
 * as dead and removed from the curated lists (unless that would
 * empty the pool). Everything stays on-device in SharedPreferences.
 *
 * A "server" is one underlying source, however many add-ons mirror
 * it: a torrent is keyed by infohash+file, a direct link by
 * add-on+host (full URLs carry expiring tokens, hosts do not).
 */
internal object ServerHealthStore {

    internal const val VERIFY_INTERVAL_MS = 4L * 60L * 60L * 1000L
    private const val MAX_PROBES_PER_RUN = 40
    private const val MAX_PARALLEL_PROBES = 4
    private const val PROBE_TIMEOUT_MS = 6_000
    private const val MAX_RECORDS = 600
    private const val DEAD_STREAK = 4
    private const val PREFS_NAME = "server_health_store"
    private const val KEY_RECORDS = "records"
    private const val KEY_LAST_RUN = "last_periodic_check_at"

    private data class Record(
        val key: String,
        var addonName: String,
        var successes: Int = 0,
        var failures: Int = 0,
        var consecutiveFailures: Int = 0,
        var ewmaLatencyMs: Double = 0.0,
        var lastAttemptAtMs: Long = 0L,
        var lastSuccessAtMs: Long = 0L,
        var lastVerifiedAtMs: Long = 0L,
        var sampleUrl: String? = null,
        var infoHash: String? = null,
        var fileIdx: Int? = null
    )

    private val lock = Any()
    private val records = LinkedHashMap<String, Record>()

    /** Normalized title -> server key that last played it successfully. */
    private val titleGood = LinkedHashMap<String, String>()
    private const val KEY_TITLE_GOOD = "title_good_v1"
    private const val MAX_TITLE_GOOD = 200
    private var prefs: SharedPreferences? = null

    @Volatile
    private var initialized = false

    /** Last playback-progress tick while the user is actually playing. */
    @Volatile
    var lastPlaybackAtMs: Long = 0L

    /** True while the user is playing (progress ticks keep arriving). */
    fun isUserPlaying(): Boolean =
        lastPlaybackAtMs > 0L && System.currentTimeMillis() - lastPlaybackAtMs < 30_000L

    fun initialize(context: Context) {
        synchronized(lock) {
            if (initialized) return
            prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            loadLocked()
            initialized = true
        }
    }

    /** Identity of one underlying server behind [stream]. */
    fun serverKey(stream: Stream): String = serverKey(
        addonName = stream.addonName,
        infoHash = stream.getEffectiveInfoHash(),
        fileIdx = stream.getEffectiveFileIdx(),
        url = stream.getStreamUrl()
    )

    fun serverKey(addonName: String?, infoHash: String?, fileIdx: Int?, url: String?): String {
        infoHash?.lowercase()?.takeIf { it.isNotBlank() }?.let { hash ->
            return "h:$hash:${fileIdx ?: -1}"
        }
        if (!url.isNullOrBlank()) {
            val host = runCatching { Uri.parse(url).host }.getOrNull().orEmpty()
            return if (host.isNotBlank()) {
                "u:${addonName.orEmpty()}|$host"
            } else {
                "u:${addonName.orEmpty()}|${url.take(64)}"
            }
        }
        return "m:${addonName.orEmpty()}"
    }

    fun recordPlaySuccess(
        key: String,
        addonName: String,
        latencyMs: Long,
        url: String? = null,
        infoHash: String? = null,
        fileIdx: Int? = null,
        titleKey: String? = null
    ) {
        recordOutcome(key, addonName, success = true, latencyMs = latencyMs, url = url, infoHash = infoHash, fileIdx = fileIdx, titleKey = titleKey)
    }

    internal fun normalizeTitleKey(title: String?): String =
        title.orEmpty().lowercase().trim()

    /** True when [key] is the server that last played [title] successfully. */
    fun isTitleGood(title: String?, key: String): Boolean = synchronized(lock) {
        titleGood[normalizeTitleKey(title)] == key
    }

    private fun saveTitleGoodLocked() {
        prefs?.edit()?.putString(KEY_TITLE_GOOD, JSONObject(titleGood).toString())?.apply()
    }

    fun recordPlayFailure(
        key: String,
        addonName: String,
        url: String? = null,
        infoHash: String? = null,
        fileIdx: Int? = null
    ) {
        // Failure latency is a timeout, not a speed signal: never EWMA it.
        recordOutcome(key, addonName, success = false, latencyMs = null, url = url, infoHash = infoHash, fileIdx = fileIdx)
    }

    fun isDead(key: String): Boolean = synchronized(lock) {
        records[key]?.let { isDead(it) } ?: false
    }

    /** Probed/played OK at least once and not currently in a failure streak. */
    fun isVerifiedOk(key: String): Boolean = synchronized(lock) {
        val record = records[key] ?: return@synchronized false
        record.successes > 0 && record.consecutiveFailures == 0 && !isDead(record)
    }

    private fun isDead(record: Record): Boolean =
        record.consecutiveFailures >= DEAD_STREAK &&
            (record.lastSuccessAtMs == 0L || record.successes == 0 || record.consecutiveFailures >= DEAD_STREAK + 2)

    /**
     * Score adjustment for server ordering: dead servers sink hard,
     * a failure streak drags, a fast recently verified server lifts.
     */
    fun scoreAdjustment(key: String): Int = synchronized(lock) {
        val record = records[key] ?: return@synchronized 0
        if (isDead(record)) return@synchronized -100
        var score = -record.consecutiveFailures * 10
        if (record.successes > 0 && record.ewmaLatencyMs > 0.0) {
            score += when {
                record.ewmaLatencyMs < 1_500.0 -> 14
                record.ewmaLatencyMs < 4_000.0 -> 6
                record.ewmaLatencyMs > 12_000.0 -> -8
                else -> 0
            }
        }
        val now = System.currentTimeMillis()
        if (record.lastVerifiedAtMs > 0L && now - record.lastVerifiedAtMs < VERIFY_INTERVAL_MS && record.successes > 0) {
            score += 6
        }
        score
    }

    /** Registers unseen pool servers (no outcome) so the periodic check can probe them. */
    fun registerPool(streams: List<Stream>) {
        if (streams.isEmpty()) return
        synchronized(lock) {
            for (stream in streams) {
                val key = serverKey(stream)
                val record = records.getOrPut(key) {
                    Record(key = key, addonName = stream.addonName)
                }
                record.addonName = stream.addonName
                stream.getStreamUrl()?.let { record.sampleUrl = it }
                stream.getEffectiveInfoHash()?.let { record.infoHash = it }
                record.fileIdx = stream.getEffectiveFileIdx()
            }
            pruneLocked()
            saveLocked()
        }
    }

    /**
     * Runs the 4-hourly verification if due: probes up to
     * [MAX_PROBES_PER_RUN] most recently used servers (directs via a
     * range request, torrents via warmed-metadata membership) and
     * feeds the outcomes back into the ledger. Fire-and-forget on
     * [scope]; a no-op when the last run was under 4 hours ago.
     */
    fun maybeRunPeriodicCheck(
        context: Context,
        scope: CoroutineScope,
        warmedProvider: () -> Set<String>,
        pool: List<Stream> = emptyList()
    ) {
        initialize(context)
        if (pool.isNotEmpty()) registerPool(pool)
        val now = System.currentTimeMillis()
        val lastRun = synchronized(lock) { prefs?.getLong(KEY_LAST_RUN, 0L) ?: 0L }
        if (now - lastRun < VERIFY_INTERVAL_MS) return
        synchronized(lock) {
            prefs?.edit()?.putLong(KEY_LAST_RUN, now)?.apply()
        }
        scope.launch(Dispatchers.IO) {
            runPeriodicCheck(warmedProvider)
            runCatching { exportMaster(context.applicationContext) }
        }
    }

    private suspend fun runPeriodicCheck(warmedProvider: () -> Set<String>) {
        val warmed = runCatching { warmedProvider() }.getOrDefault(emptySet())
        val candidates = synchronized(lock) {
            records.values.map { it.copy() }
        }.sortedByDescending { it.lastAttemptAtMs }.take(MAX_PROBES_PER_RUN)
        if (candidates.isEmpty()) return
        coroutineScope {
            candidates.chunked(MAX_PARALLEL_PROBES).forEach { chunk ->
                chunk.map { record -> async { probe(record, warmed) } }.awaitAll()
            }
        }
    }

    /**
     * Instant per-title verification burst, fired right after a
     * title's streams load: probes the top directs (range ping, 6 at
     * a time) plus warmed-torrent confirmations within seconds, so
     * FastLoad ordering is learned now instead of at the next
     * 4-hourly check. Fire-and-forget and bounded to [maxProbes].
     */
    fun probePoolBurst(
        scope: CoroutineScope,
        warmedProvider: () -> Set<String>,
        streams: List<Stream>,
        maxProbes: Int = 12
    ) {
        if (streams.isEmpty()) return
        registerPool(streams)
        scope.launch(Dispatchers.IO) {
            val warmed = runCatching { warmedProvider() }.getOrDefault(emptySet())
            val directs = streams.filter {
                !it.isTorrent() && !it.isUsenet() && !it.getStreamUrl().isNullOrBlank()
            }
            val targets = (directs + streams.filter { it.isTorrent() })
                .distinctBy { serverKey(it) }
                .take(maxProbes)
            coroutineScope {
                targets.chunked(6).forEach { chunk ->
                    chunk.map { stream -> async { probeStream(stream, warmed) } }.awaitAll()
                }
            }
        }
    }

    /** Probes one stream (catalog crawler); registers it first. */
    fun probeStream(stream: Stream, warmedHashes: Set<String>) {
        registerPool(listOf(stream))
        val snapshot = synchronized(lock) { records[serverKey(stream)]?.copy() } ?: return
        probe(snapshot, warmedHashes)
    }

    private fun probe(record: Record, warmedHashes: Set<String>) {
        val hash = record.infoHash
        if (!hash.isNullOrBlank()) {
            // Torrent: metadata still warmed means the swarm answered
            // recently enough to fetch it; presence is the proof. A
            // cold torrent is neutral, never penalized for being
            // unwarmed. No latency is recorded for metadata checks.
            if (hash.lowercase() in warmedHashes) {
                recordOutcome(record.key, record.addonName, success = true, latencyMs = null)
            }
            return
        }
        val url = record.sampleUrl
        if (!url.isNullOrBlank() && (url.startsWith("http://") || url.startsWith("https://"))) {
            val startedAt = System.currentTimeMillis()
            val ok = runCatching { probeHttp(url) }.getOrDefault(false)
            recordOutcome(
                record.key,
                record.addonName,
                success = ok,
                latencyMs = System.currentTimeMillis() - startedAt
            )
        }
        // Usenet/server-target sources are engine-verified at play
        // time only; probes leave them neutral.
    }

    private fun probeHttp(url: String): Boolean {
        val connection = (URL(url).openConnection() as? HttpURLConnection) ?: return false
        return try {
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = true
            connection.connectTimeout = PROBE_TIMEOUT_MS
            connection.readTimeout = PROBE_TIMEOUT_MS
            connection.setRequestProperty("Range", "bytes=0-0")
            connection.setRequestProperty("User-Agent", "Nuvio/1.0")
            connection.responseCode in 200..299
        } finally {
            connection.disconnect()
        }
    }

    private fun recordOutcome(
        key: String,
        addonName: String,
        success: Boolean,
        latencyMs: Long?,
        url: String? = null,
        infoHash: String? = null,
        fileIdx: Int? = null,
        titleKey: String? = null
    ) {
        synchronized(lock) {
            val record = records.getOrPut(key) { Record(key = key, addonName = addonName) }
            record.addonName = addonName
            if (!url.isNullOrBlank()) record.sampleUrl = url
            if (!infoHash.isNullOrBlank()) record.infoHash = infoHash
            if (fileIdx != null) record.fileIdx = fileIdx
            val now = System.currentTimeMillis()
            record.lastAttemptAtMs = now
            record.lastVerifiedAtMs = now
            if (success) {
                record.successes++
                record.consecutiveFailures = 0
                record.lastSuccessAtMs = now
                if (!titleKey.isNullOrBlank()) {
                    titleGood[normalizeTitleKey(titleKey)] = key
                    while (titleGood.size > MAX_TITLE_GOOD) {
                        titleGood.remove(titleGood.keys.first())
                    }
                    saveTitleGoodLocked()
                }
                if (latencyMs != null && latencyMs > 0L) {
                    val clamped = latencyMs.coerceIn(0L, 120_000L).toDouble()
                    record.ewmaLatencyMs = if (record.ewmaLatencyMs <= 0.0) {
                        clamped
                    } else {
                        record.ewmaLatencyMs * 0.7 + clamped * 0.3
                    }
                }
            } else {
                record.failures++
                record.consecutiveFailures++
            }
            pruneLocked()
            saveLocked()
        }
    }

    private fun pruneLocked() {
        if (records.size <= MAX_RECORDS) return
        val deadFirst = records.values
            .filter { isDead(it) }
            .sortedBy { it.lastAttemptAtMs }
        val oldestRest = records.values
            .filterNot { isDead(it) }
            .sortedBy { it.lastAttemptAtMs }
        for (record in (deadFirst + oldestRest)) {
            if (records.size <= MAX_RECORDS) break
            records.remove(record.key)
        }
    }

    private fun loadLocked() {
        runCatching {
            val goodRaw = prefs?.getString(KEY_TITLE_GOOD, null)
            if (!goodRaw.isNullOrBlank()) {
                val goodJson = JSONObject(goodRaw)
                val goodKeys = goodJson.keys()
                while (goodKeys.hasNext()) {
                    val goodKey = goodKeys.next()
                    titleGood[goodKey] = goodJson.optString(goodKey)
                }
            }
        }
        val raw = prefs?.getString(KEY_RECORDS, null) ?: return
        runCatching {
            val array = JSONArray(raw)
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val key = item.optString("k").takeIf { it.isNotBlank() } ?: continue
                records[key] = Record(
                    key = key,
                    addonName = item.optString("a"),
                    successes = item.optInt("s"),
                    failures = item.optInt("f"),
                    consecutiveFailures = item.optInt("cf"),
                    ewmaLatencyMs = item.optDouble("e", 0.0),
                    lastAttemptAtMs = item.optLong("la"),
                    lastSuccessAtMs = item.optLong("ls"),
                    lastVerifiedAtMs = item.optLong("lv"),
                    sampleUrl = item.optString("url").takeIf { it.isNotBlank() },
                    infoHash = item.optString("hash").takeIf { it.isNotBlank() },
                    fileIdx = if (item.has("idx") && !item.isNull("idx")) item.optInt("idx") else null
                )
            }
        }
    }

    private fun saveLocked() {
        val array = JSONArray()
        for (record in records.values) {
            val item = JSONObject()
            item.put("k", record.key)
            item.put("a", record.addonName)
            item.put("s", record.successes)
            item.put("f", record.failures)
            item.put("cf", record.consecutiveFailures)
            item.put("e", record.ewmaLatencyMs)
            item.put("la", record.lastAttemptAtMs)
            item.put("ls", record.lastSuccessAtMs)
            item.put("lv", record.lastVerifiedAtMs)
            record.sampleUrl?.let { item.put("url", it) }
            record.infoHash?.let { item.put("hash", it) }
            record.fileIdx?.let { item.put("idx", it) }
            array.put(item)
        }
        prefs?.edit()?.putString(KEY_RECORDS, array.toString())?.apply()
    }

    // ---- Master export: survives uninstall ----
    // JSONL snapshot mirrored to Downloads/Nuvio/server-health.jsonl via
    // MediaStore (a user-visible file that remains after the app is
    // deleted) and to app-specific external Documents (survives data
    // clear). A fresh install whose private ledger is empty imports it
    // back, so learned server health is never lost with the app; the
    // same JSONL is what the final app can seed its defaults from.

    private const val MASTER_FILE_NAME = "server-health.jsonl"
    private const val KEY_LAST_EXPORT = "last_master_export_at"
    private const val MASTER_EXPORT_INTERVAL_MS = 60L * 60L * 1000L

    fun exportMaster(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        val lastExport = synchronized(lock) { prefs?.getLong(KEY_LAST_EXPORT, 0L) ?: 0L }
        if (!force && now - lastExport < MASTER_EXPORT_INTERVAL_MS) return
        val snapshot = synchronized(lock) { records.values.map { it.copy() } }
        if (snapshot.isEmpty()) return
        val content = buildString {
            val header = JSONObject()
            header.put("v", 1)
            header.put("type", "snapshot")
            header.put("exportedAt", now)
            append(header.toString()).append('\n')
            for (record in snapshot) {
                append(recordToJson(record).toString()).append('\n')
            }
        }
        runCatching { writeExternalMirror(context, content) }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                writeDownloadsMaster(context, content)
            }
        }
        synchronized(lock) { prefs?.edit()?.putLong(KEY_LAST_EXPORT, now)?.apply() }
    }

    fun importMasterIfNeeded(context: Context) {
        synchronized(lock) { if (records.isNotEmpty()) return }
        val text = runCatching { readExternalMirror(context) }.getOrNull()
            ?: runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    readDownloadsMaster(context)
                } else {
                    null
                }
            }.getOrNull()
            ?: runCatching {
                // Bundled seed shipped inside the APK (aggregated master
                // data from test devices): day-one knowledge, the same
                // way ClipBox ships precomputed server lists.
                context.assets.open("server-health-seed.jsonl")
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrNull()
            ?: return
        val imported = parseMaster(text)
        if (imported.isEmpty()) return
        synchronized(lock) {
            if (records.isNotEmpty()) return
            for (record in imported) records[record.key] = record
            pruneLocked()
            saveLocked()
        }
    }

    private fun recordToJson(record: Record): JSONObject {
        val item = JSONObject()
        item.put("k", record.key)
        item.put("a", record.addonName)
        item.put("s", record.successes)
        item.put("f", record.failures)
        item.put("cf", record.consecutiveFailures)
        item.put("e", record.ewmaLatencyMs)
        item.put("la", record.lastAttemptAtMs)
        item.put("ls", record.lastSuccessAtMs)
        item.put("lv", record.lastVerifiedAtMs)
        record.sampleUrl?.let { item.put("url", it) }
        record.infoHash?.let { item.put("hash", it) }
        record.fileIdx?.let { item.put("idx", it) }
        return item
    }

    private fun recordFromJson(item: JSONObject): Record? {
        val key = item.optString("k").takeIf { it.isNotBlank() } ?: return null
        return Record(
            key = key,
            addonName = item.optString("a"),
            successes = item.optInt("s"),
            failures = item.optInt("f"),
            consecutiveFailures = item.optInt("cf"),
            ewmaLatencyMs = item.optDouble("e", 0.0),
            lastAttemptAtMs = item.optLong("la"),
            lastSuccessAtMs = item.optLong("ls"),
            lastVerifiedAtMs = item.optLong("lv"),
            sampleUrl = item.optString("url").takeIf { it.isNotBlank() },
            infoHash = item.optString("hash").takeIf { it.isNotBlank() },
            fileIdx = if (item.has("idx") && !item.isNull("idx")) item.optInt("idx") else null
        )
    }

    private fun parseMaster(text: String): List<Record> {
        val result = mutableListOf<Record>()
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val item = runCatching { JSONObject(trimmed) }.getOrNull() ?: continue
            if (item.optString("type") == "snapshot") continue
            recordFromJson(item)?.let { result += it }
        }
        return result
    }

    private fun writeExternalMirror(context: Context, content: String) {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: return
        if (!dir.exists()) dir.mkdirs()
        File(dir, MASTER_FILE_NAME).writeText(content, Charsets.UTF_8)
    }

    private fun readExternalMirror(context: Context): String? {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: return null
        val file = File(dir, MASTER_FILE_NAME)
        return if (file.exists()) file.readText(Charsets.UTF_8) else null
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeDownloadsMaster(context: Context, content: String) {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        var uri = findDownloadsMaster(context)
        var inserted = false
        if (uri == null) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, MASTER_FILE_NAME)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Nuvio")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            uri = resolver.insert(collection, values) ?: return
            inserted = true
        }
        val target = uri ?: return
        resolver.openOutputStream(target, "wt")?.use {
            it.write(content.toByteArray(Charsets.UTF_8))
        } ?: return
        if (inserted) {
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            runCatching { resolver.update(target, done, null, null) }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun readDownloadsMaster(context: Context): String? {
        val uri = findDownloadsMaster(context) ?: return null
        return context.contentResolver.openInputStream(uri)
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun findDownloadsMaster(context: Context): Uri? {
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        context.contentResolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME}=?",
            arrayOf(MASTER_FILE_NAME),
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                return ContentUris.withAppendedId(collection, cursor.getLong(0))
            }
        }
        return null
    }
}
