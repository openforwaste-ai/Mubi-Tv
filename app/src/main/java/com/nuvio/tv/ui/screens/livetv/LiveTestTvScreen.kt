package com.nuvio.tv.ui.screens.livetv

import com.nuvio.tv.ui.mobile.isTvFlavorBuild
import com.nuvio.tv.ui.components.tvRemoteSkips
import com.nuvio.tv.ui.components.tvFocusOutline
import com.nuvio.tv.ui.components.TvSelectKeyCodes
import androidx.compose.ui.input.key.onPreviewKeyEvent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.data.local.LiveChannel
import com.nuvio.tv.ui.components.FixedSheetWindow
import com.nuvio.tv.ui.components.SheetOptionRow
import com.nuvio.tv.ui.screens.library.LibraryTop
import com.nuvio.tv.ui.screens.stream.SourcePill
import com.nuvio.tv.ui.theme.NuvioTheme

private enum class LiveFilterKind { GENRE, COUNTRY, LANGUAGE }

/**
 * Redesigned Live TV for the experimental mobiletest build: one unified
 * channel list (addon catalogs + CloudStream live providers) with
 * search, refresh, favourites and genre/country/language filters.
 */
@Composable
fun LiveTestTvScreen(
    onPlay: (LiveChannel) -> Unit,
    onPlayDirectUrl: ((streamUrl: String, title: String, logo: String?) -> Unit)?,
    viewModel: LiveTestTvViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val csError = stringResource(R.string.live_tv_cs_error)

    val favoriteKeys = remember(state.favorites) { state.favorites.mapTo(HashSet()) { it.key } }
    val favoriteChannels = remember(state.favorites) {
        state.favorites.map { it.toLiveTestChannel() }
    }
    val inFavorites = state.tab == LiveTestTvTab.FAVORITES
    val baseChannels = if (inFavorites) favoriteChannels else state.channels

    val genres = remember(state.channels) {
        state.channels.mapNotNull { it.genre }.distinct().sorted()
    }
    val countries = remember(state.channels) {
        state.channels.mapNotNull { it.country }.distinct().sorted()
    }
    val languages = remember(state.channels) {
        state.channels.mapNotNull { it.language }.distinct().sorted()
    }

    val filtered = remember(baseChannels, state.query, state.genre, state.country, state.language, inFavorites) {
        baseChannels.filter { channel ->
            if (state.query.isNotBlank() && !channel.name.contains(state.query, ignoreCase = true)) {
                return@filter false
            }
            // Genre/country/language filters only narrow the All tab;
            // favourites carry no such metadata.
            if (!inFavorites) {
                if (state.genre != null && channel.genre != state.genre) return@filter false
                if (state.country != null && channel.country != state.country) return@filter false
                if (state.language != null && channel.language != state.language) return@filter false
            }
            true
        }
    }

    var sheetKind by remember { mutableStateOf<LiveFilterKind?>(null) }

    val play: (LiveTestChannel) -> Unit = { channel ->
        val addon = channel.addonChannel
        if (addon != null) {
            onPlay(addon)
        } else {
            viewModel.resolveCloudStream(
                channel,
                onUrl = { url -> onPlayDirectUrl?.invoke(url, channel.name, channel.logo) },
                onError = { Toast.makeText(context, csError, Toast.LENGTH_SHORT).show() }
            )
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .padding(top = LibraryTop)
    ) {
        // Search + refresh row.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val fieldBg = NuvioTheme.colors.SurfaceVariant
            BasicTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                singleLine = true,
                textStyle = TextStyle(
                    color = NuvioTheme.colors.TextPrimary,
                    fontSize = 15.sp
                ),
                cursorBrush = SolidColor(NuvioTheme.colors.TextPrimary),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(fieldBg)
                    .padding(horizontal = 6.dp, vertical = 11.dp),
                decorationBox = { inner ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = null,
                            tint = NuvioTheme.colors.TextSecondary,
                            modifier = Modifier
                                .padding(start = 8.dp, end = 6.dp)
                                .size(20.dp)
                        )
                        Box(Modifier.weight(1f)) {
                            if (state.query.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.live_tv_search_hint),
                                    color = NuvioTheme.colors.TextSecondary,
                                    fontSize = 15.sp
                                )
                            }
                            inner()
                        }
                        if (state.query.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.setQuery("") },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = null,
                                    tint = NuvioTheme.colors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            )
            IconButton(
                onClick = viewModel::refresh,
                enabled = !state.refreshing,
                modifier = Modifier
                    .tvFocusOutline(CircleShape)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(NuvioTheme.colors.SurfaceVariant)
            ) {
                if (state.refreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = NuvioTheme.colors.TextPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.live_tv_refresh),
                        tint = NuvioTheme.colors.TextPrimary
                    )
                }
            }
        }

        // Section pills: All / Favourites + metadata filters.
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                SourcePill(
                    onClick = { viewModel.selectTab(LiveTestTvTab.ALL) },
                    selected = !inFavorites
                ) { ink ->
                    Text(
                        stringResource(R.string.live_tv_all),
                        color = ink,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
            item {
                SourcePill(
                    onClick = { viewModel.selectTab(LiveTestTvTab.FAVORITES) },
                    selected = inFavorites
                ) { ink ->
                    Text(
                        stringResource(R.string.live_tv_favorites),
                        color = ink,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
            if (!inFavorites && genres.isNotEmpty()) {
                item {
                    SourcePill(
                        onClick = { sheetKind = LiveFilterKind.GENRE },
                        selected = state.genre != null
                    ) { ink ->
                        Text(
                            state.genre ?: stringResource(R.string.live_tv_genre),
                            color = ink,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
            if (!inFavorites && countries.isNotEmpty()) {
                item {
                    SourcePill(
                        onClick = { sheetKind = LiveFilterKind.COUNTRY },
                        selected = state.country != null
                    ) { ink ->
                        Text(
                            state.country ?: stringResource(R.string.live_tv_country),
                            color = ink,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
            if (!inFavorites && languages.isNotEmpty()) {
                item {
                    SourcePill(
                        onClick = { sheetKind = LiveFilterKind.LANGUAGE },
                        selected = state.language != null
                    ) { ink ->
                        Text(
                            state.language ?: stringResource(R.string.live_tv_language),
                            color = ink,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Text(
            text = stringResource(R.string.live_tv_channels_count, filtered.size),
            color = NuvioTheme.colors.TextSecondary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(start = 16.dp, top = 2.dp, bottom = 4.dp)
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.loading && state.channels.isEmpty() && !inFavorites -> {
                    CircularProgressIndicator(
                        color = NuvioTheme.colors.TextPrimary,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                filtered.isEmpty() -> {
                    Text(
                        text = stringResource(
                            when {
                                inFavorites && state.query.isBlank() -> R.string.live_tv_no_favorites
                                state.query.isNotBlank() || state.genre != null ||
                                    state.country != null || state.language != null -> R.string.live_tv_no_match
                                else -> R.string.live_tv_empty
                            }
                        ),
                        color = NuvioTheme.colors.TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 32.dp)
                    )
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 118.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.key }) { channel ->
                            LiveTestChannelCard(
                                channel = channel,
                                favorite = channel.favoriteKey in favoriteKeys,
                                resolving = state.resolvingKey == channel.key,
                                onClick = { play(channel) },
                                onToggleFavorite = { viewModel.toggleFavorite(channel) }
                            )
                        }
                    }
                }
            }
        }
    }

    sheetKind?.let { kind ->
        val options = when (kind) {
            LiveFilterKind.GENRE -> genres
            LiveFilterKind.COUNTRY -> countries
            LiveFilterKind.LANGUAGE -> languages
        }
        val current = when (kind) {
            LiveFilterKind.GENRE -> state.genre
            LiveFilterKind.COUNTRY -> state.country
            LiveFilterKind.LANGUAGE -> state.language
        }
        val title = stringResource(
            when (kind) {
                LiveFilterKind.GENRE -> R.string.live_tv_genre
                LiveFilterKind.COUNTRY -> R.string.live_tv_country
                LiveFilterKind.LANGUAGE -> R.string.live_tv_language
            }
        )
        fun pick(value: String?) {
            when (kind) {
                LiveFilterKind.GENRE -> viewModel.setGenre(value)
                LiveFilterKind.COUNTRY -> viewModel.setCountry(value)
                LiveFilterKind.LANGUAGE -> viewModel.setLanguage(value)
            }
            sheetKind = null
        }
        FixedSheetWindow(title = title, onDismiss = { sheetKind = null }) {
            SheetOptionRow(
                label = stringResource(R.string.live_tv_all),
                selected = current == null
            ) { pick(null) }
            options.forEach { option ->
                SheetOptionRow(label = option, selected = option == current) { pick(option) }
            }
        }
    }
}

@Composable
private fun LiveTestChannelCard(
    channel: LiveTestChannel,
    favorite: Boolean,
    resolving: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    // Remote: Menu, or holding OK, toggles the favourite (the star inside a
    // focused card cannot be reached with the D-pad).
    var longPressed by remember(channel.key) { mutableStateOf(false) }
    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.5f)
                .tvFocusOutline(RoundedCornerShape(12.dp), Color(0xFFFFC94D))
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFF2F2F2))
                .onPreviewKeyEvent { event ->
                    if (!isTvFlavorBuild) return@onPreviewKeyEvent false
                    val native = event.nativeKeyEvent
                    val down = native.action == android.view.KeyEvent.ACTION_DOWN
                    if (native.keyCode == android.view.KeyEvent.KEYCODE_MENU) {
                        if (down && native.repeatCount == 0) onToggleFavorite()
                        true
                    } else if (native.keyCode in TvSelectKeyCodes) {
                        if (down && native.repeatCount == 0) {
                            longPressed = false
                            false
                        } else if (down) {
                            if (!longPressed) {
                                longPressed = true
                                onToggleFavorite()
                            }
                            true
                        } else {
                            // swallow the release of a hold so it does not also play
                            longPressed.also { longPressed = false }
                        }
                    } else {
                        false
                    }
                }
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) {
            var logoFailed by remember(channel.key) { mutableStateOf(false) }
            val logo = channel.logo
            if (!logoFailed && !logo.isNullOrBlank()) {
                AsyncImage(
                    model = logo,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    onError = { logoFailed = true },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            if (logoFailed || logo.isNullOrBlank()) {
                Text(
                    text = channel.name,
                    color = Color(0xFF1A1A1A),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                IconButton(onClick = onToggleFavorite, modifier = Modifier.tvRemoteSkips().size(30.dp)) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = null,
                        tint = if (favorite) Color(0xFFFFC94D) else Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            if (resolving) {
                CircularProgressIndicator(
                    color = Color(0xFF1A1A1A),
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(28.dp)
                )
            }
        }
        Text(
            text = channel.name,
            color = NuvioTheme.colors.TextPrimary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, start = 2.dp, end = 2.dp)
        )
        val meta = listOfNotNull(channel.genre, channel.language).joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                color = NuvioTheme.colors.TextSecondary,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp)
            )
        }
    }
}

private fun LiveChannel.toLiveTestChannel(): LiveTestChannel =
    if (type == LiveTestChannel.CS_LIVE_TYPE) {
        LiveTestChannel(
            key = "cs:$addonBaseUrl::$id",
            name = name,
            logo = logo,
            csProviderId = addonBaseUrl,
            csUrl = id
        )
    } else {
        LiveTestChannel(
            key = key,
            name = name,
            logo = logo,
            addonChannel = this
        )
    }
