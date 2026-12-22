package com.lagradost.cloudstream3.network

import android.util.Log
import android.webkit.CookieManager
import androidx.annotation.AnyThread
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.cloudstream3.app
import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import okhttp3.Headers.Companion.toHeaders
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.net.URI

private val DEFAULT_HEADERS = mapOf("user-agent" to USER_AGENT)

fun getHeaders(
    headers: Map<String, String>,
    cookie: Map<String, String>
): Headers {
    val cookieMap =
        if (cookie.isNotEmpty()) mapOf(
            "Cookie" to cookie.entries.joinToString(" ") {
                "${it.key}=${it.value};"
            }) else mapOf()
    val tempHeaders = (DEFAULT_HEADERS + headers + cookieMap)
    return tempHeaders.toHeaders()
}

/**
 * CloudflareKiller bypasses Cloudflare challenges using WebView.
 * Based on CloudStream's implementation, hardened for use as a
 * client-wide interceptor on the shared extension HTTP client:
 *
 * - Retries with solved cookies are tagged, so a retry re-entering this
 *   interceptor passes straight through instead of looping forever
 *   (upstream's proceed-via-newCall recursed when installed client-wide).
 * - The original blocked response is returned untouched when solving
 *   fails (an OkHttp interceptor may only call proceed once, and the
 *   upstream fall-through re-proceeded and threw).
 * - Hosts whose solve recently failed are negatively cached briefly so
 *   dead/geo-blocked sites don't trigger a WebView solve per request.
 */
@AnyThread
class CloudflareKiller : Interceptor {
    companion object {
        const val TAG = "CloudflareKiller"
        private val ERROR_CODES = listOf(403, 503)
        private val CLOUDFLARE_SERVERS = listOf("cloudflare-nginx", "cloudflare")
        private const val FAIL_TTL_MS = 10 * 60 * 1000L

        private val eventLog = java.util.Collections.synchronizedList(mutableListOf<String>())

        fun recordEvent(message: String) {
            synchronized(eventLog) {
                eventLog.add(message)
                while (eventLog.size > 20) eventLog.removeAt(0)
            }
        }

        fun recentEvents(): List<String> = synchronized(eventLog) { eventLog.toList() }

        fun parseCookieMap(cookie: String): Map<String, String> {
            return cookie.split(";").associate {
                val split = it.split("=")
                (split.getOrNull(0)?.trim() ?: "") to (split.getOrNull(1)?.trim() ?: "")
            }.filter { it.key.isNotBlank() && it.value.isNotBlank() }
        }
    }

    init {
        try {
            CookieManager.getInstance().removeAllCookies(null)
        } catch (_: Exception) { }
    }

    val savedCookies: MutableMap<String, Map<String, String>> = mutableMapOf()

    private val failedHosts = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Gets the headers with cookies, webview user agent included!
     * */
    fun getCookieHeaders(url: String): Headers {
        val userAgentHeaders = WebViewResolver.webViewUserAgent?.let {
            mapOf("user-agent" to it)
        } ?: emptyMap()

        return getHeaders(userAgentHeaders, savedCookies[URI(url).host] ?: emptyMap())
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()

        // Retry that already carries solved cookies: pass through.
        if (request.tag(CloudflareKiller::class.java) != null) {
            return chain.proceed(request)
        }

        val host = request.url.host
        val knownCookies = savedCookies[host] ?: savedCookies[parentDomain(host)]
        val firstRequest = if (knownCookies != null) {
            withCookies(request, knownCookies)
        } else {
            request
        }
        val response = chain.proceed(firstRequest)
        if (!isCloudflareBlock(response)) return response

        val lastFail = failedHosts[host]
        if (lastFail != null && System.currentTimeMillis() - lastFail < FAIL_TTL_MS) {
            Log.d(TAG, "Skipping cloudflare solve for $host (recently failed)")
            return response
        }

        val solved = try {
            runBlocking { solveCookies(request) }
        } catch (e: Exception) {
            Log.e(TAG, "Cloudflare solve failed for ${request.url}: ${e.message}")
            false
        }
        if (!solved) {
            failedHosts[host] = System.currentTimeMillis()
            recordEvent("cloudflare solve FAILED for $host")
            Log.w(TAG, "Failed cloudflare at: ${request.url}")
            return response
        }

        Log.d(TAG, "Succeeded bypassing cloudflare: ${request.url}")
        failedHosts.remove(host)
        response.close()
        val retry = withCookies(request, savedCookies[host].orEmpty())
            .newBuilder()
            .tag(CloudflareKiller::class.java, this)
            .build()
        var retryResponse = app.baseClient.newCall(retry).execute()
        if (isCloudflareBlock(retryResponse)) {
            // Clearance obtained but rejected (often: solved via a deep API URL
            // whose challenge page never fully rendered). Solve once more via the
            // host root and retry a single final time.
            val resolvedAgain = try {
                runBlocking { solveCookies(request) }
            } catch (_: Exception) {
                false
            }
            if (resolvedAgain) {
                retryResponse.close()
                val retry2 = withCookies(request, savedCookies[host].orEmpty())
                    .newBuilder()
                    .tag(CloudflareKiller::class.java, this)
                    .build()
                retryResponse = app.baseClient.newCall(retry2).execute()
            }
        }
        if (isCloudflareBlock(retryResponse)) {
            recordEvent("still blocked after cf_clearance for $host (HTTP ${retryResponse.code})")
        } else {
            recordEvent("cloudflare solved for $host")
        }
        return retryResponse
    }

