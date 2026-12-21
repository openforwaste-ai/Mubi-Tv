package com.nuvio.tv.ui.screens.livetv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.data.local.LiveChannel
import com.nuvio.tv.data.local.LiveTvFavoritesStore
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One list of channels: an add-on catalog, or one genre of a catalog that demands a genre. */
data class LiveSource(
    val key: String,
    val label: String,
    val addon: Addon,
    val catalogId: String,
    val catalogName: String,
    val type: String,
    val extra: Map<String, String>,
    val supportsSkip: Boolean
)

data class LiveSection(val source: LiveSource, val channels: List<LiveChannel>)

data class LiveTvState(
    val sources: List<LiveSource> = emptyList(),
    val sections: List<LiveSection> = emptyList(),
    val favorites: List<LiveChannel> = emptyList(),
    /** [FAVORITES], [ALL] or a [LiveSource.key]; null until the favourites have been read. */
    val filter: String? = null,
    val loading: Boolean = true
) {
    companion object {
        const val FAVORITES = "favorites"
        const val ALL = "all"
    }
}

@HiltViewModel
class LiveTvViewModel @Inject constructor(
    private val addonRepository: AddonRepository,
    private val catalogRepository: CatalogRepository,
    private val favoritesStore: LiveTvFavoritesStore
) : ViewModel() {
    private class Page(val channels: List<LiveChannel> = emptyList(), val nextSkip: Int = 0, val done: Boolean = false)

    private val _state = MutableStateFlow(LiveTvState())
    val state = _state.asStateFlow()

    private val pages = HashMap<String, Page>()
    private var loadJob: Job? = null

    /** The tile to focus again after coming back from playback. */
    var lastFocusedKey: String? = null

    init {
        viewModelScope.launch {
            favoritesStore.favorites.collect { favorites ->
                _state.update {
                    it.copy(
                        favorites = favorites,
                        filter = it.filter ?: if (favorites.isEmpty()) LiveTvState.ALL else LiveTvState.FAVORITES
                    )
                }
            }
        }
        viewModelScope.launch {
            addonRepository.getInstalledAddons()
                .map { liveSources(it.enabledAddons()) }
                .distinctUntilChanged()
                .collect { sources ->
                    loadJob?.cancel()
                    loadJob = null
                    pages.clear()
                    _state.update { it.copy(sources = sources) }
                    publish()
                    _state.first { it.filter != null }
                    loadMore(FIRST_FILL)
                }
        }
    }

    fun select(filter: String) {
        if (filter == _state.value.filter) return
        loadJob?.cancel()
        loadJob = null
        lastFocusedKey = null
        _state.update { it.copy(filter = filter) }
        publish()
        loadMore(FIRST_FILL)
    }

    fun toggleFavorite(channel: LiveChannel, onDone: (Boolean) -> Unit) {
        viewModelScope.launch { onDone(favoritesStore.toggle(channel)) }
    }

    fun moveFavorite(channel: LiveChannel, index: Int) {
        viewModelScope.launch { favoritesStore.move(channel.key, index) }
    }

    /** Fetches pages until [atLeast] more channels are shown or nothing is left. */
    fun loadMore(atLeast: Int = 1) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            val target = shownCount() + atLeast
            while (shownCount() < target) {
                val source = scope().firstOrNull { pages[it.key]?.done != true } ?: break
                _state.update { it.copy(loading = true) }
                pages[source.key] = nextPage(source, pages[source.key] ?: Page())
                publish()
            }
            _state.update { it.copy(loading = false) }
        }
    }

    private fun scope(): List<LiveSource> {
        val current = _state.value
        return when (current.filter) {
            LiveTvState.ALL -> current.sources
            else -> current.sources.filter { it.key == current.filter }
        }
    }

    private fun shownCount() = _state.value.sections.sumOf { it.channels.size }

    private fun publish() {
        val seen = HashSet<String>()
        val sections = scope().mapNotNull { source ->
            val channels = pages[source.key]?.channels.orEmpty().filter { seen.add(it.key) }
            if (channels.isEmpty()) null else LiveSection(source, channels)
        }
        _state.update { it.copy(sections = sections) }
    }

    private suspend fun nextPage(source: LiveSource, page: Page): Page {
        val result = catalogRepository.getCatalog(
            addonBaseUrl = source.addon.baseUrl,
            addonId = source.addon.id,
            addonName = source.addon.displayName,
            catalogId = source.catalogId,
            catalogName = source.catalogName,
            type = source.type,
            skip = page.nextSkip,
            extraArgs = source.extra,
            supportsSkip = source.supportsSkip
        ).first { it !is NetworkResult.Loading }
        val row = (result as? NetworkResult.Success)?.data
            ?: return Page(page.channels, page.nextSkip, done = true)
        val known = page.channels.mapTo(HashSet()) { it.key }
        // Only the few fields a tile needs are kept, so long channel lists stay small in memory.
        val fresh = row.items.map {
            LiveChannel(it.id, it.apiType, it.name, it.logo ?: it.poster, source.addon.baseUrl)
        }.filter { known.add(it.key) }
        return Page(
            channels = page.channels + fresh,
            nextSkip = row.nextSkip,
            done = fresh.isEmpty() || !row.hasMore
        )
    }

    private fun liveSources(addons: List<Addon>): List<LiveSource> {
        val live = addons.map { addon ->
            addon to addon.catalogs.filter { catalog ->
                (catalog.apiType.equals("tv", true) || catalog.apiType.equals("channel", true)) &&
                    !catalog.isSearchOnlyCatalog() && !catalog.needsIdList()
            }
        }.filter { it.second.isNotEmpty() }
        return live.flatMap { (addon, catalogs) ->
            catalogs.flatMap { catalog ->
                val name = if (live.size > 1) "${addon.displayName} · ${catalog.name}" else catalog.name
                val supportsSkip = catalog.extra.any { it.name == "skip" } || "skip" in catalog.extraSupported
                val required = catalog.extra.filter { it.isRequired }
                val choices: List<Map<String, String>> = when {
                    required.isEmpty() -> listOf(emptyMap())
                    required.size == 1 -> required[0].options.orEmpty().map { mapOf(required[0].name to it) }
                    else -> emptyList()
                }
                choices.map { extra ->
                    val option = extra.values.firstOrNull()
                    LiveSource(
                        key = "${addon.baseUrl}|${catalog.apiType}|${catalog.id}|${option.orEmpty()}",
                        label = if (option == null) name else "$name · $option",
                        addon = addon,
                        catalogId = catalog.id,
                        catalogName = catalog.name,
                        type = catalog.apiType,
                        extra = extra,
                        supportsSkip = supportsSkip
                    )
                }
            }
        }
    }

    private companion object {
        const val FIRST_FILL = 30
    }
}
