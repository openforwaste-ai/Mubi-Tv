package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.theme.CinemaGlyphs

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RoundedCorner
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.ui.graphics.vector.ImageVector
import com.nuvio.tv.R

internal enum class LayoutSection(
    @param:StringRes val title: Int,
    @param:StringRes val description: Int,
    val icon: ImageVector
) {
    HOME_LAYOUT(R.string.layout_section_home, R.string.layout_section_home_desc, CinemaGlyphs.Grid),
    HOME_CONTENT(R.string.layout_section_content, R.string.layout_section_content_desc, CinemaGlyphs.Stack2),
    SIDEBAR(R.string.layout_section_sidebar, R.string.layout_section_sidebar_desc, CinemaGlyphs.Sidebar),
    CONTINUE_WATCHING(R.string.layout_section_continue_watching, R.string.layout_section_continue_watching_desc, CinemaGlyphs.History),
    FOCUSED_POSTER(R.string.layout_section_focused, R.string.layout_section_focused_desc, CinemaGlyphs.Viewfinder),
    POSTER_CARD(R.string.layout_section_card_style, R.string.layout_section_card_style_desc, CinemaGlyphs.Corner),
    CARD_DEPTH(R.string.settings_card_depth_title, R.string.layout_section_card_depth_desc, CinemaGlyphs.Cube),
    CUSTOM_POSTERS(R.string.layout_custom_poster_title, R.string.layout_section_custom_poster_desc, CinemaGlyphs.Photos),
    DETAIL_PAGE(R.string.layout_section_detail, R.string.layout_section_detail_desc, CinemaGlyphs.Page),
    STREAMS(R.string.layout_section_streams, R.string.layout_section_streams_desc, CinemaGlyphs.Bullets)
}

internal fun visibleLayoutSections(
    essentialMode: Boolean,
    focusedPosterHasOptions: Boolean
): List<LayoutSection> =
    if (essentialMode) {
        listOf(LayoutSection.HOME_LAYOUT)
    } else {
        LayoutSection.entries.filter { section ->
            section != LayoutSection.FOCUSED_POSTER || focusedPosterHasOptions
        }
    }

internal object LayoutSettingsTestTags {
    fun section(section: LayoutSection): String = "layout_section_${section.name.lowercase()}"
}
