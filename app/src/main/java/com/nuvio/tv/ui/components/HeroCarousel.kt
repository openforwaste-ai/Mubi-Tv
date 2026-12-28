package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

import com.nuvio.tv.ui.theme.NuvioTheme

import android.graphics.ColorSpace
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.CinemaGlyphs
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.Icon
import com.nuvio.tv.ui.util.StableList
import com.nuvio.tv.ui.util.recompositionHighlighter
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.colorSpace
import coil3.request.crossfade
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.formatHeroRuntime
import com.nuvio.tv.ui.util.LocalRecompositionHighlighterEnabled
import com.nuvio.tv.ui.util.localizedContentType
import com.nuvio.tv.ui.util.localizedGenreLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow

private const val AUTO_ADVANCE_INTERVAL_MS = 10000L
private val YEAR_REGEX = Regex("""\b\d{4}\b""")

internal fun resolveHeroActiveIndex(activeIndex: Int, itemCount: Int): Int {
    if (itemCount <= 0) return -1
    return activeIndex.coerceIn(0, itemCount - 1)
}

internal fun resolveHeroNextIndex(activeIndex: Int, itemCount: Int, delta: Int): Int? {
    val current = resolveHeroActiveIndex(activeIndex, itemCount)
    if (current < 0) return null
    val target = current + delta
    return target.takeIf { it in 0 until itemCount }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HeroCarousel(
    items: StableList<MetaPreview>,
    onItemClick: (MetaPreview) -> Unit,
    onItemFocus: (MetaPreview) -> Unit = {},
    onActiveItemChanged: (MetaPreview) -> Unit = {},
    onPlay: ((MetaPreview) -> Unit)? = null,
    onToggleLibrary: ((MetaPreview) -> Unit)? = null,
    isInLibrary: ((MetaPreview) -> Boolean)? = null,
    focusRequester: FocusRequester? = null,
    showImdbRatings: Boolean = true,
    showBackdrop: Boolean = true,
    fullWidth: Dp = Dp.Unspecified,
    initialActiveIndex: Int = 0,
    mdbListShowOnHero: Boolean = false,
    mdbListRatingOrder: List<String> = com.nuvio.tv.domain.model.MDBListSettings.DEFAULT_RATING_ORDER,
    descriptionAutoScrollEnabled: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return

    val currentOnItemClick by rememberUpdatedState(onItemClick)
    val currentOnItemFocus by rememberUpdatedState(onItemFocus)
    val currentOnActiveItemChanged by rememberUpdatedState(onActiveItemChanged)
    var activeIndex by remember { mutableIntStateOf(resolveHeroActiveIndex(initialActiveIndex, items.size)) }
    val safeActiveIndex = resolveHeroActiveIndex(activeIndex, items.size)
    var isFocused by remember { mutableStateOf(false) }
    // TV builds with play/library actions get the reference hero buttons
    // (Play / + / i) with internal stepping, like the cinema hero.
    val tvMode = com.nuvio.tv.ui.mobile.isTvFlavorBuild && onPlay != null
    var tvSelectedButton by remember { mutableIntStateOf(0) }
    // Slide whose description is still on its first scroll pass, or -1.
    var descriptionScrollHoldIndex by remember { mutableIntStateOf(-1) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    if (tvMode && focusRequester != null) {
        androidx.compose.runtime.DisposableEffect(focusRequester) {
            com.nuvio.tv.TvNavFocusHub.heroRequester = focusRequester
            onDispose {
                if (com.nuvio.tv.TvNavFocusHub.heroRequester === focusRequester) {
                    com.nuvio.tv.TvNavFocusHub.heroRequester = null
                }
            }
        }
    }
    fun tvMoveHero(delta: Int) {
        val d = if (isRtl) -delta else delta
        val next = tvSelectedButton + d
        when {
            next in 0..2 -> tvSelectedButton = next
            d > 0 -> resolveHeroNextIndex(activeIndex, items.size, 1)?.let { activeIndex = it }
            else -> resolveHeroNextIndex(activeIndex, items.size, -1)?.let { activeIndex = it }
        }
    }

    LaunchedEffect(items.size) {
        val coerced = resolveHeroActiveIndex(activeIndex, items.size)
        if (coerced >= 0 && activeIndex != coerced) {
            activeIndex = coerced
        }
    }

    LaunchedEffect(safeActiveIndex, isFocused) {
        if (!isFocused) return@LaunchedEffect
        items.getOrNull(safeActiveIndex)?.let { currentOnItemFocus(it) }
    }

    LaunchedEffect(safeActiveIndex, items) {
        items.getOrNull(safeActiveIndex)?.let { currentOnActiveItemChanged(it) }
    }

    // Auto-advance, focused or not; each slide change restarts the interval.
    LaunchedEffect(safeActiveIndex, items.size) {
        if (items.size <= 1) return@LaunchedEffect
        delay(AUTO_ADVANCE_INTERVAL_MS)
        // Let a long description finish scrolling before the slide is replaced.
        snapshotFlow { descriptionScrollHoldIndex == safeActiveIndex }.first { !it }
        activeIndex = (safeActiveIndex + 1) % items.size
    }

    Box(
        modifier = modifier
            .then(
                if (fullWidth != Dp.Unspecified)
                    Modifier.requiredWidth(fullWidth)
                else
                    Modifier.fillMaxWidth()
            )
            .height(400.dp)
            .pointerInput(items.size) {
                var dx = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dx = 0f },
                    onDragEnd = {
                        if (dx < -80f) activeIndex = (activeIndex + 1) % items.size
                        else if (dx > 80f) activeIndex = (activeIndex - 1 + items.size) % items.size
                    }
                ) { change, amount -> change.consume(); dx += amount }
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                isFocused = it.hasFocus || it.isFocused
                if (tvMode && !it.hasFocus && !it.isFocused) tvSelectedButton = 0
            }
            .focusable()
            .semantics {
                role = Role.Button
                contentDescription = items.getOrNull(safeActiveIndex)?.name.orEmpty()
                onClick {
                    val item = items.getOrNull(resolveHeroActiveIndex(activeIndex, items.size)) ?: return@onClick false
                    currentOnItemClick(item)
                    true
                }
            }
            .onPreviewKeyEvent { event ->
                if (tvMode) {
                    // TV hero buttons: Left/Right step Play -> + -> (i), then
                    // page the hero (focus stays on the same button); both
                    // ends are dead ends. Up returns to the top bar Home tab.
                    when {
                        event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft -> { tvMoveHero(-1); true }
                        event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight -> { tvMoveHero(1); true }
                        event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp -> {
                            val home = com.nuvio.tv.TvNavFocusHub.topHomeRequester
                            if (home != null && runCatching { home.requestFocus() }.isSuccess) true else false
                        }
                        event.type == KeyEventType.KeyUp &&
                            (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter) -> {
                            val item = items.getOrNull(safeActiveIndex) ?: return@onPreviewKeyEvent false
                            when (tvSelectedButton) {
                                0 -> onPlay?.invoke(item)
                                1 -> onToggleLibrary?.invoke(item)
                                else -> currentOnItemClick(item)
                            }
                            true
                        }
                        else -> false
                    }
                } else if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.DirectionLeft -> {
                            val next = resolveHeroNextIndex(activeIndex, items.size, delta = if (isRtl) 1 else -1)
                            if (next != null) { activeIndex = next; true } else false
                        }
                        Key.DirectionRight -> {
                            val next = resolveHeroNextIndex(activeIndex, items.size, delta = if (isRtl) -1 else 1)
                            if (next != null) { activeIndex = next; true } else false
                        }
                        else -> false
                    }
                } else if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter)
                ) {
                    val item = items.getOrNull(resolveHeroActiveIndex(activeIndex, items.size))
                        ?: return@onPreviewKeyEvent false
                    currentOnItemClick(item)
                    true
                } else {
                    false
                }
            }
    ) {
        // Crossfade between slides. Keyed by the ITEM snapshot, not the
        // index: catalog reloads replace the items list in place, and an
        // index-keyed Crossfade then blends the outgoing item with a
        // different incoming item at the same index — the ghost-text bug.
        // AnimatedContent captures the outgoing item value, so a reload
        // mid-transition can never resurrect the previous slide's text.
        val currentHeroItem = items.getOrNull(safeActiveIndex)
        AnimatedContent(
            targetState = currentHeroItem,
            transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(300)) },
            contentKey = { it?.id },
            label = "heroSlide"
        ) { item ->
            if (item == null) return@AnimatedContent
            val index = items.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
            HeroCarouselSlide(
                item = item,
                tvActionSelected = if (tvMode) tvSelectedButton else -1,
                tvFocused = isFocused,
                tvInLibrary = isInLibrary?.invoke(item) ?: false,
                showImdbRatings = showImdbRatings,
                showBackdrop = showBackdrop,
                mdbListShowOnHero = mdbListShowOnHero,
                mdbListRatingOrder = mdbListRatingOrder,
                descriptionAutoScrollEnabled = descriptionAutoScrollEnabled,
                onDescriptionScrollHoldChanged = { hold ->
                    // A slide can only clear its own hold, so the outgoing slide in the
                    // crossfade can't release the new one, and a slide without a
                    // description never blocks the advance.
                    when {
                        hold -> descriptionScrollHoldIndex = index
                        descriptionScrollHoldIndex == index -> descriptionScrollHoldIndex = -1
                    }
                }
            )
        }

        // Phones and tablets: the next poster peeks in from the right edge.
        if ((com.nuvio.tv.ui.mobile.isTouchDevice() || com.nuvio.tv.ui.mobile.isTvFlavorBuild) && items.size > 1) {
            val next = items[(safeActiveIndex + 1) % items.size]
            Box(
                Modifier.align(Alignment.CenterEnd).fillMaxHeight(0.8f).width(30.dp)
                    .clip(RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp))
            ) {
                AsyncImage(
                    model = next.backdropUrl, contentDescription = null,
                    contentScale = ContentScale.Crop, alignment = Alignment.CenterStart,
                    modifier = Modifier.requiredWidth(260.dp).fillMaxHeight()
                )
            }
        }

        // Indicator dots — optimized to minimize recompositions and layout passes
        val focusRingBrush = NuvioTheme.focusRing.brush()
        val dotColorInactive = remember { Color.White.copy(alpha = 0.3f) }
        val dotShape = remember { RoundedCornerShape(3.dp) }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = NuvioTheme.spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            repeat(items.size) { index ->
                val isActive = index == safeActiveIndex
                val useGradient = isActive
                val dotColor = when {
                    isActive -> null // use gradient brush
                    else -> dotColorInactive
                }
                val dotWidth = when {
                    isActive -> NuvioTheme.spacing.xxl
                    else -> NuvioTheme.spacing.md
                }
                val dotHeight = if (isActive) 6.dp else NuvioTheme.spacing.xs
                
                Box(
                    modifier = Modifier
                        .size(width = dotWidth, height = dotHeight)
                        .clip(dotShape)
                        .then(
                            if (useGradient) Modifier.background(focusRingBrush)
                            else Modifier.background(dotColor!!)
                        )
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HeroCarouselSlide(
    item: MetaPreview,
    tvActionSelected: Int = -1,
    tvFocused: Boolean = false,
    tvInLibrary: Boolean = false,
    showImdbRatings: Boolean,
    showBackdrop: Boolean,
    mdbListShowOnHero: Boolean = false,
    mdbListRatingOrder: List<String> = com.nuvio.tv.domain.model.MDBListSettings.DEFAULT_RATING_ORDER,
    descriptionAutoScrollEnabled: Boolean = false,
    onDescriptionScrollHoldChanged: (Boolean) -> Unit = {}
) {
    val highlighterEnabled = LocalRecompositionHighlighterEnabled.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val logoRequestWidthPx = remember(density) {
        with(density) { 220.dp.roundToPx() }.coerceAtLeast(1)
    }
    val logoRequestHeightPx = remember(density) { with(density) { 100.dp.roundToPx() }.coerceAtLeast(1) }

    val logoModel = remember(context, item.logo, logoRequestWidthPx, logoRequestHeightPx) {
        item.logo?.let {
            ImageRequest.Builder(context)
                .data(it)
                .crossfade(true)
                .size(width = logoRequestWidthPx, height = logoRequestHeightPx)
                .build()
        }
    }
    var logoLoadFailed by remember(item.logo) { mutableStateOf(false) }
    val showLogo = !item.logo.isNullOrBlank() && !logoLoadFailed
    val contentTypeText = remember(context, item.apiType) {
        localizedContentType(context, item.apiType).takeIf { it.isNotBlank() }
    }
    val primaryGenreText = remember(context, item.genres) {
        item.genres.firstOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { localizedGenreLabel(context, it) }
    }
    val runtimeText = remember(item.runtime) { formatHeroRuntime(item.runtime) }
    val releaseYear = remember(item.releaseInfo) {
        item.releaseInfo?.let { releaseInfo ->
            YEAR_REGEX.find(releaseInfo)?.value ?: releaseInfo.split("-").firstOrNull()
        }?.trim()?.takeIf { it.isNotEmpty() }
    }
    val leadingMetaText = remember(contentTypeText, primaryGenreText) {
        listOfNotNull(contentTypeText, primaryGenreText).joinToString(separator = " • ")
    }
    val trailingMetadata = remember(runtimeText, releaseYear) {
        listOfNotNull(runtimeText, releaseYear)
    }
    val ageRatingBadge = remember(item.ageRating) { heroAgeRatingBadgeText(item.ageRating) }
    val statusBadge = rememberHeroStatusBadgeText(
        status = item.status,
        isSeries = item.apiType.equals("series", ignoreCase = true) || item.apiType.equals("tv", ignoreCase = true)
    )
    val ratingText = remember(item.imdbRating, showImdbRatings) {
        item.imdbRating
            ?.takeIf { showImdbRatings }
            ?.let { String.format("%.1f", it) }
    }
    val hasMdbListRatings = mdbListShowOnHero && item.mdbListRatings?.isEmpty() == false
    val hasMetaBadge = ageRatingBadge != null || statusBadge != null
    // As in the Modern hero: MDBList replaces the IMDb entry, and badges pull IMDb into the second row.
    val showImdb = ratingText != null && !hasMdbListRatings
    val showImdbInPrimary = showImdb && !hasMetaBadge

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (highlighterEnabled) Modifier.recompositionHighlighter() else Modifier)
    ) {
        if (showBackdrop) {
            HeroCarouselBackdrop(
                item = item,
                fullPage = false,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = if (com.nuvio.tv.ui.mobile.TouchUiBridge.pillActive.value) 20.dp else NuvioTheme.spacing.xxxl, bottom = NuvioTheme.spacing.xxxl, end = NuvioTheme.spacing.xxxl)
                .fillMaxWidth(0.42f),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            if (showLogo) {
                AsyncImage(
                    model = logoModel,
                    contentDescription = item.name,
                    onError = { logoLoadFailed = true },
                    modifier = Modifier
                        .height(100.dp)
                        .widthIn(min = 100.dp, max = 220.dp)
                        .fillMaxWidth(),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart
                )
            } else {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.headlineLarge,
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (leadingMetaText.isNotBlank() || trailingMetadata.isNotEmpty() || showImdbInPrimary) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hasTrailingMeta = trailingMetadata.isNotEmpty() || showImdbInPrimary
                    if (leadingMetaText.isNotBlank()) {
                        Text(
                            text = leadingMetaText,
                            style = MaterialTheme.typography.labelMedium,
                            color = NuvioTheme.colors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (hasTrailingMeta) {
                                Modifier.weight(1f, fill = false)
                            } else {
                                Modifier
                            }
                        )
                    }
                    if (hasTrailingMeta) {
                        if (leadingMetaText.isNotBlank()) HeroCarouselMetaDivider()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                        ) {
                            trailingMetadata.forEachIndexed { index, value ->
                                if (index > 0) HeroCarouselMetaDivider()
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NuvioTheme.colors.TextSecondary,
                                    maxLines = 1
                                )
                            }
                            if (showImdbInPrimary) {
                                if (trailingMetadata.isNotEmpty()) HeroCarouselMetaDivider()
                                HeroCarouselImdbMeta(ratingText.orEmpty())
                            }
                        }
                    }
                }
            }

            if (hasMetaBadge || hasMdbListRatings) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                ) {
                    HeroAgeRatingStatusBadges(
                        ageRatingBadge = ageRatingBadge,
                        statusBadge = statusBadge,
                        textStyle = MaterialTheme.typography.labelMedium,
                        contentColor = NuvioTheme.colors.TextPrimary
                    )
                    if (hasMetaBadge && (showImdb || hasMdbListRatings)) HeroCarouselMetaDivider()
                    if (showImdb) HeroCarouselImdbMeta(ratingText.orEmpty())
                    if (hasMdbListRatings) {
                        MDBListRatingsRow(
                            ratings = item.mdbListRatings!!,
                            order = mdbListRatingOrder,
                            maxItems = 3
                        )
                    }
                }
            }

            item.description?.takeIf { it.isNotBlank() }?.let { description ->
                AutoScrollingText(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDirection = description.contentTextDirection()
                    ),
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = 4,
                    autoScrollEnabled = descriptionAutoScrollEnabled,
                    onScrollHoldChanged = onDescriptionScrollHoldChanged
                )
            }

            if (tvActionSelected >= 0) {
                Spacer(Modifier.height(NuvioTheme.spacing.sm))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeroCarouselTvPlayButton(highlighted = tvFocused && tvActionSelected == 0)
                    HeroCarouselTvComboPill(
                        inLibrary = tvInLibrary,
                        highlightedIndex = if (tvFocused) tvActionSelected - 1 else -1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HeroCarouselTvPlayButton(highlighted: Boolean) {
    val scale by animateFloatAsState(if (highlighted) 1.08f else 1f, tween(140), label = "heroTvPlayScale")
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(if (highlighted) Color.White else Color.White.copy(alpha = 0.16f), shape)
            .border(1.dp, if (highlighted) Color.White else Color.White.copy(alpha = 0.35f), shape)
            .padding(horizontal = 26.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = if (highlighted) Color.Black else Color.White,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.hero_play),
            color = if (highlighted) Color.Black else Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun HeroCarouselTvComboPill(inLibrary: Boolean, highlightedIndex: Int) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.14f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.35f), shape)
            .height(40.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(if (inLibrary) CinemaGlyphs.Tick else CinemaGlyphs.Plus, CinemaGlyphs.Info).forEachIndexed { segment, icon ->
            val hot = segment == highlightedIndex
            val scale by animateFloatAsState(if (hot) 1.14f else 1f, tween(140), label = "heroTvComboSegScale")
            Box(
                Modifier
                    .width(54.dp)
                    .fillMaxHeight()
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .background(if (hot) Color.White else Color.Transparent, RoundedCornerShape(50)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = if (hot) Color.Black else Color.White, modifier = Modifier.size(19.dp))
            }
            if (segment == 0) {
                Box(
                    Modifier
                        .width(1.dp)
                        .fillMaxHeight(0.55f)
                        .background(Color.White.copy(alpha = 0.3f))
                )
            }
        }
    }
}