    private fun isCloudflareBlock(response: Response): Boolean {
        if (response.code !in ERROR_CODES) return false
        if (response.header("Server") in CLOUDFLARE_SERVERS) return true
        // Some Cloudflare challenges arrive without the Server header; sniff the body.
        return try {
            val body = response.peekBody(8192).string()
            body.contains("challenge-platform") ||
                body.contains("cf_chl") ||
                body.contains("Just a moment") ||
                body.contains("challenges.cloudflare.com")
        } catch (_: Exception) {
            false
        }
    }

    private fun withCookies(request: Request, cookies: Map<String, String>): Request {
        val userAgentMap = WebViewResolver.webViewUserAgent?.let {
            mapOf("user-agent" to it)
        } ?: emptyMap()
        val requestCookies = request.header("Cookie")?.let { parseCookieMap(it) } ?: emptyMap()
        val merged = request.headers.toMap().toMutableMap()
        // Header names are case-insensitive: drop existing UA/Cookie variants so the
        // retry never emits duplicates. Cloudflare binds cf_clearance to the exact
        // User-Agent that solved the challenge; a second, differing UA header (the
        // request's original one) gets the clearance rejected with 403.
        merged.keys.removeAll {
            it.equals("user-agent", ignoreCase = true) || it.equals("cookie", ignoreCase = true)
        }
        merged.putAll(userAgentMap)
        val headers = getHeaders(merged, cookies + requestCookies)
        return request.newBuilder().headers(headers).build()
    }

    /** eTLD+1-ish parent of [host] ("a.b.co.uk" -> "b.co.uk" best-effort), or [host] itself. */
    private fun parentDomain(host: String): String {
        val labels = host.split(".").filter { it.isNotBlank() }
        if (labels.size <= 2) return host
        val lastTwo = labels.takeLast(2).joinToString(".")
        val twoLevelSuffixes = setOf("co.uk", "com.au", "co.in", "com.br", "co.jp", "com.cn")
        return if (lastTwo in twoLevelSuffixes && labels.size > 3) labels.takeLast(3).joinToString(".") else lastTwo
    }

    private fun trySolveWithSavedCookies(request: Request): Boolean {
        val manager = try {
            CookieManager.getInstance()
        } catch (_: Exception) {
            null
        } ?: return false
        val host = request.url.host
        val scheme = request.url.scheme
        // cf_clearance may be set for the exact host, the host root, or a parent
        // domain; gather from all of them so sibling subdomains can reuse it.
        val urls = listOf(
            request.url.toString(),
            "$scheme://$host/",
            "$scheme://${parentDomain(host)}/"
        )
        val merged = mutableMapOf<String, String>()
        for (url in urls) {
            manager.getCookie(url)?.let { merged.putAll(parseCookieMap(it)) }
        }
        if (!merged.containsKey("cf_clearance")) return false
        Log.d(TAG, "Found cf_clearance cookie for $host")
        savedCookies[host] = merged
        savedCookies[parentDomain(host)] = merged
        try {
            manager.flush()
        } catch (_: Exception) {
        }
        return true
    }

    private suspend fun solveCookies(request: Request): Boolean {
        if (trySolveWithSavedCookies(request)) return true
        Log.d(TAG, "Loading webview to solve cloudflare for ${request.url}")
        // Deep API/resource URLs often don't render the challenge page in a
        // WebView (e.g. .png endpoints), so fall back to the host root, where
        // the interstitial actually runs and sets cf_clearance.
        val rootUrl = "${request.url.scheme}://${request.url.host}/"
        val targets = mutableListOf(request.url.toString())
        if (rootUrl != request.url.toString()) targets.add(rootUrl)
        for ((index, target) in targets.withIndex()) {
            if (index > 0) kotlinx.coroutines.delay(800)
            try {
                WebViewResolver(
                    interceptUrl = Regex(".^"),
                    userAgent = null,
                    useOkhttp = false,
                    additionalUrls = listOf(Regex("."))
                ).resolveUsingWebView(target) {
                    trySolveWithSavedCookies(request)
                }
            } catch (e: Exception) {
                Log.e(TAG, "WebView bypass failed for $target: ${e.message}")
            }
            if (trySolveWithSavedCookies(request)) return true
        }
        return false
    }

    private fun Headers.toMap(): Map<String, String> {
        return buildMap {
            for (i in 0 until size) {
                put(name(i), value(i))
            }
        }
    }
}
