package com.nuvio.tv.core.diagnostics

import android.content.Context
import android.os.Build
import android.os.SystemClock
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.player.Hevc10BitGate
import com.nuvio.tv.core.player.streamSizeBytesOrNull
import com.nuvio.tv.domain.model.Stream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Test-app session recorder: captures a timestamped, human-readable
 * trace of a whole app session -- detail opens, searches, stream
 * picks (probe lock, autoplay final pick, manual clicks), fallback
 * retries with reasons, first-frame timings, torrent warming and
 * engine events, desired-audio switches and crashes -- so a session
 * can be exported as one small .txt and attached to a bug report.
 *
 * Started once from NuvioApplication (test build only). Every entry
 * point is best-effort and can never crash or meaningfully block
 * the caller: recording failures are swallowed, events are kept in
 * a bounded in-memory ring, and the export is size-capped (head +
 * tail kept) so the file stays well within chat-attachment limits.
 * An uncaught-exception handler flushes the trace to disk before
 * the process dies, so crashes are captured too.
 */
object SessionRecorder {

    private const val MAX_EVENTS = 4_000
    private const val MAX_LINE_CHARS = 500
    private const val MAX_EXPORT_CHARS = 900_000

    private val lock = Any()
    private val events = ArrayDeque<String>()

    @Volatile
    private var enabled = false

    @Volatile
    private var started = false

    @Volatile
    private var lastDetailOpenElapsedMs = 0L

    private val flushLock = Any()

    @Volatile
    private var lastFlushElapsedMs = 0L

    @Volatile
    private var lastNetworkSummary = ""

