package com.nuvio.mubi

import android.content.Context
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.metaproviders.TmdbProvider
import com.lagradost.cloudstream3.newSubtitleFile
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

// BoredFlix (https://boredflix.to) — Mubi TV DEX provider (CloudStream .cs3)
//
// BoredFlix is a TMDB-frontend site: title pages are
// /movie/{tmdbId}/{slug} and /tv/{tmdbId}/{slug} (addressed by TMDB ID).
// Playback resolves through public ID-addressed JSON backends:
//   VidBolt  https://vidbolt.xyz/api/resolve?type=movie&id={id}
//             https://vidbolt.xyz/api/resolve?type=tv&id={id}&season={s}&episode={e}
//             (+ &only={server} fallbacks: orion/callisto/vega/quantum/quasar)
//   VidLink  https://enc-dec.app/api/enc-vidlink?text={tmdbId}  -> encoded id
//             https://vidlink.pro/api/b/movie/{encId}?multiLang=1
//             https://vidlink.pro/api/b/tv/{encId}/{s}/{e}?multiLang=1
//
// STRICT MATCHING (house rule for all Mubi TV providers):
//  - Content is addressed by TMDB ID directly. NO title search is ever
//    performed, so results can never drift to a different movie/show.
//  - Before any stream is returned, the TMDB ID is verified against
//    the TMDB API (entity exists, media type matches, and for series
//    the exact season/episode exists).
//  - The BoredFlix catalogue entry for this ID is cross-checked
//    against the TMDB title.
//  - If any check fails or cannot be performed, return no links
//    (fail closed). Only the play backends' stream payloads are read —
//    trailers/promos are never touched.
//
// Kotlin port of mubitv/providers/boredflix.js — keep behaviour in sync.
private const val SITE = "https://boredflix.to"
private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36"
private const val VIDBOLT_BASE = "https://vidbolt.xyz"
private const val VIDLINK_BASE = "https://vidlink.pro"
private const val ENC_BASE = "https://enc-dec.app"
private const val TMDB_API_KEY = "e6333b32409e02a4a6eba6fb7ff866bb"
private const val BOLT_LABEL = "BoredFlix VidBolt"
private const val VIDLINK_LABEL = "BoredFlix VidLink"
private const val USE_VIDLINK = true
private val FALLBACK_SERVERS = listOf("orion", "callisto", "vega", "quantum", "quasar")

