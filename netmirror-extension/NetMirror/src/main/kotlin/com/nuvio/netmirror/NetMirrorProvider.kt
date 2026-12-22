package com.nuvio.netmirror

import com.lagradost.cloudstream3.Actor
import com.lagradost.cloudstream3.ActorData
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.ExtractorLinkType
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newAnimeSearchResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newExtractorLink
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.utils.AppUtils.toJson
import java.net.URLEncoder

/**
 * Provider for netmirror.movie titles, backed by the NewTV API. One site, three
 * catalogs selected by the `Ott` header the API expects (nf / pv / hs).
 */
abstract class NetMirrorBase(
    override var name: String,
    private val ott: String,
    private val categoryFilter: ((String) -> Boolean)? = null
) : MainAPI() {

    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)
    override var lang = "hi"
    override var mainUrl = "https://netmirror.movie"
    override val hasMainPage = true

    private fun buildPosterUrl(template: String?, id: String): String? {
        if (template.isNullOrBlank()) return null
        return if (template.contains("------------------")) {
            template.replace("------------------", id)
        } else {
            "${template.trimEnd('/')}/$id.jpg"
        }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? {
        val apiBase = resolveApiUrl()
        val response = app.get(
            "$apiBase/newtv/main.php",
            headers = buildApiHeaders(
                ott,
                mapOf("Page" to "all", "Recentplay" to "", "Watchlist" to "", "Usertoken" to "")
            )
        ).parsed<MainResponse>()

        val referer = response.img_referer ?: apiBase
        val categories = response.post.orEmpty().filter { cat ->
            val cateName = cat.cate.orEmpty()
            categoryFilter?.invoke(cateName) ?: true
        }

        val items = categories.map { category ->
            val ids = category.ids.orEmpty()
                .split(",")
                .map(String::trim)
                .filter(String::isNotEmpty)
            val horizontal = category.row == "h"
            val template = if (horizontal) {
                response.imgcdn_h ?: response.imgcdn_v
            } else {
                response.imgcdn_v ?: response.imgcdn_h
            }
            val results = ids.map { id ->
                newAnimeSearchResponse("", IdRef(id).toJson()) {
                    posterUrl = buildPosterUrl(template, id)
                    posterHeaders = mapOf("Referer" to referer)
                }
            }
            HomePageList(category.cate.orEmpty(), results, isHorizontalImages = horizontal)
        }
        return newHomePageResponse(items, hasNext = items.isNotEmpty())
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val apiBase = resolveApiUrl()
        val data = app.get(
            "$apiBase/newtv/search.php?s=${URLEncoder.encode(query, "UTF-8")}",
            headers = buildApiHeaders(ott)
        ).parsed<SearchResponseData>()
        val referer = data.img_referer ?: apiBase
        val template = data.imgcdn ?: data.detailsimgcdn

        return data.searchResult.orEmpty().map { item ->
            newAnimeSearchResponse(item.t, IdRef(item.id).toJson()) {
                posterUrl = buildPosterUrl(template, item.id)
                posterHeaders = mapOf("Referer" to referer)
            }
        }
    }

    override suspend fun load(url: String): LoadResponse? {
        val apiBase = resolveApiUrl()
        val id = tryParseJson<IdRef>(url)?.id
            ?: tryParseJson<LoadRef>(url)?.id
            ?: url.trim().removeSurrounding("\"")

        val data = app.get(
            "$apiBase/newtv/post.php?id=$id",
            headers = buildApiHeaders(ott, mapOf("Lastep" to "", "Usertoken" to ""))
        ).parsed<PostResponse>()

        val title = data.title?.takeIf { it.isNotBlank() }
            ?: data.title_name?.takeIf { it.isNotBlank() }
            ?: id
        val playbackId = data.main_id ?: id

        val castStr = data.cast?.takeIf { it.isNotBlank() }
            ?: data.moredetails?.firstOrNull { it.k?.equals("Cast", ignoreCase = true) == true }?.v
        val cast = castStr.orEmpty().split(",").map(String::trim)
            .filter(String::isNotEmpty).map { ActorData(Actor(it)) }

        val genreStr = data.genre?.takeIf { it.isNotBlank() }
            ?: data.moredetails?.firstOrNull { it.k?.contains("Genre", ignoreCase = true) == true }?.v
        val genre = genreStr?.split(",")?.map(String::trim)?.filter(String::isNotEmpty)

        val rating = data.match?.replace("IMDb ", "")
            ?: data.moredetails?.firstOrNull { it.k?.contains("Rating", ignoreCase = true) == true }?.v?.replace("IMDb ", "")

        val duration = convertRuntimeToMinutes(data.runtime.orEmpty())
        val recommendations = data.suggest?.map {
            newAnimeSearchResponse("", IdRef(it.id).toJson()) {
                posterUrl = buildPosterUrl(data.morelike_poster, it.id)
                posterHeaders = mapOf("Referer" to apiBase)
            }
        }

        val hasActualEpisodes = data.episodes?.any { it != null && it.id.isNotBlank() } == true
        val isSeries = data.type == "t" || hasActualEpisodes

        if (!isSeries) {
            return newMovieLoadResponse(
                title, url, TvType.Movie, LoadRef(title, playbackId).toJson()
            ) {
                posterUrl = buildPosterUrl(data.main_poster, id)
                backgroundPosterUrl = buildPosterUrl(data.main_poster, id)
                posterHeaders = mapOf("Referer" to apiBase)
                plot = data.desc
                year = data.year?.toIntOrNull()
                tags = genre
                actors = cast
                score = Score.from10(rating)
                this.duration = duration
                this.recommendations = recommendations
            }
        }

        val episodes = arrayListOf<Episode>()
        if (data.episodes.isNullOrEmpty()) {
            if (data.type != "t") {
                episodes.add(newEpisode(LoadRef(title, playbackId)) { name = title })
            }
        } else {
            val selectedSeasonIndex = data.season?.indexOfFirst { it.selected == true }?.takeIf { it >= 0 }
            val selectedSeasonId = selectedSeasonIndex?.let { data.season?.getOrNull(it)?.id }
                ?: data.nextPageSeason
            val selectedSeasonNumber = selectedSeasonIndex?.plus(1)

            data.episodes.filterNotNull().mapTo(episodes) {
                val epNum = it.ep.replace("E", "").trim().toIntOrNull()
                    ?: it.info?.firstOrNull { s -> s.startsWith("E") && s.drop(1).toIntOrNull() != null }?.drop(1)?.toIntOrNull()
                val seasonNum = selectedSeasonNumber
                    ?: it.s.replace("S", "").trim().toIntOrNull()
                    ?: it.info?.firstOrNull { s -> s.startsWith("S") && s.drop(1).toIntOrNull() != null }?.drop(1)?.toIntOrNull()
                val runTimeMinutes = it.time.replace("m", "").trim().toIntOrNull()
                    ?: it.info?.firstOrNull { s -> s.endsWith("m") && s.removeSuffix("m").trim().toIntOrNull() != null }?.removeSuffix("m")?.trim()?.toIntOrNull()

                newEpisode(LoadRef(title, it.id)) {
                    name = it.t.ifBlank { "Episode ${epNum ?: (episodes.size + 1)}" }
                    episode = epNum
                    season = seasonNum
                    posterUrl = buildPosterUrl(data.ep_poster, it.id)
                    runTime = runTimeMinutes
                }
            }

            if (data.nextPageShow == 1 && !selectedSeasonId.isNullOrBlank()) {
                episodes.addAll(
                    fetchEpisodes(title, selectedSeasonId, 2, data.ep_poster, selectedSeasonNumber)
                )
            }
            data.season?.forEachIndexed { index, season ->
                if (season.id != selectedSeasonId && season.id.isNotBlank()) {
                    episodes.addAll(fetchEpisodes(title, season.id, 1, data.ep_poster, index + 1))
                }
            }
        }

        return newTvSeriesLoadResponse(title, url, TvType.TvSeries, episodes) {
            posterUrl = buildPosterUrl(data.main_poster, id)
            backgroundPosterUrl = buildPosterUrl(data.main_poster, id)
            posterHeaders = mapOf("Referer" to apiBase)
            plot = data.desc
            year = data.year?.toIntOrNull()
            tags = genre
            actors = cast
            score = Score.from10(rating)
            this.duration = duration
            this.recommendations = recommendations
        }
    }

    private suspend fun fetchEpisodes(
        title: String,
        seasonId: String,
        page: Int,
        posterTemplate: String?,
        seasonNumber: Int?
    ): List<Episode> {
        val apiBase = resolveApiUrl()
        val episodes = arrayListOf<Episode>()
        var currentPage = page
        while (true) {
            val data = app.get(
                "$apiBase/newtv/episodes.php?id=$seasonId&page=$currentPage",
                headers = buildApiHeaders(ott)
            ).parsed<EpisodesResponse>()
            data.episodes.orEmpty().mapTo(episodes) {
                val epNum = it.ep.replace("E", "").trim().toIntOrNull()
                    ?: it.info?.firstOrNull { s -> s.startsWith("E") && s.drop(1).toIntOrNull() != null }?.drop(1)?.toIntOrNull()
                val seasonNum = seasonNumber
                    ?: it.s.replace("S", "").trim().toIntOrNull()
                    ?: it.info?.firstOrNull { s -> s.startsWith("S") && s.drop(1).toIntOrNull() != null }?.drop(1)?.toIntOrNull()
                val runTimeMinutes = it.time.replace("m", "").trim().toIntOrNull()
                    ?: it.info?.firstOrNull { s -> s.endsWith("m") && s.removeSuffix("m").trim().toIntOrNull() != null }?.removeSuffix("m")?.trim()?.toIntOrNull()

                newEpisode(LoadRef(title, it.id)) {
                    name = it.t.ifBlank { "Episode ${epNum ?: (episodes.size + 1)}" }
                    episode = epNum
                    season = seasonNum
                    posterUrl = buildPosterUrl(posterTemplate, it.id)
                    runTime = runTimeMinutes
                }
            }
            if (data.nextPageShow != 1) break
            currentPage++
        }
        return episodes
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (com.lagradost.cloudstream3.ExtractorLink) -> Unit
    ): Boolean {
        val apiBase = resolveApiUrl()
        val id = tryParseJson<LoadRef>(data)?.id
            ?: tryParseJson<IdRef>(data)?.id
            ?: data.trim().removeSurrounding("\"")

        val response = app.get(
            "$apiBase/newtv/player.php?id=$id",
            headers = buildApiHeaders(ott, mapOf("Usertoken" to ""))
        ).parsed<PlayerResponse>()

        val link = response.video_link
        if (link.isNullOrBlank()) return false

        val type = if (link.contains(".m3u8")) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
        callback(newExtractorLink(name, name, link, type = type) {
            referer = response.referer ?: apiBase
        })
        return true
    }
}

class NetMirrorProvider : NetMirrorBase(
    name = "NetMirror",
    ott = "nf"
)

class NetMirrorPrimeProvider : NetMirrorBase(
    name = "NetMirror Prime Video",
    ott = "pv"
)

class NetMirrorHotstarProvider : NetMirrorBase(
    name = "NetMirror Hotstar",
    ott = "hs"
)
