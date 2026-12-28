package com.nuvio.tv.ui.screens.livetv

import android.widget.Toast
import androidx.compose.runtime.mutableIntStateOf
import com.nuvio.tv.ui.components.CinemaContextMenu
import com.nuvio.tv.ui.components.CinemaMenuIcons
import com.nuvio.tv.ui.components.CinemaMenuItem
import com.nuvio.tv.ui.theme.CinemaGlyphs
import coil3.request.allowHardware
import coil3.toBitmap
import android.view.KeyEvent
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.nuvio.tv.ui.components.LightweightBoxCard
import com.nuvio.tv.ui.screens.home.cinema.CinemaCardSize
import com.nuvio.tv.ui.screens.home.cinema.cinemaText
import com.nuvio.tv.ui.util.rememberLongPressKeyTracker
import com.nuvio.tv.ui.screens.home.cinema.CinemaRowTitle
import com.nuvio.tv.ui.screens.library.LibraryPoster
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.data.local.LiveChannel
import com.nuvio.tv.ui.mobile.isMobileTestBuild
import com.nuvio.tv.ui.screens.library.LibraryTop
import com.nuvio.tv.ui.screens.stream.SourcePill
import com.nuvio.tv.ui.theme.CinemaTokens
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames

private const val COLUMNS = 6

