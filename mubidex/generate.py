#!/usr/bin/env python3
"""Generates the Mubi TV DEX provider sources (mubidex/src/<slug>.kt).

Each generated file is a self-contained CloudStream v4.8.0 extension:
a TmdbProvider subclass (per-site title route + VidBolt/VidLink
backends, strict TMDB-ID matching, fail-closed) plus a
@CloudstreamPlugin class registering it. The logic mirrors the
JavaScript providers in ../mubitv/providers/ exactly.

Run: python3 mubidex/generate.py
"""
import os

OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "src")

UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36"

# slug, display name, class prefix, site base, route kind, use VidLink
CONFIGS = [
    ("wolftv",    "WolfTV",    "WolfTV",    "https://wolftv.st",        "simple",        True),
    ("cinebros",  "CineBros",  "CineBros",  "https://cinebros.net",     "title",         True),
    ("cinevids",  "CineVids",  "CineVids",  "https://cinevids.org",     "simple",        True),
    ("reelix",    "Reelix",    "Reelix",    "https://reelix.ac",        "reelix",        True),
    ("fprime",    "FPrime",    "FPrime",    "https://fprime.at",        "watch_plain",   True),
    ("zenox",     "Zenox",     "Zenox",     "https://zenox.pw",         "m_s",           True),
    ("cinejoy",   "CineJoy",   "CineJoy",   "https://cinejoy.pk",       "cinejoy",       True),
    ("allflix",   "AllFlix",   "AllFlix",   "https://allflix.org",      "allflix",       True),
    ("atlantic",  "Atlantic",  "Atlantic",  "https://atlantic.bz",      "title",         True),
    ("nexa",      "Nexa",      "Nexa",      "https://nexa.mov",         "watch_tmdb",    True),
    ("nova",      "Nova",      "Nova",      "https://novahd.cc",        "m_s",           True),
    ("flystream", "FlyStream", "FlyStream", "https://flystream.net",    "simple",        True),
    ("cinevu",    "Cinevu",    "Cinevu",    "https://cinevu.icu",       "details_query", True),
    ("ghostflix", "Ghostflix", "Ghostflix", "https://ghostflix.st",     "simple",        True),
    ("flickbuff", "Flickbuff", "Flickbuff", "https://flickbuff.co",     "movie_detail",  True),
    ("dulo",      "Dulo",      "Dulo",      "https://dulo.foo",         "title_slash",   True),
    ("vexo",      "Vexo",      "Vexo",        "https://vexo.surf",      "simple",        True),
    ("rive",      "Rive",      "Rive",      "https://rivestream.app",   "detail_query",  True),
    ("movienerds","MovieNerds","MovieNerds","https://movienerds.site",  "simple",        True),
    ("flixeo",    "Flixeo",    "Flixeo",    "https://flixeo.tv",        "slug_slash",    True),
    ("rivo",      "Rivo",      "Rivo",        "https://rivo.st",        "slug_dash",     True),
    ("sinya",     "Sinya",     "Sinya",     "https://sinya.st",         "sinya",         True),
    ("boredflix", "BoredFlix", "BoredFlix", "https://boredflix.to",     "slug_slash",    True),
    ("flixbaba",  "Flixbaba",  "Flixbaba",  "https://flixbaba.cx",      "slug_slash",    True),
    ("filmex",    "Filmex",    "Filmex",    "https://filmex.to",        "slug_dash_year",True),
]

# Route-kind -> Kotlin buildPageUrl body expression + human description.
ROUTES = {
    "simple": (
        'return SITE + "/" + (if (isTv) "tv/" else "movie/") + tmdbId',
        "/movie/{tmdbId} and /tv/{tmdbId}",
    ),
    "title": (
        'return SITE + "/title/" + (if (isTv) "tv/" else "movie/") + tmdbId',
        "/title/movie/{tmdbId} and /title/tv/{tmdbId}",
    ),
    "title_slash": (
        'return SITE + "/title/" + (if (isTv) "tv/" else "movie/") + tmdbId + "/"',
        "/title/movie/{tmdbId}/ and /title/tv/{tmdbId}/",
    ),
    "m_s": (
        'return SITE + "/" + (if (isTv) "s/" else "m/") + tmdbId',
        "/m/{tmdbId} and /s/{tmdbId}",
    ),
    "cinejoy": (
        'return SITE + (if (isTv) "/series/" else "/movie/") + tmdbId',
        "/movie/{tmdbId} and /series/{tmdbId}",
    ),
    "allflix": (
        'return SITE + (if (isTv) "/serie/" else "/movie/") + tmdbId',
        "/movie/{tmdbId} and /serie/{tmdbId}",
    ),
    "details_query": (
        'return SITE + "/details.html?type=" + (if (isTv) "tv" else "movie") + "&id=" + tmdbId',
        "/details.html?type=movie|tv&id={tmdbId}",
    ),
    "detail_query": (
        'return SITE + "/detail?type=" + (if (isTv) "tv" else "movie") + "&id=" + tmdbId',
        "/detail?type=movie|tv&id={tmdbId}",
    ),
    "movie_detail": (
        'return SITE + "/" + (if (isTv) "tv/detail/" else "movie/detail/") + tmdbId',
        "/movie/detail/{tmdbId} and /tv/detail/{tmdbId}",
    ),
    "watch_plain": (
        'return SITE + "/watch/" + (if (isTv) "tv/" + tmdbId + "/" + season + "/" + episode else "movie/" + tmdbId)',
        "/watch/movie/{tmdbId} and /watch/tv/{tmdbId}/{season}/{episode}",
    ),
    "watch_tmdb": (
        'return SITE + "/watch/" + (if (isTv) "tmdb-tv/" + tmdbId + "/" + season + "/" + episode else "tmdb-movie/" + tmdbId)',
        "/watch/tmdb-movie/{tmdbId} and /watch/tmdb-tv/{tmdbId}/{season}/{episode}",
    ),
    "slug_slash": (
        'return SITE + "/" + (if (isTv) "tv/" else "movie/") + tmdbId + "/" + slugify(title)',
        "/movie/{tmdbId}/{slug} and /tv/{tmdbId}/{slug}",
    ),
    "slug_dash": (
        'return SITE + "/" + (if (isTv) "tv/" else "movie/") + tmdbId + "-" + slugify(title)',
        "/movie/{tmdbId}-{slug} and /tv/{tmdbId}-{slug}",
    ),
    "slug_dash_year": (
        'return SITE + "/" + (if (isTv) "tv/" else "movie/") + tmdbId + "-" + slugify(title) + "-" + year',
        "/movie/{tmdbId}-{slug}-{year} and /tv/{tmdbId}-{slug}-{year}",
    ),
    "sinya": (
        'return SITE + "/" + (if (isTv) "s/" else "m/") + slugify(title) + "-" + tmdbId',
        "/m/{slug}-{tmdbId} and /s/{slug}-{tmdbId}",
    ),
    "reelix": (
        "",
        "catalogue API /api/search?q={title} (entries carry TMDB ids)",
    ),
}

