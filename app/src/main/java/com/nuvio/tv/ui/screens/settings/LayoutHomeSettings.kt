@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.theme.CinemaTokens
import com.nuvio.tv.ui.theme.LocalCinemaStyle
import com.nuvio.tv.ui.theme.LocalNuvioColors
import com.nuvio.tv.ui.theme.LocalThemePalette
import com.nuvio.tv.ui.theme.NuvioColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import com.nuvio.tv.ui.components.LocalTvReorderDragHandle
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import com.nuvio.tv.ui.components.tvFocusOutline
import kotlin.math.roundToInt
import com.nuvio.tv.ui.navigation.Screen
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import com.nuvio.tv.ui.components.TvReorderList
import com.nuvio.tv.ui.components.tvKeyClick
import com.nuvio.tv.ui.theme.CinemaGlyphs

import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.domain.model.HomeImdbRatingsVisibility
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.ui.components.CinemaLayoutPreview
import com.nuvio.tv.ui.components.ClassicLayoutPreview
import com.nuvio.tv.ui.components.GridLayoutPreview
import com.nuvio.tv.ui.components.ModernLayoutPreview

@Composable
internal fun LayoutHomeLayoutSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    val firstHomeLayoutFocusRequester = remember { FocusRequester() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsOptionRow(firstHomeLayoutFocusRequester)
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        listOf(HomeLayout.CINEMA, HomeLayout.MODERN, HomeLayout.GRID, HomeLayout.CLASSIC).forEachIndexed { index, layout ->
            LayoutCard(
                layout = layout,
                isSelected = uiState.selectedLayout == layout,
                onClick = { onEvent(LayoutSettingsEvent.SelectLayout(layout)) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(if (index == 0) Modifier.focusRequester(firstHomeLayoutFocusRequester) else Modifier)
            )
        }
    }

    if (uiState.selectedLayout == HomeLayout.MODERN) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_fullscreen_hero_backdrop),
            subtitle = stringResource(R.string.layout_fullscreen_hero_backdrop_sub),
            checked = uiState.modernHeroFullScreenBackdropEnabled,
            onToggle = {
                onEvent(LayoutSettingsEvent.SetModernHeroFullScreenBackdropEnabled(!uiState.modernHeroFullScreenBackdropEnabled))
            }
        )
    }

    if (uiState.selectedLayout == HomeLayout.CLASSIC) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_classic_focus_gradient),
            subtitle = stringResource(R.string.layout_classic_focus_gradient_sub),
            checked = uiState.classicFocusGradientEnabled,
            onToggle = {
                onEvent(LayoutSettingsEvent.SetClassicFocusGradientEnabled(!uiState.classicFocusGradientEnabled))
            }
        )
    }

    if (uiState.selectedLayout != HomeLayout.MODERN) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_show_hero),
            subtitle = stringResource(R.string.layout_show_hero_sub),
            checked = uiState.heroSectionEnabled,
            onToggle = { onEvent(LayoutSettingsEvent.SetHeroSectionEnabled(!uiState.heroSectionEnabled)) }
        )
        if (uiState.heroSectionEnabled && uiState.availableCatalogs.isNotEmpty()) {
            Text(
                text = stringResource(R.string.layout_hero_catalogs),
                style = MaterialTheme.typography.labelLarge,
                color = NuvioTheme.colors.TextSecondary
            )
            Text(
                text = stringResource(R.string.layout_hero_catalogs_sub),
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextTertiary
            )
            val firstHeroCatalogFocusRequester = remember { FocusRequester() }
            LazyRow(
                modifier = Modifier.settingsOptionRow(firstHeroCatalogFocusRequester),
                contentPadding = PaddingValues(end = NuvioTheme.spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
            ) {
                itemsIndexed(
                    items = uiState.availableCatalogs,
                    key = { _, catalog -> catalog.key }
                ) { catalogIndex, catalog ->
                    CatalogChip(
                        catalogInfo = catalog,
                        isSelected = catalog.key in uiState.heroCatalogKeys,
                        onClick = { onEvent(LayoutSettingsEvent.ToggleHeroCatalog(catalog.key)) },
                        modifier = if (catalogIndex == 0) {
                            Modifier.focusRequester(firstHeroCatalogFocusRequester)
                        } else {
                            Modifier
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun LayoutHomeContentSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    if (uiState.selectedLayout == HomeLayout.MODERN) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_poster_labels),
            subtitle = stringResource(R.string.layout_modern_poster_labels_sub),
            checked = uiState.modernPosterLabelsEnabled,
            onToggle = { onEvent(LayoutSettingsEvent.SetModernPosterLabelsEnabled(!uiState.modernPosterLabelsEnabled)) }
        )
    }
    if (uiState.selectedLayout != HomeLayout.MODERN) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_poster_labels),
            subtitle = stringResource(R.string.layout_poster_labels_sub),
            checked = uiState.posterLabelsEnabled,
            onToggle = { onEvent(LayoutSettingsEvent.SetPosterLabelsEnabled(!uiState.posterLabelsEnabled)) }
        )
    }
    // Cinema keeps its row titles to one line, so the source name has nowhere to show there.
    if (uiState.selectedLayout == HomeLayout.CLASSIC || uiState.selectedLayout == HomeLayout.GRID) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_addon_name),
            subtitle = stringResource(R.string.layout_addon_name_sub),
            checked = uiState.catalogAddonNameEnabled,
            onToggle = { onEvent(LayoutSettingsEvent.SetCatalogAddonNameEnabled(!uiState.catalogAddonNameEnabled)) }
        )
    }
    SettingsToggleRow(
        title = stringResource(R.string.layout_catalog_type),
        subtitle = stringResource(R.string.layout_catalog_type_sub),
        checked = uiState.catalogTypeSuffixEnabled,
        onToggle = { onEvent(LayoutSettingsEvent.SetCatalogTypeSuffixEnabled(!uiState.catalogTypeSuffixEnabled)) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.layout_hide_unreleased),
        subtitle = stringResource(R.string.layout_hide_unreleased_sub),
        checked = uiState.hideUnreleasedContent,
        onToggle = { onEvent(LayoutSettingsEvent.SetHideUnreleasedContent(!uiState.hideUnreleasedContent)) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.layout_overall_ratings),
        subtitle = stringResource(
            if (uiState.homeImdbRatingsVisibility.showRatings) {
                R.string.layout_overall_ratings_sub_on
            } else {
                R.string.layout_overall_ratings_sub_off
            }
        ),
        checked = uiState.homeImdbRatingsVisibility.showRatings,
        onToggle = {
            val visibility = if (uiState.homeImdbRatingsVisibility.showRatings) {
                HomeImdbRatingsVisibility.HIDE_ALL
            } else {
                HomeImdbRatingsVisibility.SHOW_ALL
            }
            onEvent(LayoutSettingsEvent.SetHomeImdbRatingsVisibility(visibility))
        }
    )
    // Grid only shows descriptions in the hero carousel, Classic also in expanded cards.
    if (
        uiState.selectedLayout == HomeLayout.MODERN ||
        uiState.heroSectionEnabled ||
        (uiState.selectedLayout == HomeLayout.CLASSIC && uiState.focusedPosterBackdropExpandEnabled)
    ) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_hero_description_auto_scroll),
            subtitle = stringResource(R.string.layout_hero_description_auto_scroll_sub),
            checked = uiState.heroDescriptionAutoScrollEnabled,
            onToggle = {
                onEvent(LayoutSettingsEvent.SetHeroDescriptionAutoScrollEnabled(!uiState.heroDescriptionAutoScrollEnabled))
            }
        )
    }
}

