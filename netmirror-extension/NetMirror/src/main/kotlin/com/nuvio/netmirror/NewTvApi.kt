package com.nuvio.netmirror

import com.fasterxml.jackson.core.json.JsonReadFeature
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.nicehttp.Requests
import com.lagradost.nicehttp.ResponseParser
import kotlin.reflect.KClass

/**
 * Backend client for the NewTV API that powers netmirror.movie and its mirror
 * frontends. The real API host rotates: bootstrap domains answer
 * `checknewtv.php` with a base64 `token_hash` that decodes to the API base.
 */

object NetMirrorJsonParser : ResponseParser {
    val mapper: ObjectMapper = jacksonObjectMapper().configure(
        DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false
    ).configure(
        JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS.mappedFeature(), true
    )

    override fun <T : Any> parse(text: String, kClass: KClass<T>): T {
        return mapper.readValue(text, kClass.java)
    }

    override fun <T : Any> parseSafe(text: String, kClass: KClass<T>): T? {
        return try {
            mapper.readValue(text, kClass.java)
        } catch (e: Exception) {
            null
        }
    }

    override fun writeValueAsString(obj: Any): String {
        return mapper.writeValueAsString(obj)
    }
}

/** HTTP client with the Jackson parser the NewTV entities are shaped for. */
val app: Requests = Requests(responseParser = NetMirrorJsonParser).apply {
    defaultHeaders = mapOf("User-Agent" to USER_AGENT)
}

inline fun <reified T : Any> tryParseJson(text: String): T? =
    NetMirrorJsonParser.parseSafe(text, T::class)

val newTvBaseHeaders = mapOf(
    "Cache-Control" to "no-cache, no-store, must-revalidate",
    "Pragma" to "no-cache",
    "Expires" to "0",
    "X-Requested-With" to "NetmirrorNewTV v1.0",
    "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:136.0) Gecko/20100101 Firefox/136.0 /OS.GatuNewTV v1.0",
    "Accept" to "application/json, text/plain, */*"
)

fun buildApiHeaders(ott: String, extra: Map<String, String> = emptyMap()): Map<String, String> {
    val result = newTvBaseHeaders.toMutableMap()
    result["Ott"] = ott
    extra.forEach { (key, value) -> result[key] = value }
    return result
}

private fun decodeBase64(value: String): String {
    val trimmed = value.trim()
    val padded = trimmed.padEnd(((trimmed.length + 3) / 4) * 4, '=')
    return String(android.util.Base64.decode(padded, android.util.Base64.NO_WRAP), Charsets.UTF_8)
}

/** Bootstrap frontends that hand out the current API base via checknewtv.php. */
private val bootstrapDomains = listOf(
    "https://netmirror.movie",
    "https://mobiledetects.com",
    "https://mobiledetects.app",
    "https://mobiledetect.art",
    "https://mobiledetect.cc",
    "https://mobiledetect.click",
    "https://mobiledetect.ink",
    "https://mobiledetect.live",
    "https://mobiledetect.pro",
    "https://mobiledetect.shop",
    "https://mobiledetect.site",
    "https://mobiledetect.space",
    "https://mobiledetect.store",
    "https://mobiledetect.vip",
    "https://mobiledetect.wiki",
    "https://mobiledetect.xyz",
    "https://mobiledetects.art",
    "https://mobiledetects.cc",
    "https://mobiledetects.info",
    "https://mobiledetects.ink",
    "https://mobiledetects.live",
    "https://mobiledetects.pro",
    "https://mobiledetects.store",
    "https://mobiledetects.top",
    "https://mobiledetects.xyz"
)

@Volatile
private var resolvedApiBase: String? = null

suspend fun resolveApiUrl(): String {
    resolvedApiBase?.let { return it }
    for (base in bootstrapDomains) {
        try {
            val response = app.get(
                "$base/checknewtv.php",
                headers = newTvBaseHeaders
            ).parsed<TokenResponse>()
            val tokenHash = response.token_hash
            if (!tokenHash.isNullOrBlank()) {
                val resolved = decodeBase64(tokenHash).trim().trimEnd('/')
                if (resolved.isNotBlank()) {
                    resolvedApiBase = resolved
                    return resolved
                }
            }
        } catch (_: Exception) {
            // Try next bootstrap domain.
        }
    }
    throw Exception("Failed to resolve NetMirror API base URL")
}

/** "2h 51m" -> 171 (minutes). */
fun convertRuntimeToMinutes(runtime: String): Int {
    var totalMinutes = 0
    for (part in runtime.split(" ")) {
        when {
            part.endsWith("h") -> {
                val hours = part.removeSuffix("h").trim().toIntOrNull() ?: 0
                totalMinutes += hours * 60
            }
            part.endsWith("m") -> {
                val minutes = part.removeSuffix("m").trim().toIntOrNull() ?: 0
                totalMinutes += minutes
            }
        }
    }
    return totalMinutes
}

// ---------- Entities (field names mirror the NewTV JSON payloads) ----------

data class TokenResponse(
    val token_hash: String? = null
)

data class PlayerResponse(
    val status: String? = null,
    val video_link: String? = null,
    val referer: String? = null
)

data class IdRef(val id: String)

data class LoadRef(val title: String, val id: String)

data class MainResponse(
    val post: List<PostCategory>? = null,
    val imgcdn_h: String? = null,
    val imgcdn_v: String? = null,
    val img_referer: String? = null
)

data class PostCategory(
    val ids: String? = null,
    val cate: String? = null,
    val row: String? = null
)

data class SearchResponseData(
    val searchResult: List<SearchItem>? = null,
    val detailsimgcdn: String? = null,
    val imgcdn: String? = null,
    val img_referer: String? = null
)

data class SearchItem(
    val id: String = "",
    val t: String = ""
)

data class MoreDetail(
    val k: String? = null,
    val v: String? = null
)

data class SeasonItem(
    val id: String = "",
    val s: String? = null,
    val selected: Boolean? = false
)

data class EpisodeItem(
    val id: String = "",
    val ep: String = "",
    val s: String = "",
    val t: String = "",
    val time: String = "",
    val info: List<String>? = null,
    val ep_desc: String? = null
)

data class SuggestItem(val id: String = "")

data class PostResponse(
    val title: String? = null,
    val title_name: String? = null,
    val main_id: String? = null,
    val desc: String? = null,
    val year: String? = null,
    val genre: String? = null,
    val cast: String? = null,
    val match: String? = null,
    val runtime: String? = null,
    val episodes: List<EpisodeItem?>? = null,
    val season: List<SeasonItem>? = null,
    val nextPageSeason: String? = null,
    val nextPageShow: Int? = null,
    val type: String? = null,
    val main_poster: String? = null,
    val morelike_poster: String? = null,
    val ep_poster: String? = null,
    val suggest: List<SuggestItem>? = null,
    val moredetails: List<MoreDetail>? = null
)

data class EpisodesResponse(
    val episodes: List<EpisodeItem>? = null,
    val nextPageShow: Int? = null
)
