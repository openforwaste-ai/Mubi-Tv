package com.nuvio.tv.ui.screens.livetv

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.plugin.PluginManager
import com.nuvio.tv.core.plugin.cloudstream.ExternalExtensionLoader
import com.nuvio.tv.data.local.LiveChannel
import com.nuvio.tv.data.local.LiveTvFavoritesStore
import com.nuvio.tv.domain.model.RepositoryType
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Unified channel row for the experimental (mobiletest) Live TV screen:
 * either an addon-catalog channel or a CloudStream live channel.
 */
data class LiveTestChannel(
    val key: String,
    val name: String,
    val logo: String?,
    val genre: String? = null,
    val country: String? = null,
    val language: String? = null,
    /** Addon-backed channel (played through the normal addon flow). */
    val addonChannel: LiveChannel? = null,
    /** CloudStream-backed channel: extension (scraper) id + item url. */
    val csProviderId: String? = null,
    val csUrl: String? = null,
    val csApiName: String? = null
) {
    val isCloudStream: Boolean get() = csUrl != null

    /** Key under which this channel appears in the favourites store. */
    val favoriteKey: String get() = addonChannel?.key ?: "$CS_LIVE_TYPE:$csUrl"

    companion object {
        const val CS_LIVE_TYPE = "cs-live"
    }
}

enum class LiveTestTvTab { ALL, FAVORITES }

data class LiveTestTvState(
    val channels: List<LiveTestChannel> = emptyList(),
    val favorites: List<LiveChannel> = emptyList(),
    val tab: LiveTestTvTab = LiveTestTvTab.ALL,
    val query: String = "",
    val genre: String? = null,
    val country: String? = null,
    val language: String? = null,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val resolvingKey: String? = null
)

/**
 * Live TV for the experimental mobiletest build only: addon live
 * catalogs and CloudStream live providers merged into one searchable,
 * filterable (genre/country/language), refreshable channel list.
 */