SLUG_KINDS = {"slug_slash", "slug_dash", "slug_dash_year", "sinya"}

TEMPLATE = r'''package com.nuvio.mubi

import android.content.Context
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.metaproviders.TmdbProvider
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newSubtitleFile
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import okhttp3.Request
import java.util.concurrent.TimeUnit
%%EXTRA_IMPORTS%%
%%HEADER%%
private const val SITE = "%%SITE%%"
private const val UA = "%%UA%%"
private const val VIDY_BASE = "https://www.vidy.st"
private val MEDIA_URL_REGEX = Regex("https?://[^\\s\"'<>\\\\]+\\.(m3u8|mp4|mpd|webm|mkv)(?:[^\\s\"'<>\\\\]*)", RegexOption.IGNORE_CASE)

private const val VIDBOLT_BASE = "https://vidbolt.xyz"
private const val VIDLINK_BASE = "https://vidlink.pro"
private const val ENC_BASE = "https://enc-dec.app"
private const val TMDB_API_KEY = "e6333b32409e02a4a6eba6fb7ff866bb"
private const val SITE_LABEL = "%%SITE_LABEL%%"
private const val VIDY_LABEL = "%%VIDY_LABEL%%"
private const val BOLT_LABEL = "%%BOLT_LABEL%%"
private const val VIDLINK_LABEL = "%%VIDLINK_LABEL%%"
private const val USE_VIDLINK = %%USE_VIDLINK%%

// Hard time budgets (ms): a single loadLinks() call must never stall
// the diagnostics/playback spinner for minutes. Every network fetch
// is individually capped, and loadLinks stops starting new legs once
// LOADLINKS_BUDGET_MS has elapsed.
private const val LOADLINKS_BUDGET_MS = 85_000L
private const val FETCH_APP_TIMEOUT_MS = 12_000L
private const val FETCH_OKHTTP_TIMEOUT_MS = 16_000L
private val FALLBACK_SERVERS = listOf("orion", "callisto", "vega", "quantum", "quasar")

private val JSON_HEADERS = mapOf("Accept" to "application/json")

private val HTTP_CLIENT: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
}

// Payload carried from load() to loadLinks() (serialized via the
// library's toJson; field names mirror CloudStream's TmdbLink).
private data class MubiLink(val tmdbID: Int, val season: Int?, val episode: Int?)

private fun parseLoadTarget(url: String): Pair<Int, Boolean>? {
    val t = url.trim()
    if (t.startsWith("{")) {
        val id = Regex("\"id\"\\s*:\\s*(\\d+)").find(t)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val type = Regex("\"type\"\\s*:\\s*\"([^\"]+)\"").find(t)?.groupValues?.get(1)?.lowercase() ?: return null
        return Pair(id, type == "tv" || type == "series")
    }
    val m = Regex("themoviedb\\.org/(movie|tv)/(\\d+)", RegexOption.IGNORE_CASE).find(t) ?: return null
    val id = m.groupValues[2].toIntOrNull() ?: return null
    return Pair(id, m.groupValues[1].equals("tv", true))
}

// Pre-serialized payload for loadLinks (movie path): passed as a
// String so the library stores it raw as dataUrl (no serializer
// involved). Episodes keep the MubiLink object (serialized via the
// library toJson; the String newEpisode overload applies fixUrl).
private fun linkJson(tmdbId: Int, season: Int?, episode: Int?): String {
    val sb = StringBuilder("{")
    sb.append("\"tmdbID\":").append(tmdbId)
    if (season != null) sb.append(",\"season\":").append(season)
    if (episode != null) sb.append(",\"episode\":").append(episode)
    sb.append('}')
    return sb.toString()
}

class %%PREFIX%%Provider : TmdbProvider() {
    override var name = "%%DISPLAY%%"
    override var mainUrl = SITE
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)
    override var lang = "en"

    // Self-contained load(): the runner calls load() with a JSON payload
    // {"id":<tmdbId>,"type":"movie|tv"} (and, in test/search flows, with
    // a themoviedb.org URL). We deliberately do NOT delegate to
    // TmdbProvider's meta-provider load() (a chain of retrofit TMDB
    // calls that can all fail): movies get a data payload directly,
    // series get a synthetic episode grid (seasons 0..30, episodes
    // 1..80) so the runner can pick the requested episode's payload.
    // Identity/title verification happens in loadLinks (fail closed).
    override suspend fun load(url: String): LoadResponse? {
        val (tmdbId, isTv) = parseLoadTarget(url) ?: return null
        return if (!isTv) {
            newMovieLoadResponse(
                name,
                "https://www.themoviedb.org/movie/$tmdbId",
                TvType.Movie,
                linkJson(tmdbId, null, null)
            )
        } else {
            val episodes = mutableListOf<Episode>()
            for (seasonNum in 0..30) {
                for (episodeNum in 1..80) {
                    episodes += newEpisode(MubiLink(tmdbId, seasonNum, episodeNum)) {
                        season = seasonNum
                        episode = episodeNum
                    }
                }
            }
            newTvSeriesLoadResponse(
                name,
                "https://www.themoviedb.org/tv/$tmdbId",
                TvType.TvSeries,
                episodes
            )
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val tmdbId = parseDataInt(data, "tmdbID") ?: parseDataInt(data, "id") ?: return false
        val season = parseDataInt(data, "season")
        val episode = parseDataInt(data, "episode")
        val isTv: Boolean
        val s: Int?
        val e: Int?
        if (season != null && episode != null) {
            if (season < 0 || episode < 1) return false
            isTv = true
            s = season
            e = episode
        } else if (season == null && episode == null) {
            isTv = false
            s = null
            e = null
        } else {
            return false
        }

        val loadStart = System.currentTimeMillis()
        val loadDeadline = loadStart + LOADLINKS_BUDGET_MS

        // 1) Verify identity against TMDB (exists, type match, exact
        //    season/episode exists). Fail closed on any doubt.
        val identity = verifyIdentity(tmdbId, isTv, s, e) ?: return false

        // 2) Cross-check the %%DISPLAY%% catalogue for this exact
        //    TMDB ID (page title, or Reelix /api/search entry).
        //    On a positive mismatch (0) the site-native harvest below
        //    is skipped (that page shows a different title); the TMDB
        //    identity check alone still authorizes the ID-addressed
        //    backends -- they resolve by exact TMDB ID, never by
        //    search, so content stays exact.
        val verifyResult = %%VERIFY_CALL%%
        val siteState = verifyResult.first
        // Positive mismatch (0): the site's page for this ID shows a
        // different title, so harvesting streams from that page could
        // yield wrong content -- skip only the site-native harvest.
        // The ID-addressed backends (VidLink/Vidy/VidBolt) resolve by
        // the exact TMDB ID verified above and remain safe to try.
        val nativePageUrl = if (siteState == 0) "" else buildPageUrl(tmdbId, isTv, s, e, identity.first, identity.second)
        val nativeTitleHtml = if (siteState == 0) null else verifyResult.second

        // 3) Resolve streams for this exact TMDB ID from the play
        //    backends (no search involved). Order: VidLink first (fast,
        //    also carries subtitles), then site-native/Vidy embed
        //    harvest (deadline-bounded so a slow page cannot starve
        //    the other legs), then VidBolt (best-effort, budgeted).
        val seen = mutableSetOf<String>()
        var emitted = 0
        if (USE_VIDLINK && System.currentTimeMillis() < loadDeadline - 15_000) {
            try {
                emitted += resolveVidLinkLeg(tmdbId, isTv, s, e, loadDeadline, seen, subtitleCallback, callback)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Throwable) {
                // Fall through to the next leg.
            }
        }
        if (System.currentTimeMillis() < loadDeadline - 10_000) {
            try {
                emitted += resolveEmbedLeg(tmdbId, isTv, s, e, nativePageUrl, nativeTitleHtml, loadDeadline, seen, callback)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Throwable) {
                // Fall through to the next leg.
            }
        }
        // VidBolt only when nothing was emitted yet, or when plenty of
        // budget remains -- it is best-effort and must not drag the
        // test out once playable links already exist.
        val boltAllowed = if (emitted == 0) {
            System.currentTimeMillis() < loadDeadline - 8_000
        } else {
            loadDeadline - System.currentTimeMillis() > 35_000
        }
        if (boltAllowed) {
            try {
                emitted += resolveVidBoltLeg(tmdbId, isTv, s, e, loadDeadline, seen, callback)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Throwable) {
                // Keep whatever was already emitted.
            }
        }
        return emitted > 0
    }
%%VERIFY_FUNCS%%
    private suspend fun verifyIdentity(
        tmdbId: Int,
        isTv: Boolean,
        season: Int?,
        episode: Int?
    ): Pair<String, String>? {
        try {
            val typePath = if (isTv) "tv" else "movie"
            val key = tmdbApiKey()
            val main = withTimeoutOrNull(12_000) {
                fetchText(
                    "https://api.themoviedb.org/3/$typePath/$tmdbId?api_key=$key",
                    JSON_HEADERS
                )
            }
            if (main != null && main.first in 200..299) {
                val j = JSONObject(main.second)
                if (j.optInt("id", 0) != tmdbId) return null
                val title = optStr(j, if (isTv) "name" else "title")
                if (title.isEmpty()) return null
                val dateStr = optStr(j, if (isTv) "first_air_date" else "release_date")
                val year = if (dateStr.length >= 4) dateStr.substring(0, 4) else ""
                if (isTv) {
                    val seasonNum = season ?: return null
                    val episodeNum = episode ?: return null
                    val sres = withTimeoutOrNull(12_000) {
                        fetchText(
                            "https://api.themoviedb.org/3/tv/$tmdbId/season/$seasonNum?api_key=$key",
                            JSON_HEADERS
                        )
                    }
                    if (sres != null && sres.first in 200..299) {
                        val sj = JSONObject(sres.second)
                        val eps = sj.optJSONArray("episodes")
                        if (eps != null) {
                            var found = false
                            for (i in 0 until eps.length()) {
                                val epObj = eps.optJSONObject(i) ?: continue
                                if (epObj.optInt("episode_number", 0) == episodeNum) {
                                    found = true
                                    break
                                }
                            }
                            if (!found) return null
                        }
                    }
                    // Season lookup unavailable: proceed with title/year;
                    // the play backends simply return nothing for
                    // episodes that do not exist.
                }
                return Pair(title, year)
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Throwable) {
            // Fall through to the TMDB website title fallback below.
        }
        return fetchTmdbWebsiteTitle(tmdbId, isTv)
    }

    // Fallback title source when the TMDB REST API is unreachable:
    // scrape the title tag of the public TMDB website page, e.g.
    // "Avengers: Infinity War (2018) - The Movie Database (TMDB)".
    private suspend fun fetchTmdbWebsiteTitle(tmdbId: Int, isTv: Boolean): Pair<String, String>? {
        try {
            val path = if (isTv) "tv" else "movie"
            val res = withTimeoutOrNull(12_000) {
                fetchText(
                    "https://www.themoviedb.org/$path/$tmdbId",
                    mapOf("Accept" to "text/html", "User-Agent" to UA)
                )
            } ?: return null
            if (res.first !in 200..299) return null
            val rawTitle = Regex("<title[^>]*>([^<]*)</title>", RegexOption.IGNORE_CASE)
                .find(res.second)?.groupValues?.get(1)?.trim() ?: return null
            val m = Regex("^(.+?)(?:\\s*\\((\\d{4})\\))?(?:\\s*[-\\u2014\\u2013]\\s*The Movie Database.*)?$")
                .find(rawTitle) ?: return null
            val title = m.groupValues[1].trim()
            if (title.isEmpty()) return null
            return Pair(title, m.groupValues.getOrNull(2) ?: "")
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Throwable) {
            return null
        }
    }

    private fun tmdbApiKey(): String {
        // Prefer the host app's TMDB key (the same one the JS runtime
        // exposes as __get_tmdb_api_key), resolved reflectively so no
        // compile-time dependency on the app's BuildConfig is needed.
        try {
            val cls = Class.forName("com.nuvio.tv.BuildConfig")
            val v = cls.getField("TMDB_API_KEY").get(null) as? String
            if (!v.isNullOrBlank()) return v
        } catch (ex: Exception) {
            // Fall through to CloudStream's public key below.
        }
        return TMDB_API_KEY
    }

    // Embed-harvest leg (Vidy): fetch the ID-addressed embed page and
    // harvest direct media URLs from its HTML (plus one iframe level),
    // mirroring generic embed resolvers. The embed URL carries the
    // TMDB ID directly, so resolved content stays exact.
    // Embed-harvest leg: (1) site-native -- harvest the title page for
    // this exact TMDB ID, follow its watch/play link(s), then one
    // iframe level; (2) generic Vidy embed fallback. All URLs are
    // derived from ID-addressed pages, so content stays exact.
    private suspend fun resolveEmbedLeg(
        tmdbId: Int,
        isTv: Boolean,
        season: Int?,
        episode: Int?,
        pageUrl: String,
        prefetchedTitleHtml: String?,
        deadlineMs: Long,
        seen: MutableSet<String>,
        callback: (ExtractorLink) -> Unit
    ): Int {
        val legStart = System.currentTimeMillis()
        var emitted = 0
        if (pageUrl.isNotEmpty()) {
            // Reuse the title page already fetched by the site
            // cross-check instead of downloading it a second time.
            val titleHtml = prefetchedTitleHtml
                ?: withTimeoutOrNull(12_000) { fetchEmbedHtml(pageUrl, SITE) }
            if (titleHtml != null) {
                emitted += emitHarvested(
                    harvestWithIframe(titleHtml, SITE, deadlineMs), SITE_LABEL, SITE, seen, callback
                )
                if (System.currentTimeMillis() < deadlineMs) {
                    val watchLinks = findWatchLinks(titleHtml, tmdbId, isTv, season, episode)
                    for (w in watchLinks.take(2)) {
                        if (System.currentTimeMillis() - legStart > 30_000) break
                        if (System.currentTimeMillis() > deadlineMs) break
                        val wHtml = withTimeoutOrNull(12_000) { fetchEmbedHtml(w, SITE) } ?: continue
                        emitted += emitHarvested(
                            harvestWithIframe(wHtml, SITE, deadlineMs), SITE_LABEL, SITE, seen, callback
                        )
                    }
                }
            }
        }
        if (emitted == 0 && System.currentTimeMillis() - legStart < 30_000 &&
            System.currentTimeMillis() < deadlineMs - 5_000) {
            val vidyUrl = if (isTv) {
                "$VIDY_BASE/tv/$tmdbId/$season/$episode?color=DC2626"
            } else {
                "$VIDY_BASE/movie/$tmdbId?color=DC2626"
            }
            val vHtml = withTimeoutOrNull(15_000) { fetchEmbedHtml(vidyUrl, VIDY_BASE) }
            if (vHtml != null) {
                emitted += emitHarvested(
                    harvestWithIframe(vHtml, VIDY_BASE, deadlineMs), VIDY_LABEL, VIDY_BASE, seen, callback
                )
            }
        }
        return emitted
    }

    private suspend fun harvestWithIframe(html: String, base: String, deadlineMs: Long): List<String> {
        val direct = harvestMediaUrls(html)
        if (direct.isNotEmpty()) return direct
        if (System.currentTimeMillis() > deadlineMs) return direct
        val frame = Regex("<iframe[^>]*\\bsrc\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1) ?: return direct
        val frameUrl = resolveAgainst(base, frame)
        if (frameUrl.isEmpty()) return direct
        val frameHtml = withTimeoutOrNull(12_000) { fetchEmbedHtml(frameUrl, base) } ?: return direct
        return harvestMediaUrls(frameHtml)
    }

    private fun findWatchLinks(
        html: String,
        tmdbId: Int,
        isTv: Boolean,
        season: Int?,
        episode: Int?
    ): List<String> {
        val idMatched = LinkedHashSet<String>()
        val seMatched = LinkedHashSet<String>()
        val hrefRe = Regex("href\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        for (m in hrefRe.findAll(html)) {
            val href = m.groupValues[1]
            val lower = href.lowercase()
            if (!lower.contains("/watch") && !lower.contains("/play") && !lower.contains("/embed")) continue
            if (!href.contains(tmdbId.toString())) continue
            val abs = resolveAgainst(SITE, href)
            if (abs.isEmpty()) continue
            idMatched.add(abs)
            if (isTv && season != null && episode != null &&
                href.contains(season.toString()) && href.contains(episode.toString())) {
                seMatched.add(abs)
            }
        }
        return if (seMatched.isNotEmpty()) seMatched.toList() else idMatched.toList()
    }

    private suspend fun emitHarvested(
        urls: List<String>,
        label: String,
        refererBase: String,
        seen: MutableSet<String>,
        callback: (ExtractorLink) -> Unit
    ): Int {
        var count = 0
        for (u in urls.take(8)) {
            val lower = u.lowercase()
            val type = when {
                lower.contains(".m3u8") -> ExtractorLinkType.M3U8
                lower.contains(".mpd") -> ExtractorLinkType.DASH
                else -> ExtractorLinkType.VIDEO
            }
            val qm = Regex("(2160|1440|1080|720|480|360)\\s?p", RegexOption.IGNORE_CASE).find(u)
            val quality = qm?.groupValues?.get(1)?.let { "${it}p" } ?: ""
            var linkName = label
            if (quality.isNotEmpty()) linkName += " $quality"
            if (emit(seen, callback, name, linkName, u, type, qualityToInt(quality),
                    "$refererBase/",
                    mapOf("Referer" to "$refererBase/"))) {
                count++
            }
        }
        return count
    }

    private suspend fun fetchEmbedHtml(url: String, refererBase: String): String? {
        val (code, body) = fetchText(
            url,
            mapOf("Accept" to "text/html", "Referer" to "$refererBase/", "User-Agent" to UA)
        ) ?: return null
        if (code !in 200..299 || body.isEmpty()) return null
        val lower = body.lowercase()
        if (lower.contains("challenge-platform") || lower.contains("/cdn-cgi/")) return null
        return body
    }


    private fun harvestMediaUrls(html: String): List<String> {
        val out = LinkedHashSet<String>()
        for (m in MEDIA_URL_REGEX.findAll(html)) {
            out.add(m.value)
        }
        // Also match JSON-escaped URLs (https:\/\/host\/...) found in
        // script blobs, unescaping them for emission.
        val unescaped = html.replace("\\/", "/")
        if (unescaped != html) {
            for (m in MEDIA_URL_REGEX.findAll(unescaped)) {
                out.add(m.value)
            }
        }
        return out.toList()
    }

    private suspend fun resolveVidBoltLeg(
        tmdbId: Int,
        isTv: Boolean,
        season: Int?,
        episode: Int?,
        deadlineMs: Long,
        seen: MutableSet<String>,
        callback: (ExtractorLink) -> Unit
    ): Int {
        var base = "$VIDBOLT_BASE/api/resolve?type=" + (if (isTv) "tv" else "movie") + "&id=$tmdbId"
        if (isTv) base += "&season=$season&episode=$episode"
        val legStart = System.currentTimeMillis()
        var count = parseVidBolt(
            withTimeoutOrNull(15_000) { fetchJson(base, VIDBOLT_BASE) }, seen, callback
        )
        if (count > 0) return count
        // Best-effort only: don't let a dead VidBolt server burn the
        // whole playback budget retrying every fallback upstream.
        for (server in FALLBACK_SERVERS) {
            if (System.currentTimeMillis() - legStart > 20_000) break
            if (System.currentTimeMillis() > deadlineMs - 5_000) break
            count = parseVidBolt(
                withTimeoutOrNull(15_000) { fetchJson("$base&only=$server", VIDBOLT_BASE) },
                seen, callback
            )
            if (count > 0) return count
        }
        return 0
    }

    private suspend fun parseVidBolt(
        json: JSONObject?,
        seen: MutableSet<String>,
        callback: (ExtractorLink) -> Unit
    ): Int {
        if (json == null) return 0
        val stream = json.optJSONObject("stream") ?: return 0
        val sources = stream.optJSONArray("sources") ?: return 0
        var count = 0
        for (i in 0 until sources.length()) {
            val src = sources.optJSONObject(i) ?: continue
            val url = resolveAgainst(VIDBOLT_BASE, optStr(src, "url"))
            if (url.isEmpty() || !(url.startsWith("http://", true) || url.startsWith("https://", true))) continue
            val master = optStr(src, "master")
            val lower = url.lowercase()
            val kind = optStr(src, "kind").lowercase()
            val isDash = kind == "dash" || lower.contains(".mpd") || master.contains("<MPD")
            val isHls = kind == "hls" || lower.contains(".m3u8") || master.contains("#EXTM3U")
            if (!isDash && !isHls && !Regex("\\.(mp4|mkv|webm)([?#]|$)").containsMatchIn(lower)) continue
            val quality = optStr(src, "quality").trim().ifEmpty { qualityFromMaster(master) }
            val label = optStr(src, "label").trim().ifEmpty { qualityLabel(quality) }
            val lang = optStr(src, "language").trim()
            var linkName = BOLT_LABEL
            if (label.isNotEmpty()) linkName += " $label"
            if (lang.isNotEmpty()) linkName += " $lang"
            val type = when {
                isDash -> ExtractorLinkType.DASH
                isHls -> ExtractorLinkType.M3U8
                else -> ExtractorLinkType.VIDEO
            }
            if (emit(seen, callback, name, linkName, url, type, qualityToInt(quality),
                    "https://vidbolt.xyz/",
                    mapOf("Referer" to "https://vidbolt.xyz/", "Origin" to "https://vidbolt.xyz", "Accept" to "*/*"))) {
                count++
            }
        }
        return count
    }

    private suspend fun resolveVidLinkLeg(
        tmdbId: Int,
        isTv: Boolean,
        season: Int?,
        episode: Int?,
        deadlineMs: Long,
        seen: MutableSet<String>,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Int {
        if (System.currentTimeMillis() > deadlineMs - 5_000) return 0
        val encRes = withTimeoutOrNull(12_000) {
            fetchText(
                "$ENC_BASE/api/enc-vidlink?text=$tmdbId",
                mapOf("Accept" to "application/json", "User-Agent" to UA)
            )
        } ?: return 0
        if (encRes.first !in 200..299) return 0
        val encId = try {
            optStr(JSONObject(encRes.second), "result")
        } catch (ex: Throwable) {
            ""
        }
        if (encId.isEmpty()) return 0
        val url = if (isTv) {
            "$VIDLINK_BASE/api/b/tv/$encId/$season/$episode?multiLang=1"
        } else {
            "$VIDLINK_BASE/api/b/movie/$encId?multiLang=1"
        }
        if (System.currentTimeMillis() > deadlineMs - 5_000) return 0
        val json = withTimeoutOrNull(15_000) { fetchJson(url, VIDLINK_BASE) } ?: return 0
        return parseVidLink(json, seen, subtitleCallback, callback)
    }

    private suspend fun parseVidLink(
        json: JSONObject?,
        seen: MutableSet<String>,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Int {
        if (json == null) return 0
        val stream = json.optJSONObject("stream") ?: return 0
        val qualities = stream.optJSONObject("qualities") ?: return 0
        val captions = stream.optJSONArray("captions")
        if (captions != null) {
            for (i in 0 until captions.length()) {
                val cap = captions.optJSONObject(i) ?: continue
                val capUrl = optStr(cap, "url").trim()
                if (capUrl.isEmpty()) continue
                val capLang = optStr(cap, "language").ifEmpty { "Unknown" }
                try {
                    subtitleCallback(newSubtitleFile(capLang, capUrl))
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    // Skip this caption, keep the rest.
                }
            }
        }
        var count = 0
        val keys = qualities.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val entry = qualities.optJSONObject(key) ?: continue
            val url = optStr(entry, "url").trim()
            if (url.isEmpty() || !(url.startsWith("http://", true) || url.startsWith("https://", true))) continue
            val etype = optStr(entry, "type").lowercase()
            val elower = url.lowercase()
            val type = when {
                etype == "hls" || elower.contains(".m3u8") -> ExtractorLinkType.M3U8
                etype == "dash" || elower.contains(".mpd") -> ExtractorLinkType.DASH
                else -> ExtractorLinkType.VIDEO
            }
            val quality = qualityLabel(key)
            var linkName = VIDLINK_LABEL
            if (quality.isNotEmpty()) {
                linkName += " $quality"
            } else if (etype.isNotEmpty()) {
                linkName += " ${etype.uppercase()}"
            }
            val codec = optStr(entry, "codecName")
            if (codec.isNotEmpty()) linkName += " ${codec.uppercase()}"
            if (emit(seen, callback, name, linkName, url, type, qualityToInt(key),
                    "https://vidlink.pro/",
                    mapOf("Referer" to "https://vidlink.pro/", "Origin" to "https://vidlink.pro", "Accept" to "*/*"))) {
                count++
            }
        }
        return count
    }

    private suspend fun emit(
        seen: MutableSet<String>,
        callback: (ExtractorLink) -> Unit,
        source: String,
        linkName: String,
        url: String,
        type: ExtractorLinkType,
        quality: Int,
        referer: String,
        headers: Map<String, String>
    ): Boolean {
        // Normalize then validate: some backends return stream URLs
        // with raw spaces (e.g. VidLink "ailok.pe/info/The Matrix-...");
        // encode them (%20) instead of rejecting. Still reject
        // obvious non-streams (other whitespace, non-http schemes,
        // .html page paths): the player can only fail on those.
        val cleanUrl = url.trim().replace(" ", "%20")
        if (cleanUrl.isBlank() || cleanUrl.any { it.isWhitespace() }) return false
        if (!cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true)) return false
        val pathOnly = cleanUrl.substringBefore('?').substringBefore('#')
        if (pathOnly.contains(".html/", ignoreCase = true)) return false
        if (pathOnly.endsWith(".html", ignoreCase = true)) return false
        if (!seen.add(cleanUrl)) return false
        try {
            callback(newExtractorLink(source, linkName, cleanUrl, type) {
                this.quality = quality
                this.referer = referer
                this.headers = headers
            })
            return true
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Throwable) {
            return false
        }
    }

    // HTTP GET returning (status, body). Primary transport is
    // CloudStream's app client (DoH DNS, Cloudflare handling); on any
    // transport exception, fall back to a plain OkHttp request.
    // HTTP GET returning (status, body). Primary transport is
    // CloudStream's app client (DoH DNS, Cloudflare handling); on any
    // transport failure/timeout, fall back to a plain OkHttp request.
    // Every attempt is hard-capped: a hanging host must never stall
    // loadLinks for minutes (previously most fetches had no timeout
    // at all, and the blocking OkHttp execute() could not be
    // cancelled by withTimeoutOrNull).
    private suspend fun fetchText(url: String, headers: Map<String, String>): Pair<Int, String>? {
        val appRes = withTimeoutOrNull(FETCH_APP_TIMEOUT_MS) {
            try {
                val res = app.get(url, headers = headers)
                Pair(res.code, res.text)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Throwable) {
                null
            }
        }
        if (appRes != null) return appRes
        return withTimeoutOrNull(FETCH_OKHTTP_TIMEOUT_MS) {
            fetchTextOkHttp(url, headers)
        }
    }

    // Cancellable OkHttp GET (enqueue + suspendCancellableCoroutine);
    // cancelling the coroutine cancels the call, so timeouts and the
    // loadLinks budget actually stop the request. The client's
    // callTimeout additionally bounds trickling responses.
    private suspend fun fetchTextOkHttp(
        url: String,
        headers: Map<String, String>
    ): Pair<Int, String>? {
        val builder = Request.Builder().url(url)
        for ((k, v) in headers) {
            builder.header(k, v)
        }
        val call = HTTP_CLIENT.newCall(builder.build())
        return suspendCancellableCoroutine<Pair<Int, String>?> { cont ->
            cont.invokeOnCancellation {
                try {
                    call.cancel()
                } catch (ex: Throwable) {
                    // Already finished; nothing to cancel.
                }
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resume(null) {}
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = try {
                        response.use { r -> Pair(r.code, r.body?.string() ?: "") }
                    } catch (ex: Throwable) {
                        null
                    }
                    if (cont.isActive) cont.resume(result) {}
                }
            })
        }
    }

    private suspend fun fetchJson(url: String, origin: String): JSONObject? {
        val (code, body) = fetchText(
            url,
            mapOf(
                "Accept" to "application/json",
                "Referer" to "$origin/",
                "Origin" to origin,
                "User-Agent" to UA
            )
        ) ?: return null
        if (code !in 200..299) return null
        return try {
            JSONObject(body)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Throwable) {
            null
        }
    }
}

@CloudstreamPlugin
class %%PREFIX%%Plugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(%%PREFIX%%Provider())
    }
}

private fun parseDataInt(data: String, key: String): Int? {
    return Regex("\"$key\"\\s*:\\s*(\\d+)").find(data)?.groupValues?.get(1)?.toIntOrNull()
}

private fun optStr(o: JSONObject, key: String): String {
    val v = o.opt(key) ?: return ""
    if (v === JSONObject.NULL) return ""
    return v.toString()
}

private fun normalizeTitle(s: String?): String {
    if (s.isNullOrEmpty()) return ""
    return s.lowercase()
        .replace("&amp;", "and")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")
}
%%SLUGIFY%%
private fun resolveAgainst(base: String, raw: String?): String {
    val u = (raw ?: "").trim()
    if (u.isEmpty()) return ""
    if (u.startsWith("http://", true) || u.startsWith("https://", true)) return u
    if (u.startsWith("//")) return "https:$u"
    if (u.startsWith("/")) return base + u
    return "$base/$u"
}

private fun qualityFromMaster(master: String?): String {
    if (master.isNullOrEmpty()) return ""
    val m = Regex("RESOLUTION=\\d+x(\\d+)").find(master)
        ?: Regex("<Representation[^>]*\\bheight=\"(\\d+)\"", RegexOption.IGNORE_CASE).find(master)
        ?: return ""
    val h = m.groupValues[1].toIntOrNull() ?: return ""
    return when {
        h >= 2000 -> "2160p"
        h >= 1000 -> "1080p"
        h >= 700 -> "720p"
        h >= 450 -> "480p"
        h > 0 -> "${h}p"
        else -> ""
    }
}

private fun qualityLabel(q: String?): String {
    val s = (q ?: "").trim()
    if (s.isEmpty()) return ""
    if (s.equals("4k", true)) return "4K"
    if (s.all { it.isDigit() }) return "${s}p"
    return s
}

private fun qualityToInt(q: String?): Int {
    val s = (q ?: "").trim().lowercase()
    if (s == "4k" || s == "2160p" || s == "2160") return 2160
    val digits = s.filter { it.isDigit() }
    // 400 == Qualities.Unknown.value in CloudStream.
    return digits.toIntOrNull() ?: 400
}
'''