class BoredFlixProvider : TmdbProvider() {
    override var name = "BoredFlix"
    override var mainUrl = SITE
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)
    override var lang = "en"
    override val useMetaLoadResponse = true
    override val disableSeasonZero = false

    // The runner first calls load() with a JSON payload
    // {"id":<tmdbId>,"type":"movie|tv"}; TmdbProvider.load() only
    // understands themoviedb.org URLs, so translate JSON -> URL and
    // delegate. Real episode lists / TmdbLink data payloads come from
    // the superclass meta-provider implementation.
    override suspend fun load(url: String): LoadResponse? {
        val trimmed = url.trim()
        val target = if (trimmed.startsWith("{")) {
            val id = Regex("\"id\"\\s*:\\s*(\\d+)").find(trimmed)?.groupValues?.get(1)
            val type = Regex("\"type\"\\s*:\\s*\"([^\"]+)\"").find(trimmed)?.groupValues?.get(1)
            if (id != null && type != null) "https://www.themoviedb.org/$type/$id" else trimmed
        } else trimmed
        return super.load(target)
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

        // 1) Verify identity against TMDB (exists, type match, exact
        //    season/episode exists). Fail closed on any doubt.
        val identity = verifyIdentity(tmdbId, isTv, s, e) ?: return false

        // 2) Cross-check the BoredFlix catalogue for this exact
        //    TMDB ID (page title, or Reelix /api/search entry).
        val titleOk = verifySiteTitle(buildPageUrl(tmdbId, isTv, s, e, identity.first, identity.second), identity.first)
        if (!titleOk) return false

        // 3) Resolve streams for this exact TMDB ID from the play
        //    backends (no search involved).
        val seen = mutableSetOf<String>()
        var emitted = 0
        try {
            emitted += resolveVidBoltLeg(tmdbId, isTv, s, e, seen, callback)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            // Partial results from other legs (if any) are kept.
        }
        if (USE_VIDLINK) {
            try {
                emitted += resolveVidLinkLeg(tmdbId, isTv, s, e, seen, subtitleCallback, callback)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                // Keep whatever was already emitted.
            }
        }
        return emitted > 0
    }

    private fun buildPageUrl(
        tmdbId: Int,
        isTv: Boolean,
        season: Int?,
        episode: Int?,
        title: String,
        year: String
    ): String {
        return SITE + "/" + (if (isTv) "tv/" else "movie/") + tmdbId + "/" + slugify(title)
    }

    private suspend fun verifySiteTitle(pageUrl: String, tmdbTitle: String): Boolean {
        val html = try {
            val res = app.get(
                pageUrl,
                headers = mapOf(
                    "Accept" to "text/html",
                    "Referer" to "$SITE/",
                    "User-Agent" to UA
                )
            )
            if (res.code !in 200..299) return false
            res.text
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            return false
        }
        if (html.isEmpty()) return false
        val candidates = mutableListOf<String>()
        Regex("<title[^>]*>([^<]*)</title>", RegexOption.IGNORE_CASE).find(html)
            ?.let { candidates.add(it.groupValues[1]) }
        val ogTitle = Regex("property=\"og:title\"\\s+content=\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(html)
            ?: Regex("content=\"([^\"]*)\"\\s+property=\"og:title\"", RegexOption.IGNORE_CASE).find(html)
        ogTitle?.let { candidates.add(it.groupValues[1]) }
        val want = normalizeTitle(tmdbTitle)
        if (want.isEmpty()) return false
        for (candidate in candidates) {
            val got = normalizeTitle(candidate)
            if (got.isNotEmpty() && (got.contains(want) || want.contains(got))) return true
        }
        return false
    }

    private suspend fun verifyIdentity(
        tmdbId: Int,
        isTv: Boolean,
        season: Int?,
        episode: Int?
    ): Pair<String, String>? {
        try {
            val typePath = if (isTv) "tv" else "movie"
            val res = app.get(
                "https://api.themoviedb.org/3/$typePath/$tmdbId?api_key=$TMDB_API_KEY",
                headers = mapOf("Accept" to "application/json")
            )
            if (res.code !in 200..299) return null
            val j = JSONObject(res.text)
            if (j.optInt("id", 0) != tmdbId) return null
            val title = optStr(j, if (isTv) "name" else "title")
            if (title.isEmpty()) return null
            val dateStr = optStr(j, if (isTv) "first_air_date" else "release_date")
            val year = if (dateStr.length >= 4) dateStr.substring(0, 4) else ""
            if (isTv) {
                val seasonNum = season ?: return null
                val episodeNum = episode ?: return null
                val sres = app.get(
                    "https://api.themoviedb.org/3/tv/$tmdbId/season/$seasonNum?api_key=$TMDB_API_KEY",
                    headers = mapOf("Accept" to "application/json")
                )
                if (sres.code !in 200..299) return null
                val sj = JSONObject(sres.text)
                val eps = sj.optJSONArray("episodes") ?: return null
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
            return Pair(title, year)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            return null
        }
    }

    private suspend fun resolveVidBoltLeg(
        tmdbId: Int,
        isTv: Boolean,
        season: Int?,
        episode: Int?,
        seen: MutableSet<String>,
        callback: (ExtractorLink) -> Unit
    ): Int {
        var base = "$VIDBOLT_BASE/api/resolve?type=" + (if (isTv) "tv" else "movie") + "&id=$tmdbId"
        if (isTv) base += "&season=$season&episode=$episode"
        var count = parseVidBolt(fetchJson(base, VIDBOLT_BASE), seen, callback)
        if (count > 0) return count
        for (server in FALLBACK_SERVERS) {
            count = parseVidBolt(fetchJson("$base&only=$server", VIDBOLT_BASE), seen, callback)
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
        seen: MutableSet<String>,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Int {
        val encRes = try {
            app.get(
                "$ENC_BASE/api/enc-vidlink?text=$tmdbId",
                headers = mapOf("Accept" to "application/json", "User-Agent" to UA)
            )
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            return 0
        }
        if (encRes.code !in 200..299) return 0
        val encId = try {
            optStr(JSONObject(encRes.text), "result")
        } catch (ex: Exception) {
            ""
        }
        if (encId.isEmpty()) return 0
        val url = if (isTv) {
            "$VIDLINK_BASE/api/b/tv/$encId/$season/$episode?multiLang=1"
        } else {
            "$VIDLINK_BASE/api/b/movie/$encId?multiLang=1"
        }
        val json = fetchJson(url, VIDLINK_BASE) ?: return 0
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
        if (!seen.add(url)) return false
        try {
            callback(newExtractorLink(source, linkName, url, type) {
                this.quality = quality
                this.referer = referer
                this.headers = headers
            })
            return true
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            return false
        }
    }

    private suspend fun fetchJson(url: String, origin: String): JSONObject? {
        try {
            val res = app.get(
                url,
                headers = mapOf(
                    "Accept" to "application/json",
                    "Referer" to "$origin/",
                    "Origin" to origin,
                    "User-Agent" to UA
                )
            )
            if (res.code !in 200..299) return null
            return JSONObject(res.text)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            return null
        }
    }
}

@CloudstreamPlugin
class BoredFlixPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(BoredFlixProvider())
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

private fun slugify(s: String?): String {
    return normalizeTitle(s).replace(" ", "-")
}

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
