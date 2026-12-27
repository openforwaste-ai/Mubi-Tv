package com.nuvio.tv.data.repository

/**
 * In-memory responsiveness memory for stream sources (addons), in the
 * spirit of ClipBox's FastLoad server health: sources that answered
 * quickly are asked first, and a source that came up empty three
 * times in a row is deprioritised (it is still asked every time, so
 * it counts again the moment it works). Latency is an EWMA of
 * recent response times. Unknown sources keep their installed order
 * relative to each other.
 *
 * Process-local only: consumed by the test build's source ordering in
 * [StreamRepositoryImpl]; regular builds keep the installed order.
 */
internal object StreamSourceHealth {
    private data class Stats(
        var latencyEwmaMs: Double = UNKNOWN_LATENCY_MS,
        var consecutiveFailures: Int = 0
    )

    private val statsByName = HashMap<String, Stats>()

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
        stats.consecutiveFailures = if (success) 0 else stats.consecutiveFailures + 1
    }

    @Synchronized
    fun latencyMs(name: String): Double? =
        statsByName[name]?.latencyEwmaMs?.takeIf { it != UNKNOWN_LATENCY_MS }

    @Synchronized
    fun consecutiveFailures(name: String): Int =
        statsByName[name]?.consecutiveFailures ?: 0

    fun <T> orderByHealth(items: List<T>, name: (T) -> String): List<T> {
        if (items.size < 2) return items
        return items.withIndex().sortedWith(
            compareBy<IndexedValue<T>>(
                { if (consecutiveFailures(name(it.value)) >= FAILURE_THRESHOLD) 1 else 0 },
                { latencyMs(name(it.value)) ?: UNKNOWN_LATENCY_MS },
                { it.index }
            )
        ).map { it.value }
    }

    @Synchronized
    fun resetForTesting() {
        statsByName.clear()
    }

    private const val FAILURE_THRESHOLD = 3
    private const val UNKNOWN_LATENCY_MS = 1_500.0
}