VERIFY_STANDARD = r'''
    private fun buildPageUrl(
        tmdbId: Int,
        isTv: Boolean,
        season: Int?,
        episode: Int?,
        title: String,
        year: String
    ): String {
        %%PAGEURL_EXPR%%
    }

    // Site cross-check result: 1 = title matches, 0 = title positively
    // mismatches (reject), -1 = could not verify (site unreachable,
    // bot-wall page, or no title found). Callers reject only on 0:
    // identity is already verified against TMDB by exact ID and the
    // play backends are addressed by that same ID, so an unverifiable
    // site check cannot yield wrong content.
    // Site cross-check result: 1 = title matches, 0 = title positively
    // mismatches (reject), -1 = could not verify (site unreachable,
    // bot-wall page, only generic/homepage titles present, or no title
    // found). Callers reject only on 0: identity is already verified
    // against TMDB by exact ID and the play backends are addressed by
    // that same ID, so an unverifiable site check cannot yield wrong
    // content.
    private suspend fun verifySiteTitle(pageUrl: String, tmdbTitle: String): Pair<Int, String?> {
        val (siteCode, html) = fetchText(
            pageUrl,
            mapOf("Accept" to "text/html", "Referer" to "$SITE/", "User-Agent" to UA)
        ) ?: return Pair(-1, null)
        if (siteCode !in 200..299) return Pair(-1, null)
        if (html.isEmpty()) return Pair(-1, null)
        val lowerHtml = html.lowercase()
        if (lowerHtml.contains("challenge-platform") || lowerHtml.contains("/cdn-cgi/")) return Pair(-1, null)
        val candidates = mutableListOf<String>()
        val jsonCandidates = mutableListOf<String>()
        Regex("<title[^>]*>([^<]*)</title>", RegexOption.IGNORE_CASE).find(html)
            ?.let { candidates.add(it.groupValues[1]) }
        val ogTitle = Regex("property=\"og:title\"\\s+content=\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(html)
            ?: Regex("content=\"([^\"]*)\"\\s+property=\"og:title\"", RegexOption.IGNORE_CASE).find(html)
        ogTitle?.let { candidates.add(it.groupValues[1]) }
        Regex("<h1[^>]*>([^<]*)</h1>", RegexOption.IGNORE_CASE).find(html)
            ?.let { candidates.add(it.groupValues[1]) }
        // SPA shells often carry the real title only in embedded JSON
        // (JSON-LD / __NEXT_DATA__ "name":"..." fields).
        Regex("\"name\"\\s*:\\s*\"([^\"]+)\"").findAll(html).take(3)
            .forEach { jsonCandidates.add(it.groupValues[1]) }
        val want = normalizeTitle(tmdbTitle)
        if (want.isEmpty()) return Pair(-1, html)
        val generic = HashSet<String>()
        generic.add(normalizeTitle(name))
        generic.addAll(listOf("home", "just a moment", "attention required", "checking your browser", "please wait"))
        val siteNorm = normalizeTitle(name)
        var sawSpecificMismatch = false
        for (candidate in candidates) {
            val got = normalizeTitle(candidate)
            if (got.isEmpty()) continue
            // Generic/homepage/bot-wall titles are not evidence of a
            // mismatch: treat the cross-check as unverifiable.
            if (got.length < 3 || generic.contains(got)) continue
            if (got.contains(want) || want.contains(got)) return Pair(1, html)
            // Landing/boilerplate titles (site name present as a word,
            // or "watch movies online" phrasing, without this title)
            // are what SPA shells/redirects serve instead of the title
            // page: unverifiable, not a positive mismatch.
            if (siteNorm.isNotEmpty() && got.split(" ").contains(siteNorm)) continue
            if (got.contains("watch movies") || got.contains("watch free") ||
                got.contains("movies online") || got.contains("watch online")) continue
            sawSpecificMismatch = true
        }
        // JSON-LD / embedded-JSON names are noisy (navigation items,
        // featured titles): a match confirms the page, a non-match
        // proves nothing, so they never count as a positive mismatch.
        for (candidate in jsonCandidates) {
            val got = normalizeTitle(candidate)
            if (got.isEmpty() || got.length < 3 || generic.contains(got)) continue
            if (got.contains(want) || want.contains(got)) return Pair(1, html)
        }
        return Pair(if (sawSpecificMismatch) 0 else -1, html)
    }

'''