/**
 * One navigation-tab tile (addon-tile pattern): grip to pick up / drop
 * for rearranging, switch to show or hide the tab.
 */
@Composable
private fun SidebarTabTile(
    route: String,
    label: String,
    visible: Boolean,
    isMoving: Boolean,
    toggleEnabled: Boolean,
    onStartMove: () -> Unit,
    onConfirmMove: () -> Unit,
    onToggle: () -> Unit
) {
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    // TV: the tile the remote is on turns white with dark ink, like the other settings.
    var tileHasFocus by remember { mutableStateOf(false) }
    val tv = com.nuvio.tv.ui.mobile.isTvFlavorBuild
    val inverted = tv && (tileHasFocus || isMoving)
    val palette = LocalThemePalette.current
    val resting = LocalNuvioColors.current
    val ink = remember(palette) { NuvioColorScheme(palette, onLight = true) }
    val restingFill = when {
        !tv -> if (isMoving) NuvioTheme.colors.FocusBackground else NuvioTheme.colors.BackgroundCard
        LocalCinemaStyle.current -> CinemaTokens.RowFill
        else -> NuvioTheme.colors.Background
    }
    CompositionLocalProvider(LocalNuvioColors provides if (inverted) ink else resting) {
    Row(
        Modifier
            .fillMaxWidth()
            .onFocusChanged { tileHasFocus = it.hasFocus }
            .clip(shape)
            .background(if (inverted) CinemaTokens.RowFocused else restingFill, shape)
            .border(
                if (isMoving) 3.dp else 1.dp,
                when {
                    isMoving -> NuvioTheme.colors.FocusRing
                    tv && !inverted -> Color.White.copy(alpha = 0.18f)
                    else -> Color.Transparent
                },
                shape
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val gripLabel = stringResource(R.string.cd_reorder)
        Box(
            Modifier
                .testTag("nav_tab_grip_$route")
                .then(LocalTvReorderDragHandle.current)
                .size(40.dp)
                .clip(CircleShape)
                .background(if (isMoving) NuvioTheme.colors.Secondary else Color.Transparent, CircleShape)
                .focusProperties { canFocus = true }
                .tvKeyClick { if (isMoving) onConfirmMove() else onStartMove() }
                .tvFocusOutline(color = if (inverted) Color.Black else Color.White)
                .clickable { if (isMoving) onConfirmMove() else onStartMove() }
                .semantics {
                    role = Role.Button
                    contentDescription = gripLabel
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                CinemaGlyphs.Grip,
                contentDescription = null,
                tint = if (isMoving) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextSecondary
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = if (visible) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
            modifier = Modifier.weight(1f)
        )
        SidebarTabSwitch(
            checked = visible,
            enabled = toggleEnabled,
            onToggle = onToggle,
            onLight = inverted,
            modifier = Modifier.testTag("nav_tab_switch_$route")
        )
    }
    }
}

@Composable
private fun SidebarTabSwitch(
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    /** The tile behind is white: draw the switch in black. */
    onLight: Boolean = false,
    modifier: Modifier = Modifier
) {
    val track = if (onLight) Color.Black else Color.White
    val knobOn = if (onLight) Color.White else Color.Black
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val alpha = if (enabled) 1f else 0.4f
    Box(
        modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(shape)
            .background(
                if (checked) track.copy(alpha = alpha) else track.copy(alpha = 0.18f * alpha),
                shape
            )
            .border(3.dp, if (focused) NuvioTheme.colors.FocusRing else Color.Transparent, shape)
            .focusProperties { canFocus = true }
            .onFocusChanged { focused = it.isFocused }
            .tvKeyClick(enabled = enabled) { onToggle() }
            .clickable(enabled = enabled) { onToggle() }
            .semantics {
                role = Role.Switch
                toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
            }
            .padding(4.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (checked) knobOn.copy(alpha = alpha) else track.copy(alpha = 0.85f * alpha), CircleShape)
        )
    }
}

@Composable
internal fun LayoutSidebarSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    // Modern sidebar choices are phone/tablet only; on TV the floating pill
    // rail is the only sidebar. Cinema always uses its own hidden glass sidebar.
    if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
        if (uiState.selectedLayout != HomeLayout.CINEMA) SettingsToggleRow(
            title = stringResource(R.string.layout_modern_sidebar),
            subtitle = stringResource(R.string.layout_modern_sidebar_sub),
            checked = uiState.modernSidebarEnabled,
            onToggle = { onEvent(LayoutSettingsEvent.SetModernSidebarEnabled(!uiState.modernSidebarEnabled)) }
        )
        if (uiState.selectedLayout == HomeLayout.CINEMA) {
            Unit
        } else if (uiState.modernSidebarEnabled) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                SettingsToggleRow(
                    title = stringResource(R.string.layout_modern_sidebar_blur),
                    subtitle = stringResource(R.string.layout_modern_sidebar_blur_sub),
                    checked = uiState.modernSidebarBlurEnabled,
                    onToggle = { onEvent(LayoutSettingsEvent.SetModernSidebarBlurEnabled(!uiState.modernSidebarBlurEnabled)) }
                )
            }
            SettingsToggleRow(
                title = stringResource(R.string.layout_hide_floating_pill),
                subtitle = stringResource(R.string.layout_hide_floating_pill_sub),
                checked = uiState.sidebarCollapsedByDefault,
                onToggle = { onEvent(LayoutSettingsEvent.SetSidebarCollapsed(!uiState.sidebarCollapsedByDefault)) }
            )
        } else {
            SettingsToggleRow(
                title = stringResource(R.string.layout_collapse_sidebar),
                subtitle = stringResource(R.string.layout_collapse_sidebar_sub),
                checked = uiState.sidebarCollapsedByDefault,
                onToggle = { onEvent(LayoutSettingsEvent.SetSidebarCollapsed(!uiState.sidebarCollapsedByDefault)) }
            )
        }
    }
    // Navigation sizes (named stops; Original = the shipped 100%).
    // Width and height are separate settings per bar. The bottom bar is
    // phone/tablet only, the sidebar applies on phone/tablet, and the
    // TV top bar has its own pair on TV builds. (Font size lives with
    // the font picker in Appearance; PiP lives in Playback.)
    if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
        NamedSizeSettingsRow(
            title = stringResource(R.string.layout_bottom_bar_width),
            percent = (uiState.bottomBarWidthScale * 100).roundToInt(),
            stops = NamedSizeWidthStops,
            onSelectPercent = { percent -> onEvent(LayoutSettingsEvent.SetBottomBarWidthScale(percent / 100f)) }
        )
        NamedSizeSettingsRow(
            title = stringResource(R.string.layout_bottom_bar_height),
            percent = (uiState.bottomBarHeightScale * 100).roundToInt(),
            stops = NamedSizeHeightStops,
            onSelectPercent = { percent -> onEvent(LayoutSettingsEvent.SetBottomBarHeightScale(percent / 100f)) }
        )
        NamedSizeSettingsRow(
            title = stringResource(R.string.layout_sidebar_width),
            percent = (uiState.sidebarWidthScale * 100).roundToInt(),
            stops = NamedSizeWidthStops,
            onSelectPercent = { percent -> onEvent(LayoutSettingsEvent.SetSidebarWidthScale(percent / 100f)) }
        )
        NamedSizeSettingsRow(
            title = stringResource(R.string.layout_sidebar_height),
            percent = (uiState.sidebarHeightScale * 100).roundToInt(),
            stops = NamedSizeHeightStops,
            onSelectPercent = { percent -> onEvent(LayoutSettingsEvent.SetSidebarHeightScale(percent / 100f)) }
        )
    }
    if (com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
        NamedSizeSettingsRow(
            title = stringResource(R.string.layout_top_bar_width),
            percent = (uiState.topBarWidthScale * 100).roundToInt(),
            stops = NamedSizeWidthStops,
            onSelectPercent = { percent -> onEvent(LayoutSettingsEvent.SetTopBarWidthScale(percent / 100f)) }
        )
        NamedSizeSettingsRow(
            title = stringResource(R.string.layout_top_bar_height),
            percent = (uiState.topBarHeightScale * 100).roundToInt(),
            stops = NamedSizeHeightStops,
            onSelectPercent = { percent -> onEvent(LayoutSettingsEvent.SetTopBarHeightScale(percent / 100f)) }
        )
    }
    // Navigation tabs: grip + arrows (or drag) to rearrange, switch to
    // show/hide — same tile pattern as the addon manager. The order drives
    // the TV top bar, the phone bottom bar and every sidebar style. At
    // least one tab always stays shown.
    val sidebarTabItems = listOf(
        Screen.Home.route to stringResource(R.string.nav_home),
        Screen.Discover.route to stringResource(R.string.nav_discover),
        Screen.Search.route to stringResource(R.string.nav_search),
        Screen.LiveTv.route to stringResource(R.string.nav_live_tv),
        Screen.Library.route to stringResource(R.string.nav_library),
        Screen.History.route to stringResource(R.string.nav_history),
        Screen.Calendar.route to stringResource(R.string.nav_calendar),
        Screen.Settings.route to stringResource(R.string.nav_settings),
        // The custom bottom-bar/sidebar switch button (phone/tablet
        // only): reorderable and hideable like every other nav entry.
        com.nuvio.tv.ui.mobile.BAR_TOGGLE_ROUTE to stringResource(R.string.nav_bar_toggle)
    ).filter { (route, _) ->
        (route != Screen.Calendar.route || !uiState.hideCalendar) &&
            (route != com.nuvio.tv.ui.mobile.BAR_TOGGLE_ROUTE || !com.nuvio.tv.ui.mobile.isTvFlavorBuild)
    }
    val tabOrder = uiState.sidebarTabOrder
    val effectiveTabItems = if (tabOrder.isEmpty()) {
        sidebarTabItems
    } else {
        sidebarTabItems.sortedBy { (route, _) ->
            val orderIndex = tabOrder.indexOf(route)
            if (orderIndex < 0) Int.MAX_VALUE else orderIndex
        }
    }
    var draftTabItems by remember(tabOrder, uiState.hideCalendar) { mutableStateOf(effectiveTabItems) }
    var movingTabKey by remember { mutableStateOf<String?>(null) }
    val hiddenTabs = uiState.hiddenSidebarRoutes
    val visibleTabCount = effectiveTabItems.count { it.first !in hiddenTabs }
    TvReorderList(
        items = draftTabItems,
        key = { it.first },
        canMove = { movingTabKey == null },
        movingKey = movingTabKey,
        onStartMove = { movingTabKey = it },
        onMoveBy = { route, direction ->
            val from = draftTabItems.indexOfFirst { it.first == route }
            val to = (from + direction).coerceIn(draftTabItems.indices)
            // At either end there is nowhere to go: report no move.
            if (from >= 0 && to != from) {
                draftTabItems = draftTabItems.toMutableList().apply { add(to, removeAt(from)) }
                to
            } else {
                null
            }
        },
        onConfirmMove = {
            onEvent(LayoutSettingsEvent.SetSidebarTabOrder(draftTabItems.map { it.first }))
            movingTabKey = null
        },
        onCancelMove = {
            draftTabItems = effectiveTabItems
            movingTabKey = null
        },
        // Shorter than the screen, so the list scrolls itself to keep a moving row in view.
        modifier = Modifier.heightIn(
            max = (LocalConfiguration.current.screenHeightDp - 220).coerceIn(240, 560).dp
        ),
        rowSpacing = NuvioTheme.spacing.sm
    ) { (route, label), isMoving, onStartMove, onConfirmMove ->
        val tabVisible = route !in hiddenTabs
        SidebarTabTile(
            route = route,
            label = label,
            visible = tabVisible,
            isMoving = isMoving,
            toggleEnabled = (tabVisible || visibleTabCount > 1) && movingTabKey == null,
            onStartMove = onStartMove,
            onConfirmMove = onConfirmMove,
            onToggle = { onEvent(LayoutSettingsEvent.SetSidebarTabHidden(route, tabVisible)) }
        )
    }
    if (!com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_show_calendar),
            subtitle = stringResource(R.string.layout_show_calendar_sub),
            checked = !uiState.hideCalendar,
            onToggle = { onEvent(LayoutSettingsEvent.SetHideCalendar(!uiState.hideCalendar)) }
        )
    }
}

