package com.nuvio.tv.data.repository

import android.content.Context
import android.content.SharedPreferences
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Responsiveness memory for stream sources (addons and plugin
 * scrapers), in the spirit of ClipBox's FastLoad server health:
 * sources that answered quickly are asked first, and a source that
 * came up empty three times in a row is deprioritised for six hours
 * (it is still asked every time, so it counts again the moment it
 * works). Latency is an EWMA of recent response times. Unknown
 * sources keep their installed order relative to each other.
 *
 * A source that actually played a title is remembered per title
 * (ClipBox's last-good-server memory) and asked first for that
 * title next time.
 *
 * When [initialize] has been called with a context, the memory is
 * persisted in SharedPreferences and survives app restarts — the
 * first play of a new day already knows the fast sources. Consumed
 * only by the test build's source ordering; regular builds keep the
 * installed order. Multiple profiles share the memory: source
 * names are the addons'/scrapers' own stable display names.
 */
internal object StreamSourceHealth {
    private data class Stats(
        var latencyEwmaMs: Double = UNKNOWN_LATENCY_MS,
        var consecutiveFailures: Int = 0,
        var lastFailureAtMs: Long = 0L
    )

    private val statsByName = HashMap<String, Stats>()
    private val lastGoodByTitle = HashMap<String, String>()

    @Volatile
    internal var nowMs: () -> Long = { System.currentTimeMillis() }

    private var prefs: SharedPreferences? = null
    private var initialized = false

    /**
     * Loads the persisted memory once. Safe to call on every search;
     * later calls are no-ops. Without a call the memory is in-memory
     * only (unit tests).
     */
    @Synchronized
    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        val preferences = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = preferences
        preferences.getString(KEY_STATS, null)?.let { parseStats(it) }
        preferences.getString(KEY_LAST_GOOD, null)?.let { parseLastGood(it) }
    }

    @Synchronized
    fun record(name: String, latencyMs: Long, success: Boolean) {
        if (name.isBlank()) return
        val stats = statsByName.getOrPut(name) { Stats() }
        val sample = latencyMs.coerceIn(0L, 60_000L).toDouble()
        stats.latencyEwmaMs = if (stats.latencyEwmaMs == UNKNOWN_LATENCY_MS) {
            sample
        } else {
            stats.latencyEwmaMs * 0.7 + sample * 0.3
        }
        if (success) {
            stats.consecutiveFailures = 0
            stats.lastFailureAtMs = 0L
        } else {
            val now = nowMs()
            // A failure window that already expired starts counting fresh.
            if (effectiveFailures(stats, now) == 0) {
                stats.consecutiveFailures = 0
            }
            stats.consecutiveFailures += 1
            stats.lastFailureAtMs = now
        }
        persistStatsLocked()
    }

    /** Remembers which source last actually played [titleKey] successfully. */
    @Synchronized
    fun recordPlaySuccess(titleKey: String?, name: String) {
        if (titleKey.isNullOrBlank() || name.isBlank()) return
        lastGoodByTitle[titleKey] = name
        persistLastGoodLocked()
    }

    @Synchronized
    fun lastGoodFor(titleKey: String?): String? =
        if (titleKey.isNullOrBlank()) null else lastGoodByTitle[titleKey]

    @Synchronized
    fun latencyMs(name: String): Double? =
        statsByName[name]?.latencyEwmaMs?.takeIf { it != UNKNOWN_LATENCY_MS }

    @Synchronized
    fun consecutiveFailures(name: String): Int =
        statsByName[name]?.let { effectiveFailures(it, nowMs()) } ?: 0

    fun <T> orderByHealth(
        items: List<T>,
        name: (T) -> String,
        titleKey: String? = null
    ): List<T> {
        if (items.size < 2) return items
        val lastGood = lastGoodFor(titleKey)
        return items.withIndex().sortedWith(
            compareBy<IndexedValue<T>>(
                { if (lastGood != null && name(it.value) == lastGood) 0 else 1 },
                { if (consecutiveFailures(name(it.value)) >= FAILURE_THRESHOLD) 1 else 0 },
                { latencyMs(name(it.value)) ?: UNKNOWN_LATENCY_MS },
                { it.index }
            )
        ).map { it.value }
    }

    @Synchronized
    fun resetForTesting() {
        statsByName.clear()
        lastGoodByTitle.clear()
        nowMs = { System.currentTimeMillis() }
    }

    private fun effectiveFailures(stats: Stats, now: Long): Int {
        if (stats.consecutiveFailures == 0) return 0
        val last = stats.lastFailureAtMs
        if (last > 0L && now - last > FAILURE_WINDOW_MS) return 0
        return stats.consecutiveFailures
    }

    private fun persistStatsLocked() {
        val preferences = prefs ?: return
        val serialized = statsByName.entries.joinToString("\n") { (name, stats) ->
            listOf(
                encode(name),
                stats.latencyEwmaMs.toString(),
                stats.consecutiveFailures.toString(),
                stats.lastFailureAtMs.toString()
            ).joinToString("\t")
        }
        preferences.edit().putString(KEY_STATS, serialized).apply()
    }

    private fun persistLastGoodLocked() {
        val preferences = prefs ?: return
        val serialized = lastGoodByTitle.entries.joinToString("\n") { (title, source) ->
            encode(title) + "\t" + encode(source)
        }
        preferences.edit().putString(KEY_LAST_GOOD, serialized).apply()
    }

    private fun parseStats(serialized: String) {
        serialized.lines().forEach { line ->
            val parts = line.split("\t")
            if (parts.size != 4) return@forEach
            val name = decode(parts[0]).takeIf { it.isNotBlank() } ?: return@forEach
            statsByName[name] = Stats(
                latencyEwmaMs = parts[1].toDoubleOrNull() ?: UNKNOWN_LATENCY_MS,
                consecutiveFailures = parts[2].toIntOrNull() ?: 0,
                lastFailureAtMs = parts[3].toLongOrNull() ?: 0L
            )
        }
    }

    private fun parseLastGood(serialized: String) {
        serialized.lines().forEach { line ->
            val parts = line.split("\t")
            if (parts.size != 2) return@forEach
            val title = decode(parts[0]).takeIf { it.isNotBlank() } ?: return@forEach
            val source = decode(parts[1]).takeIf { it.isNotBlank() } ?: return@forEach
            lastGoodByTitle[title] = source
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8")

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault("")

    private const val FAILURE_THRESHOLD = 3
    private const val FAILURE_WINDOW_MS = 6 * 60 * 60 * 1_000L
    private const val UNKNOWN_LATENCY_MS = 1_500.0
    private const val PREFS_NAME = "stream_source_health"
    private const val KEY_STATS = "stats_v1"
    private const val KEY_LAST_GOOD = "last_good_by_title_v1"
}