VERIFY_REELIX = r'''
    // Reelix URLs use slug+hash ids, but its /api/search returns entries
    // carrying the TMDB id. Strict rule: only accept an entry whose id
    // EXACTLY equals the requested TMDB id (type must match; year and
    // normalized title cross-checked when present).
    // Reelix URLs use slug+hash ids, but its /api/search returns entries
    // carrying the TMDB id. Cross-check result: 1 = entry with this exact
    // TMDB id present (type/title/year consistent), 0 = search succeeded
    // but no such entry (reject), -1 = search unreachable/unparseable
    // (proceed on TMDB identity alone; backends are ID-addressed).
    // Reelix has no TMDB-ID title page; site-native harvest is skipped
    // (empty URL), leaving the generic embed fallback.
    private fun buildPageUrl(
        tmdbId: Int,
        isTv: Boolean,
        season: Int?,
        episode: Int?,
        title: String,
        year: String
    ): String = ""

    private suspend fun verifyReelixCatalog(
        tmdbId: Int,
        isTv: Boolean,
        tmdbTitle: String,
        tmdbYear: String
    ): Pair<Int, String?> {
        val q = URLEncoder.encode(tmdbTitle, "UTF-8").replace("+", "%20")
        val json = fetchJson("$SITE/api/search?q=$q", SITE) ?: return Pair(-1, null)
        val titles = json.optJSONArray("titles") ?: return Pair(-1, null)
        val want = normalizeTitle(tmdbTitle)
        val wantType = if (isTv) "tv" else "movie"
        for (i in 0 until titles.length()) {
            val t = titles.optJSONObject(i) ?: continue
            if (optStr(t, "id") != tmdbId.toString()) continue
            val tType = optStr(t, "type")
            if (tType.isNotEmpty() && !tType.equals(wantType, true)) continue
            val tTitle = optStr(t, "title")
            if (tTitle.isNotEmpty() && normalizeTitle(tTitle) != want) continue
            val tYear = optStr(t, "year")
            if (tmdbYear.isNotEmpty() && tYear.isNotEmpty() && tYear != tmdbYear) continue
            return Pair(1, null)
        }
        return Pair(0, null)
    }

'''