@Composable
private fun LayoutCard(
    layout: HomeLayout,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val animatePreview = isSelected || isFocused

    Card(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                }
            }
            .semantics {
                role = Role.RadioButton
                this.selected = isSelected
            },
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.Background,
            focusedContainerColor = NuvioTheme.colors.Background
        ),
        border = CardDefaults.border(
            border = if (isSelected) Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.hairline),
                shape = RoundedCornerShape(SettingsSecondaryCardRadius)
            ) else Border.None,
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(SettingsSecondaryCardRadius)
            )
        ),
        shape = CardDefaults.shape(RoundedCornerShape(SettingsSecondaryCardRadius)),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
            ) {
                when (layout) {
                    HomeLayout.CINEMA -> CinemaLayoutPreview(
                        modifier = Modifier.fillMaxWidth(),
                        animated = animatePreview
                    )
                    HomeLayout.CLASSIC -> ClassicLayoutPreview(
                        modifier = Modifier.fillMaxWidth(),
                        animated = animatePreview
                    )
                    HomeLayout.GRID -> GridLayoutPreview(
                        modifier = Modifier.fillMaxWidth(),
                        animated = animatePreview
                    )
                    HomeLayout.MODERN -> ModernLayoutPreview(
                        modifier = Modifier.fillMaxWidth(),
                        animated = animatePreview
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                // Always reserve the tick slot so every label sits in the
                // same place whether its card is selected or not.
                Icon(
                    imageVector = CinemaGlyphs.Tick,
                    contentDescription = null,
                    tint = if (isSelected) NuvioTheme.colors.FocusRing else Color.Transparent,
                    modifier = Modifier
                        .size(NuvioTheme.spacing.lg)
                        .padding(end = 6.dp)
                )
                Text(
                    text = when (layout) {
                        HomeLayout.CINEMA -> stringResource(R.string.layout_cinema)
                        HomeLayout.CLASSIC -> stringResource(R.string.layout_classic)
                        HomeLayout.GRID -> stringResource(R.string.layout_grid)
                        HomeLayout.MODERN -> stringResource(R.string.layout_modern)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected || isFocused) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun CatalogChip(
    catalogInfo: CatalogInfo,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsChoiceChip(
        modifier = modifier,
        label = catalogInfo.name,
        selected = isSelected,
        onClick = onClick,
        multiSelect = true
    )
}

@Composable
private fun DiscoverLocationRow(
    selectedLocation: DiscoverLocation,
    rememberedLocation: DiscoverLocation,
    onLocationSelected: (DiscoverLocation) -> Unit
) {
    val sectionEnabled = selectedLocation != DiscoverLocation.OFF
    var dialogOpen by remember { mutableStateOf(false) }

    SettingsToggleRow(
        title = stringResource(R.string.layout_show_discover),
        subtitle = stringResource(R.string.layout_show_discover_sub),
        checked = sectionEnabled,
        onToggle = {
            onLocationSelected(
                when (selectedLocation) {
                    DiscoverLocation.OFF -> rememberedLocation
                    DiscoverLocation.IN_SEARCH,
                    DiscoverLocation.IN_SIDEBAR -> DiscoverLocation.OFF
                }
            )
        }
    )
    if (sectionEnabled) {
        val currentLabel = when (selectedLocation) {
            DiscoverLocation.IN_SIDEBAR -> stringResource(R.string.layout_discover_location_in_sidebar)
            DiscoverLocation.IN_SEARCH -> stringResource(R.string.layout_discover_location_in_search)
            DiscoverLocation.OFF -> ""
        }
        SettingsActionRow(
            title = stringResource(R.string.layout_discover_location_action),
            subtitle = null,
            value = currentLabel,
            onClick = { dialogOpen = true }
        )
    }

    if (dialogOpen) {
        DiscoverLocationDialog(
            selectedLocation = selectedLocation,
            onLocationSelected = { location ->
                onLocationSelected(location)
                dialogOpen = false
            },
            onDismiss = { dialogOpen = false }
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DiscoverLocationDialog(
    selectedLocation: DiscoverLocation,
    onLocationSelected: (DiscoverLocation) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        SettingsPickerOption(
            DiscoverLocation.IN_SEARCH,
            stringResource(R.string.layout_discover_location_in_search),
            stringResource(R.string.layout_discover_location_in_search_desc)
        ),
        SettingsPickerOption(
            DiscoverLocation.IN_SIDEBAR,
            stringResource(R.string.layout_discover_location_in_sidebar),
            stringResource(R.string.layout_discover_location_in_sidebar_desc)
        )
    )

    val effectiveSelected = if (selectedLocation == DiscoverLocation.OFF) {
        DiscoverLocation.IN_SEARCH
    } else {
        selectedLocation
    }

    SettingsSingleChoiceDialog(
        title = stringResource(R.string.layout_discover_location_dialog_title),
        options = options,
        selectedValue = effectiveSelected,
        onOptionSelected = onLocationSelected,
        onDismiss = onDismiss,
        width = 460.dp,
        maxHeight = 320.dp
    )
}