@Composable
private fun HeroCarouselImdbMeta(ratingText: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
    ) {
        ImdbRatingSourceLabel(
            logoModifier = Modifier.size(NuvioTheme.spacing.xl),
            textStyle = MaterialTheme.typography.labelMedium,
            textColor = NuvioTheme.colors.TextSecondary
        )
        Text(
            text = ratingText,
            style = MaterialTheme.typography.labelMedium,
            color = NuvioTheme.colors.TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun HeroCarouselMetaDivider() {
    Box(
        modifier = Modifier
            .size(NuvioTheme.spacing.xs.coerceAtLeast(NuvioTheme.spacing.xxs))
            .clip(RoundedCornerShape(percent = 50))
            .background(NuvioTheme.colors.TextTertiary.copy(alpha = 0.78f))
    )
}

@Composable
internal fun HeroCarouselBackdrop(
    item: MetaPreview,
    fullPage: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val requestWidthPx = remember(configuration.screenWidthDp, density) {
        with(density) { configuration.screenWidthDp.dp.roundToPx() }.coerceAtLeast(1)
    }
    val requestHeightPx = remember(configuration.screenHeightDp, density, fullPage) {
        val height = if (fullPage) configuration.screenHeightDp.dp else 400.dp
        with(density) { height.roundToPx() }.coerceAtLeast(1)
    }
    val backdropUrl = item.backdropUrl
    val backgroundModel = remember(context, backdropUrl, requestWidthPx, requestHeightPx, fullPage) {
        ImageRequest.Builder(context)
            .data(backdropUrl)
            .crossfade(false)
            .size(width = requestWidthPx, height = requestHeightPx)
            .apply {
                if (fullPage && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    colorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                }
            }
            .build()
    }
    val bgColor = NuvioTheme.colors.Background
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Box(
        modifier = modifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithCache {
            val bottomStartFraction = if (fullPage) 0.55f else 0.30f
            val leftEndFraction = if (fullPage) 0.66f else 0.72f
            val bottomStartY = size.height * bottomStartFraction
            val leftEndX = size.width * leftEndFraction
            val bottomGradient = Brush.verticalGradient(
                colorStops = if (fullPage) {
                    arrayOf(
                        0.0f to Color.Transparent,
                        0.4222f to bgColor.copy(alpha = 0.32f),
                        0.7778f to bgColor.copy(alpha = 0.62f),
                        1.0f to bgColor.copy(alpha = 0.78f)
                    )
                } else {
                    arrayOf(
                        0.0f to Color.Transparent,
                        0.4286f to bgColor.copy(alpha = 0.5f),
                        0.7143f to bgColor.copy(alpha = 0.85f),
                        1.0f to bgColor
                    )
                },
                startY = bottomStartY,
                endY = size.height
            )
            val leftGradient = Brush.horizontalGradient(
                colorStops = if (fullPage) {
                    arrayOf(
                        0.0f to bgColor.copy(alpha = 0.98f),
                        0.2424f to bgColor.copy(alpha = 0.88f),
                        0.5152f to bgColor.copy(alpha = 0.56f),
                        0.7879f to bgColor.copy(alpha = 0.20f),
                        1.0f to Color.Transparent
                    )
                } else {
                    arrayOf(
                        0.0f to bgColor.copy(alpha = 0.98f),
                        0.2222f to bgColor.copy(alpha = 0.88f),
                        0.4722f to bgColor.copy(alpha = 0.56f),
                        0.7778f to bgColor.copy(alpha = 0.20f),
                        1.0f to Color.Transparent
                    )
                },
                startX = if (isRtl) size.width else 0f,
                endX = if (isRtl) size.width - leftEndX else leftEndX
            )
            onDrawWithContent {
                drawContent()
                drawRect(
                    brush = bottomGradient,
                    topLeft = Offset(0f, bottomStartY),
                    size = Size(size.width, size.height - bottomStartY)
                )
                drawRect(
                    brush = leftGradient,
                    topLeft = Offset(if (isRtl) size.width - leftEndX else 0f, 0f),
                    size = Size(leftEndX, size.height)
                )
            }
        }
    ) {
        AsyncImage(
            model = backgroundModel,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter
        )
    }
}
