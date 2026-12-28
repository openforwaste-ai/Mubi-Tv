package com.nuvio.tv.ui.screens.stream


import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import com.nuvio.tv.core.player.isRuntimeMismatched
import com.nuvio.tv.core.player.isTrailerOrSampleLike
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.party.PartySource
import com.nuvio.tv.core.party.matches
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.ui.components.SourceChipItem
import com.nuvio.tv.ui.components.SourceChipStatus
import com.nuvio.tv.ui.screens.detail.softBackdropRequest
import com.nuvio.tv.ui.screens.home.cinema.TitleArt
import com.nuvio.tv.ui.screens.player.CinemaMenuRow
import com.nuvio.tv.ui.screens.player.CinemaPlayerMenu
import com.nuvio.tv.ui.theme.CinemaIcons
import com.nuvio.tv.ui.theme.CinemaTokens
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private val PageShade =
    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.45f)))
private val SourceListTop = 122.dp
private val PosterWidth = 192.dp
private val PosterHeight = 288.dp
private val PosterShape = RoundedCornerShape(12.dp)
private val ContentStart = 288.dp
private val HomeSourceFocusCentre = 260.dp
private val SourceRowHeight = 52.dp


/**
 * Where a title can be played from. It shows what [StreamScreen] has found and reports choices back;
 * finding, ranking and starting a stream all stay there. Quality, language and sort only change what
 * this page lists.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CinemaStreamPage(
    state: StreamScreenUiState,
    resumeText: String?,
    sharedStream: SharedStream?,
    partySource: PartySource?,
    restoreIndex: Int,
    shouldRestore: Boolean,
    onRestored: () -> Unit,
    onAddonSelected: (String?) -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onMoreNeeded: () -> Unit,
    onSharedSelected: (Stream) -> Unit,
    onSelected: (Stream) -> Unit,
    onPlayNextBestSource: ((List<Stream>) -> Unit)? = null
) {
    // Portrait (tablet/phone): the TV absolute offsets (ContentStart)
    // shove the content column sideways. Use artwork on top and the
    // heading/chips/list centered below with symmetric margins.
    val portraitStreamPage = LocalConfiguration.current.let { it.screenWidthDp < it.screenHeightDp }
    val streamContentStart = if (portraitStreamPage) 16.dp else ContentStart
    val streamHeadingTop = if (portraitStreamPage) 330.dp else 38.dp
    val streamChipsTop = if (portraitStreamPage) 366.dp else 74.dp
    val streamListTop = if (portraitStreamPage) 449.dp else SourceListTop + 35.dp
    val filterPrefsContext = LocalContext.current
    var sourceFilters by remember { mutableStateOf(SourceFilterPreferences.load(filterPrefsContext)) }
    // ClipBox-style server tabs (touch builds).
    val serverTabsMode = true
    var serverTab by remember { mutableStateOf(ServerTab.STANDARD) }
    LaunchedEffect(sourceFilters) { SourceFilterPreferences.save(filterPrefsContext, sourceFilters) }
    var current by remember { mutableStateOf<CinemaSource?>(null) }

    val known = remember { HashMap<Stream, CinemaSource>() }
    var sources by remember { mutableStateOf(emptyList<CinemaSource>()) }
    var sourcesOf by remember { mutableStateOf<List<Stream>?>(null) }
    LaunchedEffect(state.filteredStreams) {
        val streams = state.filteredStreams
        sources = withContext(Dispatchers.Default) { synchronized(known) { cinemaSources(streams, known) } }
        sourcesOf = streams
    }
    val narrowed = !sourceFilters.isDefault && !serverTabsMode
    val shown = remember(sources, sourceFilters, serverTab, serverTabsMode, state.runtime) {
        // Never list trailers, sub-480p files or runtime-mismatched
        // uploads while plausible alternatives exist (unknown
        // resolution/runtime kept -- cannot prove bad); if that
        // would empty the list, the full pool stands.
        val pool = sources
            .filterNot { it.stream.isTrailerOrSampleLike() }
            .filterNot { it.height in 1..479 }
            .let { list ->
                val expected = state.runtime
                if (expected != null && expected > 0) {
                    list.filterNot { it.stream.isRuntimeMismatched(expected) }
                } else {
                    list
                }
            }
            .ifEmpty { sources }
        if (!serverTabsMode) {
            pool.applySourceFilters(sourceFilters)
        } else when (serverTab) {
            ServerTab.FASTLOAD -> pool.filter { it.isServerFastLoadReady(emptySet()) }
            ServerTab.STANDARD -> pool
            ServerTab.MORE_LANGUAGES -> pool.groupedByServerLanguage()
        }
    }
    val serverNumbers = remember(sources) {
        sources.mapIndexed { index, source -> source.key to index + 1 }.toMap()
    }
    val languageOptionIndex = remember(shown, serverTab, serverTabsMode) {
        if (!serverTabsMode || serverTab != ServerTab.MORE_LANGUAGES) {
            emptyMap()
        } else {
            val counts = HashMap<String, Int>()
            shown.associate { source ->
                val language = source.primaryServerLanguage()
                val next = (counts[language] ?: 0) + 1
                counts[language] = next
                source.key to next
            }
        }
    }
    // Results come a page at a time; a filter or a sort has to see all of them.
    LaunchedEffect(narrowed, state.filteredStreams.size) { if (narrowed) onMoreNeeded() }

    val shared = remember(sharedStream) {
        sharedStream?.let { cinemaSources(listOf(it.stream), HashMap()).first() }
    }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current
    val pageScope = rememberCoroutineScope()
    val sharedRows = if (shared != null) 1 else 0
    val sourceCount = shown.size + sharedRows



    val tabs = remember(state.sourceChips, state.availableAddons) {
        val chips = state.sourceChips.map { it.name }
        (state.sourceChips + state.availableAddons.filter { it !in chips }
            .map { SourceChipItem(it, SourceChipStatus.SUCCESS) }).distinctBy { it.name }
    }
    val tabState = rememberLazyListState()
    // Refresh and All come before the add-ons.
    val selectedTabItem = state.selectedAddonFilter?.let { name -> tabs.indexOfFirst { it.name == name } + 2 } ?: 1
    val showSelectedTab: suspend () -> Unit = {
        val layout = tabState.layoutInfo
        val whole = layout.visibleItemsInfo.any {
            it.index == selectedTabItem && it.offset >= 0 && it.offset + it.size <= layout.viewportEndOffset
        }
        if (!whole) tabState.animateScrollToItem((selectedTabItem - 1).coerceAtLeast(0))
    }
    LaunchedEffect(selectedTabItem) { showSelectedTab() }



    LaunchedEffect(shown, shared, shouldRestore) {
        if (shouldRestore) {
            if (sourcesOf == null || shown.isEmpty()) return@LaunchedEffect
            val wanted = state.filteredStreams.getOrNull(restoreIndex)
            val index = shown.indexOfFirst { it.stream === wanted }.coerceAtLeast(0)
            listState.scrollToItem((index + sharedRows - 2).coerceAtLeast(0))
            onRestored()
        } else if (shown.isNotEmpty() || shared != null) {
            listState.scrollToItem(0)
        }
    }

    val startOver = {
        pageScope.launch { listState.scrollToItem(0) }
        Unit
    }

    // Another add-on's list, or a cleared filter, starts at its top.
    var toTop by remember { mutableStateOf(false) }
    LaunchedEffect(shown, toTop) {
        if (!toTop || sourcesOf !== state.filteredStreams) return@LaunchedEffect
        listState.scrollToItem(0)
        toTop = false
    }

    val counts = remember(state.allStreams) { state.allStreams.groupingBy { it.addonGroupName }.eachCount() }
    val logos = remember(state.allStreams) {
        state.allStreams.filter { !it.addonLogo.isNullOrBlank() }.associate { it.addonGroupName to it.addonLogo }
    }
    val waiting = state.isLoading || tabs.any { it.status == SourceChipStatus.LOADING }


    Box(
        Modifier
            .fillMaxSize()
            .background(CinemaTokens.Page)
    ) {
        val context = LocalContext.current
        val art = state.backdrop ?: state.poster
        AsyncImage(
            model = remember(art) { softBackdropRequest(context, art) },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = if (portraitStreamPage) {
                Modifier.align(Alignment.TopCenter).fillMaxWidth().height(400.dp)
            } else {
                Modifier.fillMaxSize()
            }
        )
        Box(Modifier.fillMaxSize().background(PageShade))

        if (!portraitStreamPage) {
        Column(
            Modifier
                .padding(start = CinemaTokens.SideMargin, top = 36.dp)
                .width(PosterWidth)
                .fillMaxHeight()
        ) {
            val poster = state.poster
            if (poster.isNullOrBlank()) {
                TitleArt(state.title, state.logo, maxWidth = 190.dp, maxHeight = 85.dp, fontSize = 26f)
            } else {
                AsyncImage(
                    model = poster,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(PosterWidth, PosterHeight).clip(PosterShape)
                )
            }
            Spacer(Modifier.height(12.dp))
            SourceTitleLines(state, resumeText)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.15f)))
            Spacer(Modifier.height(8.dp))
            SourceFacts(current, waiting, tabs)
        }
        }

        Text(
            stringResource(R.string.cinema_sources_title),
            style = SourceText.Heading,
            color = Color.White,
            maxLines = 1,
            modifier = Modifier.padding(start = streamContentStart, top = streamHeadingTop)
        )

        // One row: the add-ons scroll, Filter stays at the end.
        Row(
            Modifier
                .padding(
                    start = if (portraitStreamPage) streamContentStart else ContentStart - 18.dp,
                    end = if (portraitStreamPage) streamContentStart else CinemaTokens.SideMargin,
                    top = streamChipsTop
                )
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                state = tabState,
                modifier = Modifier
                    .weight(1f)
                    .fadeEnd { tabState.canScrollForward },
                contentPadding = PaddingValues(start = 18.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "\u0000refresh") {
                    SourcePill(onClick = onRefresh, inset = 10.dp) { ink ->
                        Icon(
                            CinemaIcons.Replay, stringResource(R.string.cinema_sources_refresh),
                            tint = ink, modifier = Modifier.size(13.dp)
                        )
                    }
                }
                item(key = "\u0000all") {
                    SourcePill(
                        onClick = {
                            onAddonSelected(null)
                            startOver()
                        },
                        selected = state.selectedAddonFilter == null,
                    ) { ink ->
                        Text(stringResource(R.string.stream_filter_all), style = SourceText.Pill, color = ink)
                        if (state.allStreams.isNotEmpty()) SourceCount(state.allStreams.size.toString(), ink)
                    }
                }
                itemsIndexed(tabs, key = { _, tab -> "tab:${tab.name}" }) { _, tab ->
                    SourcePill(
                        onClick = {
                            if (tab.name in state.availableAddons) {
                                onAddonSelected(tab.name)
                                startOver()
                            }
                        },
                        selected = state.selectedAddonFilter == tab.name,
                    ) { ink ->
                        logos[tab.name]?.let { logo ->
                            AsyncImage(
                                model = logo,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.padding(end = 6.dp).size(15.dp)
                            )
                        }
                        Text(tab.name, style = SourceText.Pill, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val count = counts[tab.name]
                        when {
                            count != null -> SourceCount(count.toString(), ink)
                            tab.status == SourceChipStatus.LOADING ->
                                SourceSpinner(ink, Modifier.padding(start = 7.dp).size(11.dp))
                            tab.status == SourceChipStatus.ERROR ->
                                SourceCount(stringResource(R.string.cinema_sources_failed), ink)
                            else -> SourceCount(stringResource(R.string.cinema_sources_none), ink)
                        }
                    }
                }
            }
        }

        Box(
            Modifier
                .padding(
                    start = if (portraitStreamPage) streamContentStart else ContentStart - 18.dp,
                    top = streamChipsTop + 46.dp
                )
                .fillMaxWidth()
        ) {
            if (serverTabsMode) {
                ClipServerTabs(
                    selected = serverTab,
                    onSelected = { serverTab = it; startOver() },
                    modifier = Modifier.padding(
                        end = if (portraitStreamPage) streamContentStart else CinemaTokens.SideMargin
                    )
                )
            } else {
                SourceFilterPills(
                    filters = sourceFilters,
                    onFilters = { sourceFilters = it; startOver() },
                    sources = sources,
                    maxSizeMb = state.maxSizeMb,
                    onPlayNextBestSource = onPlayNextBestSource?.let { callback ->
                        { callback(shown.map { it.stream }) }
                    },
                )
            }
        }

        val focusCentreInListPx = with(density) {
            (HomeSourceFocusCentre - SourceListTop).toPx()
        }
        val spec = remember(defaultBringIntoViewSpec, focusCentreInListPx) {
            object : BringIntoViewSpec {
                @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
                override val scrollAnimationSpec = defaultBringIntoViewSpec.scrollAnimationSpec
                override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
                    offset + size / 2f - focusCentreInListPx
            }
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .padding(
                        start = if (portraitStreamPage) streamContentStart else ContentStart - 20.dp,
                        top = streamListTop
                    )
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = if (portraitStreamPage) 0.dp else 20.dp,
                    end = if (portraitStreamPage) streamContentStart else CinemaTokens.SideMargin,
                    top = 9.dp,
                    bottom = 27.dp
                ),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (shared != null && sharedStream != null) {
                    item(key = "\u0000shared", contentType = "source") {
                        SourceRow(
                            source = shared,
                            note = stringResource(R.string.party_shared_by, sharedStream.hostName),
                            onClick = { onSharedSelected(sharedStream.stream) }
                        )
                    }
                }
                itemsIndexed(shown, key = { _, source -> source.key }, contentType = { _, _ -> "source" }) { index, source ->
                    if (index >= shown.size - 20) LaunchedEffect(shown.size) { onMoreNeeded() }
                    SourceRow(
                        source = source,
                        note = if (partySource?.matches(source.stream) == true) stringResource(R.string.party_source) else null,
                        onClick = { onSelected(source.stream) },
                        serverNumber = if (serverTabsMode) serverNumbers[source.key] else null,
                        serverTitle = if (serverTabsMode && serverTab == ServerTab.MORE_LANGUAGES) {
                            serverLanguageName(source.primaryServerLanguage())
                        } else {
                            null
                        },
                        serverDescriptor = if (!serverTabsMode) {
                            null
                        } else when (serverTab) {
                            ServerTab.FASTLOAD -> serverDescriptorFastLoad(isCurrent = false)
                            ServerTab.STANDARD -> serverDescriptorStandard(source, source.isFastLoadConfident(emptySet()))
                            ServerTab.MORE_LANGUAGES -> serverDescriptorLanguage(
                                source,
                                languageOptionIndex[source.key] ?: 1,
                                serverLanguageName(source.primaryServerLanguage()),
                                source.isFastLoadConfident(emptySet())
                            )
                        },
                    )
                }
                if (waiting) {
                    items(if (shown.isEmpty()) 6 else 1, key = { "\u0000ghost$it" }, contentType = { "ghost" }) {
                        SourceGhostRow(it)
                    }
                } else if (shown.isEmpty() && shared == null && sourcesOf === state.filteredStreams) {
                    item(key = "\u0000empty") {
                        val filtered = !sourceFilters.isDefault
                        LaunchedEffect(Unit) { current = null }
                        NoSources(
                            text = when {
                                filtered -> stringResource(R.string.cinema_sources_no_match)
                                state.error != null -> state.error.toString()
                                else -> stringResource(R.string.stream_no_streams_hint)
                            },
                            action = stringResource(
                                if (filtered) R.string.cinema_sources_clear else R.string.cinema_search_retry
                            ),
                            onClick = {
                                if (filtered) {
                                    sourceFilters = SourceListFilters()
                                    toTop = true
                                } else {
                                    onRetry()
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

/** Fades the last 36 dp while there is more to scroll to. */
private fun Modifier.fadeEnd(more: () -> Boolean): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        if (more()) {
            val from = size.width - 36.dp.toPx()
            drawRect(
                Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = from, endX = size.width),
                topLeft = Offset(from, 0f),
                size = Size(size.width - from, size.height),
                blendMode = BlendMode.DstIn
            )
        }
    }