@Composable
fun LiveTvScreen(
    viewModel: LiveTvViewModel = hiltViewModel(),
    onPlay: (LiveChannel) -> Unit,
    onPlayDirectUrl: ((streamUrl: String, title: String, logo: String?) -> Unit)? = null
) {
    // Experimental mobiletest build: redesigned Live TV (CloudStream
    // providers + addon catalogs, search/refresh/filters). Other
    // builds keep the screen below unchanged.
    if (isMobileTestBuild) {
        LiveTestTvScreen(onPlay = onPlay, onPlayDirectUrl = onPlayDirectUrl)
        return
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val filter = state.filter
    val pillFocus = remember { FocusRequester() }
    val tileFocus = remember { FocusRequester() }
    var gridFocused by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(false) }

    val favoriteKeys = remember(state.favorites) { state.favorites.mapTo(HashSet()) { it.key } }
    val showFavorites = filter == LiveTvState.FAVORITES
    val count = if (showFavorites) state.favorites.size else state.sections.sumOf { it.channels.size }

    LaunchedEffect(filter == null, count > 0) {
        if (entered || filter == null) return@LaunchedEffect
        val restoring = viewModel.lastFocusedKey != null
        if (restoring && count == 0) return@LaunchedEffect
        entered = (restoring && tileFocus.requestFocusAfterFrames()) || pillFocus.requestFocusAfterFrames()
    }
    BackHandler(enabled = gridFocused) { runCatching { pillFocus.requestFocus() } }

    val added = stringResource(R.string.live_tv_favorite_added)
    val removed = stringResource(R.string.live_tv_favorite_removed)
    var menuFor by remember { mutableStateOf<LiveChannel?>(null) }
    var moved by remember { mutableIntStateOf(0) }
    // A moved card keeps the focus at its new place.
    LaunchedEffect(state.favorites) {
        if (moved > 0) tileFocus.requestFocusAfterFrames()
    }
    val toggle: (LiveChannel) -> Unit = { channel ->
        // The tile leaves the Favorites tab when removed, so move focus somewhere that stays.
        if (showFavorites) runCatching { pillFocus.requestFocus() }
        viewModel.toggleFavorite(channel) { isFavorite ->
            Toast.makeText(context, if (isFavorite) added else removed, Toast.LENGTH_SHORT).show()
        }
    }

    Column(Modifier.fillMaxSize().background(CinemaTokens.Page).padding(top = LibraryTop)) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = CinemaTokens.SideMargin, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val pills = listOf(LiveTvState.FAVORITES to null, LiveTvState.ALL to null) +
                state.sources.map { it.key to it.label }
            items(pills, key = { it.first }) { (key, label) ->
                SourcePill(
                    onClick = { viewModel.select(key) },
                    selected = key == filter,
                    modifier = if (key == filter) Modifier.focusRequester(pillFocus) else Modifier
                ) { ink ->
                    Text(
                        label ?: stringResource(
                            if (key == LiveTvState.FAVORITES) R.string.live_tv_favorites else R.string.live_tv_all
                        ),
                        color = ink,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (count == 0) {
                Text(
                    stringResource(
                        when {
                            showFavorites -> R.string.live_tv_no_favorites
                            state.loading -> R.string.live_tv_loading
                            else -> R.string.live_tv_empty
                        }
                    ),
                    color = Color.White.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = CinemaTokens.SideMargin)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.FixedSize(LibraryPoster.width),
                    contentPadding = PaddingValues(
                        start = CinemaTokens.SideMargin, end = CinemaTokens.SideMargin, top = 12.dp, bottom = 48.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize().focusRestorer().onFocusChanged { gridFocused = it.hasFocus }
                ) {
                    val tile: @Composable (LiveChannel, Int) -> Unit = { channel, position ->
                        ChannelTile(
                            channel = channel,
                            favorite = channel.key in favoriteKeys,
                            focusRequester = if (channel.key == viewModel.lastFocusedKey) {
                                tileFocus
                            } else {
                                remember { FocusRequester() }
                            },
                            onFocus = {
                                viewModel.lastFocusedKey = channel.key
                                if (!showFavorites && position >= count - COLUMNS * 3) viewModel.loadMore()
                            },
                            onClick = { onPlay(channel) },
                            onLongClick = { menuFor = channel }
                        )
                    }
                    if (showFavorites) {
                        items(state.favorites.size, key = { state.favorites[it].key }) {
                            tile(state.favorites[it], it)
                        }
                    } else {
                        var before = 0
                        state.sections.forEach { section ->
                            val start = before
                            before += section.channels.size
                            if (filter == LiveTvState.ALL) {
                                item(key = section.source.key, span = { GridItemSpan(maxLineSpan) }) {
                                    Text(
                                        section.source.label,
                                        color = Color.White,
                                        style = CinemaRowTitle,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                }
                            }
                            items(section.channels.size, key = { section.channels[it].key }) {
                                tile(section.channels[it], start + it)
                            }
                        }
                    }
                }
            }
        }
    }

    menuFor?.let { channel ->
        ChannelMenu(
            channel = channel,
            favorite = channel.key in favoriteKeys,
            position = if (showFavorites) state.favorites.indexOfFirst { it.key == channel.key } else -1,
            count = state.favorites.size,
            onPlay = { onPlay(channel) },
            onToggle = { toggle(channel) },
            onMove = { index ->
                moved++
                viewModel.lastFocusedKey = channel.key
                viewModel.moveFavorite(channel, index)
            },
            onDismiss = { menuFor = null }
        )
    }
}

@Composable
private fun ChannelMenu(
    channel: LiveChannel,
    favorite: Boolean,
    /** Its place in the Favorites tab, or -1 where it cannot be moved. */
    position: Int,
    count: Int,
    onPlay: () -> Unit,
    onToggle: () -> Unit,
    onMove: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    fun run(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }
    val items = buildList {
        add(CinemaMenuItem(stringResource(R.string.hero_play), CinemaMenuIcons.Play, onClick = run(onPlay)))
        if (position >= 0 && count > 1) {
            add(CinemaMenuItem(stringResource(R.string.live_tv_move_left), CinemaGlyphs.ChevronLeft, position > 0, run { onMove(position - 1) }))
            add(CinemaMenuItem(stringResource(R.string.live_tv_move_right), CinemaGlyphs.ChevronRight, position < count - 1, run { onMove(position + 1) }))
            add(CinemaMenuItem(stringResource(R.string.live_tv_move_first), CinemaGlyphs.ChevronUp, position > 0, run { onMove(0) }))
        }
        add(
            CinemaMenuItem(
                stringResource(if (favorite) R.string.live_tv_favorite_remove else R.string.live_tv_favorite_add),
                if (favorite) CinemaMenuIcons.Remove else CinemaMenuIcons.Add,
                onClick = run(onToggle)
            )
        )
    }
    CinemaContextMenu(title = channel.name, items = items, onDismiss = onDismiss)
}

/** A poster-sized card: the whole logo on a wash of colour, the name along the bottom on focus. */
@Composable
private fun ChannelTile(
    channel: LiveChannel,
    favorite: Boolean,
    focusRequester: FocusRequester,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val shape = remember { RoundedCornerShape(LibraryPoster.cornerRadius) }
    var focused by remember { mutableStateOf(false) }
    var longPressed by remember { mutableStateOf(false) }
    val longPress = rememberLongPressKeyTracker()
    LightweightBoxCard(
        onClick = { if (longPressed) longPressed = false else onClick() },
        modifier = Modifier
            .size(LibraryPoster.width, LibraryPoster.height)
            .focusRequester(focusRequester)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                val down = key.action == KeyEvent.ACTION_DOWN
                // The menu takes the release of a held press, so a fresh press starts clean.
                if (down && key.repeatCount == 0) longPressed = false
                val up = key.action == KeyEvent.ACTION_UP
                if (down && key.keyCode == KeyEvent.KEYCODE_MENU) {
                    onLongClick()
                    true
                } else if (longPress.handle(key, ::isSelectKey) {
                        longPressed = true
                        onLongClick()
                    }
                ) {
                    if (up) longPressed = false
                    true
                } else if (up && longPressed && isSelectKey(key.keyCode)) {
                    longPressed = false
                    true
                } else {
                    false
                }
            },
        shape = shape,
        containerColor = CinemaTokens.RowFill,
        cinemaScale = CinemaCardSize.POSTER_SCALE
    ) {
        var tone by remember(channel.logo) { mutableStateOf(channel.logo?.let { logoTones.get(it) }) }
        Box(Modifier.fillMaxSize().background(remember(tone) { logoWash(tone) }))
        // Logos are decoded no larger than the card to keep memory low.
        val request = remember(channel.logo, density) {
            with(density) {
                ImageRequest.Builder(context).data(channel.logo)
                    .size(LibraryPoster.width.roundToPx(), LibraryPoster.width.roundToPx())
                    // The colour is read from the pixels, which a hardware bitmap does not allow.
                    .allowHardware(false)
                    .build()
            }
        }
        AsyncImage(
            model = request,
            contentDescription = channel.name,
            contentScale = ContentScale.Fit,
            onSuccess = { success ->
                val url = channel.logo
                if (url != null && tone == null) {
                    tone = logoTone(success.result.image.toBitmap()).also { logoTones.put(url, it) }
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        if (focused) {
            Text(
                channel.name,
                style = cinemaText(11f, 14.5f),
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                    .padding(start = 5.dp, end = 5.dp, top = 28.dp, bottom = 7.dp)
            )
        }
        if (favorite) {
            Text("★", color = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(horizontal = 8.dp, vertical = 4.dp))
        }
    }
}

private fun isSelectKey(keyCode: Int): Boolean =
    keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