    private var startElapsedMs = 0L
    private var startWallMs = 0L
    private var reportFile: File? = null
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    fun start(context: Context) {
        try {
            synchronized(lock) {
                if (started) return
                started = true
                enabled = true
                startElapsedMs = SystemClock.elapsedRealtime()
                startWallMs = System.currentTimeMillis()
                val dir = File(context.filesDir, "session-reports").apply { mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                    .format(Date(startWallMs))
                reportFile = File(dir, "session-$stamp.txt")
            }
            previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    val trace = throwable.stackTraceToString()
                    log(
                        "crash",
                        "thread=${thread.name} ${throwable.javaClass.name}: ${throwable.message}\n$trace",
                        maxChars = 6_000
                    )
                    flushToReportFile()
                } catch (_: Throwable) {
                    // Never mask the original crash.
                }
                val previous = previousHandler
                if (previous != null) {
                    previous.uncaughtException(thread, throwable)
                } else {
                    android.os.Process.killProcess(android.os.Process.myPid())
                    kotlin.system.exitProcess(1)
                }
            }
            log(
                "session",
                "start version=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) " +
                    "sdk=${Build.VERSION.SDK_INT} device=${Build.MANUFACTURER}/${Build.MODEL} " +
                    "testBuild=${BuildConfig.IS_TEST_BUILD}"
            )
            try {
                val manager =
                    context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                manager?.registerDefaultNetworkCallback(
                    object : android.net.ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: android.net.Network) {
                            logNetworkState(context)
                        }

                        override fun onLost(network: android.net.Network) {
                            logNetworkState(context)
                        }

                        override fun onCapabilitiesChanged(
                            network: android.net.Network,
                            networkCapabilities: android.net.NetworkCapabilities
                        ) {
                            logNetworkState(context)
                        }
                    }
                )
                logNetworkState(context)
            } catch (_: Throwable) {
                // Network watching is best-effort only.
            }
            Hevc10BitGate.init(context)
        } catch (_: Throwable) {
            // Recording must never break app startup.
        }
    }

    fun log(tag: String, message: String, maxChars: Int = MAX_LINE_CHARS) {
        try {
            if (!enabled) return
            val nowElapsed = SystemClock.elapsedRealtime()
            if (tag == "detail") lastDetailOpenElapsedMs = nowElapsed
            val elapsed = nowElapsed - startElapsedMs
            val minutes = elapsed / 60_000
            val seconds = (elapsed % 60_000) / 1_000
            val millis = elapsed % 1_000
            val clean = message.replace('\r', ' ').take(maxChars)
            val line = "[%02d:%02d.%03d] [%s] %s".format(minutes, seconds, millis, tag, clean)
            synchronized(lock) {
                events.addLast(line)
                while (events.size > MAX_EVENTS) events.removeFirst()
            }
            // Periodically persist a snapshot so the trace survives
            // a process kill / native crash, not only Java crashes.
            if (nowElapsed - lastFlushElapsedMs > 20_000L) {
                lastFlushElapsedMs = nowElapsed
                Thread { flushToReportFile() }.start()
            }
        } catch (_: Throwable) {
            // Swallow: diagnostics must never crash the app.
        }
    }

    fun isEnabled(): Boolean = enabled

    /** Persist the current trace to the report file immediately. */
    fun flushNow() {
        try {
            if (enabled) flushToReportFile()
        } catch (_: Throwable) {
            // Swallow: diagnostics must never crash the app.
        }
    }

    private fun logNetworkState(context: Context) {
        try {
            val manager =
                context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            val capabilities = manager?.getNetworkCapabilities(manager.activeNetwork)
            val summary = buildString {
                append("network=")
                when {
                    capabilities == null -> append("none")
                    capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> append("wifi")
                    capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> append("cellular")
                    capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> append("ethernet")
                    else -> append("other")
                }
                append(" validated=${capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true}")
            }
            if (summary != lastNetworkSummary) {
                lastNetworkSummary = summary
                log("network", summary)
            }
        } catch (_: Throwable) {
            // Swallow: diagnostics must never break connectivity handling.
        }
    }

    /** Ms since the last detail-page open was logged (-1 unknown). */
    fun dwellSinceDetailOpenMs(): Long {
        val opened = lastDetailOpenElapsedMs
        return if (enabled && opened > 0L) {
            (SystemClock.elapsedRealtime() - opened).coerceAtLeast(0L)
        } else {
            -1L
        }
    }

    /** One-line identity of a stream for pick/retry logs. */
    fun describe(stream: Stream): String = try {
        val hash = stream.getEffectiveInfoHash()?.take(8) ?: "-"
        val sizeMb = stream.streamSizeBytesOrNull()?.let { it / (1024 * 1024) }
        "addon=${stream.addonName} hash=$hash sizeMb=${sizeMb ?: -1} " +
            "torrent=${stream.isTorrent()} name=${stream.name.orEmpty().replace('\n', ' ').take(60)}"
    } catch (_: Throwable) {
        "addon=${stream.addonName}"
    }

    fun exportText(): String {
        val snapshot = synchronized(lock) { events.toList() }
        val header = buildString {
            append("MUBI TV SESSION REPORT (test app)\n")
            append(
                "exported: ${
                    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                }\n"
            )
            append(
                "session started: ${
                    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(startWallMs))
                }\n"
            )
            append(
                "version=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) " +
                    "sdk=${Build.VERSION.SDK_INT} device=${Build.MANUFACTURER}/${Build.MODEL}\n"
            )
            append("events: ${snapshot.size}\n")
            append("----\n")
        }
        val full = header + snapshot.joinToString("\n")
        if (full.length <= MAX_EXPORT_CHARS) return full
        // Keep the head (session start, first picks) and the tail
        // (most recent events) so the file stays attachable.
        val headCount = 150
        val head = snapshot.take(headCount).joinToString("\n")
        val tailBudget = MAX_EXPORT_CHARS - header.length - head.length - 64
        val tailLines = ArrayDeque<String>()
        var tailLen = 0
        for (line in snapshot.asReversed()) {
            if (tailLen + line.length + 1 > tailBudget) break
            tailLines.addFirst(line)
            tailLen += line.length + 1
        }
        return header + head +
            "\n... [truncated ${snapshot.size - headCount - tailLines.size} events] ...\n" +
            tailLines.joinToString("\n")
    }

    private fun flushToReportFile() {
        val file = reportFile ?: return
        synchronized(flushLock) {
            file.writeText(exportText())
        }
    }

    /** Latest crash-flushed report from a previous session, if any. */
    fun lastCrashReportFile(context: Context): File? = try {
        File(context.filesDir, "session-reports")
            .listFiles { f -> f.name.startsWith("session-") && f.name.endsWith(".txt") }
            ?.maxByOrNull { it.lastModified() }
    } catch (_: Throwable) {
        null
    }
}