@HiltViewModel
class LiveTestTvViewModel @Inject constructor(
    private val addonRepository: AddonRepository,
    private val catalogRepository: CatalogRepository,
    private val favoritesStore: LiveTvFavoritesStore,
    private val pluginManager: PluginManager,
    private val extensionLoader: ExternalExtensionLoader
) : ViewModel() {

    private val _state = MutableStateFlow(LiveTestTvState())
    val state = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            favoritesStore.favorites.collect { favorites ->
                _state.update { it.copy(favorites = favorites) }
            }
        }
        refresh()
    }

    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = it.channels.isEmpty(), refreshing = true) }
            val merged = LinkedHashMap<String, LiveTestChannel>()
            runCatching { loadAddonChannels() }
                .onFailure { Log.w(TAG, "Live TV: addon channels failed", it) }
                .getOrDefault(emptyList())
                .forEach { merged[it.key] = it }
            publish(merged.values.toList())
            runCatching { loadCloudStreamChannels() }
                .onFailure { Log.w(TAG, "Live TV: CloudStream channels failed", it) }
                .getOrDefault(emptyList())
                .forEach { merged.putIfAbsent(it.key, it) }
            publish(merged.values.sortedBy { it.name.lowercase() })
            _state.update { it.copy(loading = false, refreshing = false) }
        }
    }

    private fun publish(channels: List<LiveTestChannel>) {
        _state.update { it.copy(channels = channels) }
    }

    fun selectTab(tab: LiveTestTvTab) = _state.update { it.copy(tab = tab) }
    fun setQuery(query: String) = _state.update { it.copy(query = query) }
    fun setGenre(genre: String?) = _state.update { it.copy(genre = genre) }
    fun setCountry(country: String?) = _state.update { it.copy(country = country) }
    fun setLanguage(language: String?) = _state.update { it.copy(language = language) }

    fun toggleFavorite(channel: LiveTestChannel) {
        val stored = channel.addonChannel ?: LiveChannel(
            id = channel.csUrl.orEmpty(),
            type = LiveTestChannel.CS_LIVE_TYPE,
            name = channel.name,
            logo = channel.logo,
            addonBaseUrl = channel.csProviderId.orEmpty()
        )
        viewModelScope.launch { favoritesStore.toggle(stored) }
    }

    /** Resolves a CloudStream live item to a playable stream url. */
    fun resolveCloudStream(channel: LiveTestChannel, onUrl: (String) -> Unit, onError: () -> Unit) {
        val providerId = channel.csProviderId
        val url = channel.csUrl
        if (providerId.isNullOrBlank() || url.isNullOrBlank()) {
            onError()
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(resolvingKey = channel.key) }
            val streamUrl = withContext(Dispatchers.IO) {
                runCatching {
                    val apis = extensionLoader.loadExtension(providerId)
                    val api = apis.firstOrNull { it.name == channel.csApiName }
                        ?: apis.firstOrNull { api -> api.supportedTypes.any { it.name == "Live" } }
                        ?: apis.firstOrNull()
                    val response = api?.let { withTimeoutOrNull(25_000) { it.load(url) } }
                    extractDataUrl(response)
                }.getOrNull()
            }
            _state.update { it.copy(resolvingKey = null) }
            if (!streamUrl.isNullOrBlank()) onUrl(streamUrl) else onError()
        }
    }

    private fun extractDataUrl(response: LoadResponse?): String? = when (response) {
        is LiveStreamLoadResponse -> response.dataUrl
        is MovieLoadResponse -> response.dataUrl
        is TvSeriesLoadResponse -> response.episodes.firstOrNull()?.data
        is AnimeLoadResponse -> response.episodes.values.flatten().firstOrNull()?.data
        else -> null
    }

    // ---- Addon live catalogs ----

    private suspend fun loadAddonChannels(): List<LiveTestChannel> {
        val addons = addonRepository.getInstalledAddons().first().enabledAddons()
        val out = ArrayList<LiveTestChannel>()
        for (addon in addons) {
            val catalogs = addon.catalogs.filter { catalog ->
                (catalog.apiType.equals("tv", true) || catalog.apiType.equals("channel", true)) &&
                    !catalog.isSearchOnlyCatalog() && !catalog.needsIdList()
            }
            for (catalog in catalogs) {
                val supportsSkip = catalog.extra.any { it.name == "skip" } || "skip" in catalog.extraSupported
                val required = catalog.extra.filter { it.isRequired }
                // A required single extra (usually genre) is fetched per
                // option; the option becomes the channel's genre tag.
                val variants: List<Pair<Map<String, String>, String?>> = when {
                    required.isEmpty() -> listOf(emptyMap<String, String>() to null)
                    required.size == 1 -> required[0].options.orEmpty().map { option ->
                        mapOf(required[0].name to option) to option
                    }
                    else -> emptyList()
                }
                for ((extra, genreOption) in variants) {
                    out += fetchAddonCatalog(
                        addonBaseUrl = addon.baseUrl,
                        addonId = addon.id,
                        addonName = addon.displayName,
                        catalogId = catalog.id,
                        catalogName = catalog.name,
                        type = catalog.apiType,
                        extra = extra,
                        supportsSkip = supportsSkip,
                        genreOption = genreOption
                    )
                }
            }
        }
        return out
    }

    private suspend fun fetchAddonCatalog(
        addonBaseUrl: String,
        addonId: String,
        addonName: String,
        catalogId: String,
        catalogName: String,
        type: String,
        extra: Map<String, String>,
        supportsSkip: Boolean,
        genreOption: String?
    ): List<LiveTestChannel> {
        val out = ArrayList<LiveTestChannel>()
        val known = HashSet<String>()
        var skip = 0
        var pages = 0
        while (pages < MAX_ADDON_PAGES) {
            val result = catalogRepository.getCatalog(
                addonBaseUrl = addonBaseUrl,
                addonId = addonId,
                addonName = addonName,
                catalogId = catalogId,
                catalogName = catalogName,
                type = type,
                skip = skip,
                extraArgs = extra,
                supportsSkip = supportsSkip
            ).first { it !is NetworkResult.Loading }
            val row = (result as? NetworkResult.Success)?.data ?: break
            if (row.items.isEmpty()) break
            var added = 0
            for (item in row.items) {
                val channel = LiveChannel(
                    item.id, item.apiType, item.name, item.logo ?: item.poster, addonBaseUrl
                )
                if (!known.add(channel.key)) continue
                added++
                out += LiveTestChannel(
                    key = channel.key,
                    name = channel.name,
                    logo = channel.logo,
                    genre = genreOption ?: item.genres.firstOrNull(),
                    country = item.country,
                    language = item.language,
                    addonChannel = channel
                )
            }
            if (added == 0 || !row.hasMore) break
            skip = row.nextSkip
            pages++
        }
        return out
    }

    // ---- CloudStream live providers ----

    private suspend fun loadCloudStreamChannels(): List<LiveTestChannel> {
        val scrapers = pluginManager.scrapers.first()
            .filter { it.enabled && it.type == RepositoryType.EXTERNAL_DEX }
        if (scrapers.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching { extensionLoader.ensureExtractorsLoaded(scrapers.map { it.id }) }
            val out = ArrayList<LiveTestChannel>()
            for (scraper in scrapers) {
                runCatching { collectProviderChannels(scraper.id, out) }
                    .onFailure { Log.w(TAG, "Live TV: provider ${scraper.id} failed", it) }
            }
            out
        }
    }

    private suspend fun collectProviderChannels(providerId: String, out: MutableList<LiveTestChannel>) {
        val apis = extensionLoader.loadExtension(providerId)
        if (apis.isEmpty()) return
        var targets = apis.filter { api -> api.supportedTypes.any { it.name == "Live" } }
        if (targets.isEmpty()) {
            // Providers that do not declare live support: probe the first
            // homepage section for live items before giving up on them.
            targets = apis.filter { api -> runCatching { probeHasLiveItems(api) }.getOrDefault(false) }
        }
        for (api in targets) collectApiChannels(providerId, api, out)
    }

    private suspend fun probeHasLiveItems(api: MainAPI): Boolean {
        val section = api.mainPage.firstOrNull { it.data.isNotBlank() || it.name.isNotBlank() }
            ?: return false
        val response = withTimeoutOrNull(15_000) {
            api.getMainPage(1, MainPageRequest(section.name, section.data, section.horizontalImages))
        } ?: return false
        return response.items.any { list -> list.list.any { it.type?.name == "Live" } }
    }

    private suspend fun collectApiChannels(providerId: String, api: MainAPI, out: MutableList<LiveTestChannel>) {
        val sections = api.mainPage.filter { it.data.isNotBlank() || it.name.isNotBlank() }
        val requests: List<Pair<MainPageRequest, String?>> = when {
            sections.isNotEmpty() -> sections.take(MAX_CS_SECTIONS).map { section ->
                MainPageRequest(section.name, section.data, section.horizontalImages) to section.name
            }
            api.hasMainPage -> listOf(MainPageRequest("", "", false) to null)
            else -> emptyList()
        }
        val multiSection = requests.size > 1
        for ((request, sectionName) in requests) {
            val response = withTimeoutOrNull(20_000) { api.getMainPage(1, request) } ?: continue
            for (item in response.items.flatMap { it.list }) {
                if (item.type?.name != "Live") continue
                if (item.name.isBlank() || item.url.isBlank()) continue
                out += LiveTestChannel(
                    key = "cs:$providerId:${api.name}:${item.url}",
                    name = item.name,
                    logo = item.posterUrl,
                    genre = if (multiSection) sectionName?.takeIf { it.isNotBlank() } else null,
                    language = api.lang.takeIf { it.isNotBlank() },
                    csProviderId = providerId,
                    csUrl = item.url,
                    csApiName = api.name
                )
            }
        }
    }

    private companion object {
        const val TAG = "LiveTestTv"
        const val MAX_ADDON_PAGES = 3
        const val MAX_CS_SECTIONS = 6
    }
}