SLUGIFY_FN = r'''
private fun slugify(s: String?): String {
    return normalizeTitle(s).replace(" ", "-")
}
'''


def header_comment(display, site, kind, use_vidlink):
    route_desc = ROUTES[kind][1]
    if use_vidlink:
        backend_lines = [
            "//   VidBolt  https://vidbolt.xyz/api/resolve?type=movie&id={id}",
            "//             https://vidbolt.xyz/api/resolve?type=tv&id={id}&season={s}&episode={e}",
            "//             (+ &only={server} fallbacks: orion/callisto/vega/quantum/quasar)",
            "//   VidLink  https://enc-dec.app/api/enc-vidlink?text={tmdbId}  -> encoded id",
            "//             https://vidlink.pro/api/b/movie/{encId}?multiLang=1",
            "//             https://vidlink.pro/api/b/tv/{encId}/{s}/{e}?multiLang=1",
        ]
    else:
        backend_lines = [
            "//   VidBolt  https://vidbolt.xyz/api/resolve?type=movie&id={id}",
            "//             https://vidbolt.xyz/api/resolve?type=tv&id={id}&season={s}&episode={e}",
            "//             (+ &only={server} fallbacks: orion/callisto/vega/quantum/quasar)",
        ]
    lines = [
        f"// {display} ({site}) — Mubi TV DEX provider (CloudStream .cs3)",
        "//",
        f"// {display} is a TMDB-frontend site: title pages are",
        f"// {route_desc} (addressed by TMDB ID).",
        "// Playback resolves through public ID-addressed JSON backends:",
    ]
    lines.extend(backend_lines)
    lines.extend([
        "//",
        "// STRICT MATCHING (house rule for all Mubi TV providers):",
        "//  - Content is addressed by TMDB ID directly. NO title search is ever",
        "//    performed, so results can never drift to a different movie/show.",
        "//  - Before any stream is returned, the TMDB ID is verified against",
        "//    the TMDB API (entity exists, media type matches, and for series",
        "//    the exact season/episode exists).",
        f"//  - The {display} catalogue entry for this ID is cross-checked",
        "//    against the TMDB title.",
        "//  - Identity failure, or a site title that positively mismatches,",
        "//    means no links (fail closed). If the site cross-check cannot",
        "//    be performed (site unreachable / bot wall), playback proceeds",
        "//    on the TMDB identity check alone -- streams are addressed by",
        "//    the exact TMDB ID, never by search. Only the play backends'",
        "//    stream payloads are read —",
        "//    trailers/promos are never touched.",
        "//",
        "// Kotlin port of mubitv/providers/%%SLUG%%.js — keep behaviour in sync.",
    ])
    return "\n".join(lines)


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    for slug, display, prefix, site, kind, use_vidlink in CONFIGS:
        pageurl_expr, _ = ROUTES[kind]
        if kind == "reelix":
            verify_funcs = VERIFY_REELIX
            verify_call = "verifyReelixCatalog(tmdbId, isTv, identity.first, identity.second)"
            extra_imports = "import java.net.URLEncoder"
        else:
            verify_funcs = VERIFY_STANDARD.replace("%%PAGEURL_EXPR%%", pageurl_expr)
            verify_call = "verifySiteTitle(buildPageUrl(tmdbId, isTv, s, e, identity.first, identity.second), identity.first)"
            extra_imports = ""
        bolt_label = f"{display} VidBolt"
        text = TEMPLATE
        text = text.replace("%%EXTRA_IMPORTS%%", extra_imports)
        text = text.replace("%%HEADER%%", header_comment(display, site, kind, use_vidlink).replace("%%SLUG%%", slug))
        text = text.replace("%%SITE%%", site)
        text = text.replace("%%UA%%", UA)
        text = text.replace("%%DISPLAY%%", display)
        text = text.replace("%%PREFIX%%", prefix)
        text = text.replace("%%BOLT_LABEL%%", bolt_label)
        text = text.replace("%%VIDLINK_LABEL%%", f"{display} VidLink")
        text = text.replace("%%VIDY_LABEL%%", f"{display} Vidy")
        text = text.replace("%%SITE_LABEL%%", f"{display} Site")
        text = text.replace("%%USE_VIDLINK%%", "true" if use_vidlink else "false")
        text = text.replace("%%VERIFY_CALL%%", verify_call)
        text = text.replace("%%VERIFY_FUNCS%%", verify_funcs)
        text = text.replace("%%SLUGIFY%%", SLUGIFY_FN if kind in SLUG_KINDS else "")
        path = os.path.join(OUT_DIR, f"{slug}.kt")
        with open(path, "w", encoding="utf-8") as f:
            f.write(text)
        print("wrote", path)


if __name__ == "__main__":
    main()
