package com.nuvio.tv.ui.screens.stream

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.core.player.AUTO_PLAY_AUDIO_MULTI_LABEL

/**
 * ClipBox-style server list presentation shared by the pre-playback
 * stream page and the in-player sources panel: three tabs (FastLoad /
 * Standard / More languages) and simple "Server 1, Server 2, …" rows.
 * The underlying sources never change — long release/add-on names are
 * only presented short.
 */
internal enum class ServerTab { FASTLOAD, STANDARD, MORE_LANGUAGES }

/** Ready to play right now without a metadata fetch: a direct/server
 *  link, a Usenet link, or a torrent whose metadata is already warmed. */
internal fun CinemaSource.isServerFastLoadReady(warmedHashes: Set<String>): Boolean {
    val stream = stream
    if (stream.getStreamUrl() != null) return true
    if (stream.serverTarget != null) return true
    if (stream.isUsenet()) return true
    val hash = stream.getEffectiveInfoHash()?.lowercase() ?: return false
    return hash in warmedHashes
}

/** The language a source is filed under in the More-languages tab:
 *  its first concrete language, else multi/dual, else English (most
 *  files never label their English audio). */
internal fun CinemaSource.primaryServerLanguage(): String {
    val codes = languages
    return codes.firstOrNull { it != "multi" && it != "dual" }
        ?: if ("multi" in codes) "multi" else if ("dual" in codes) "dual" else "en"
}

/** English group first, then the rest by size (largest first). */
internal fun List<CinemaSource>.groupedByServerLanguage(): List<CinemaSource> {
    if (isEmpty()) return this
    val groups = groupBy { it.primaryServerLanguage() }
    val codes = buildList {
        if ("en" in groups) add("en")
        groups.keys
            .filter { it != "en" }
            .sortedWith(compareByDescending<String> { groups[it]?.size ?: 0 }.thenBy { it })
            .forEach { add(it) }
    }
    return codes.flatMap { groups[it].orEmpty() }
}

internal fun serverLanguageName(code: String): String = when (code) {
    "multi", "dual" -> AUTO_PLAY_AUDIO_MULTI_LABEL
    else -> {
        val name = java.util.Locale.forLanguageTag(code)
            .getDisplayLanguage(java.util.Locale.ENGLISH)
        name.replaceFirstChar { it.titlecase(java.util.Locale.ENGLISH) }
            .ifBlank { code.uppercase(java.util.Locale.ENGLISH) }
    }
}

@Composable
internal fun serverDescriptorStandard(source: CinemaSource): String {
    val ready = stringResource(R.string.server_ready_to_load)
    return listOfNotNull(source.heightLabel, source.picture.firstOrNull(), ready)
        .joinToString(" · ")
}

@Composable
internal fun serverDescriptorFastLoad(isCurrent: Boolean): String =
    if (isCurrent) {
        stringResource(R.string.server_best_match_ready)
    } else {
        stringResource(R.string.server_ready_to_load)
    }

@Composable
internal fun serverDescriptorLanguage(
    source: CinemaSource,
    optionIndex: Int,
    languageName: String
): String {
    val ready = stringResource(R.string.server_ready_to_load)
    val option = stringResource(R.string.server_option_n, optionIndex)
    return listOfNotNull(source.heightLabel, option, languageName, ready)
        .joinToString(" · ")
}

@Composable
internal fun ClipServerTabs(
    selected: ServerTab,
    onSelected: (ServerTab) -> Unit,
    modifier: Modifier = Modifier,
    firstTabFocusRequester: FocusRequester? = null,
    onUpKey: (() -> Unit)? = null
) {
    val tabs = listOf(
        ServerTab.FASTLOAD to stringResource(R.string.server_tab_fastload),
        ServerTab.STANDARD to stringResource(R.string.server_tab_standard),
        ServerTab.MORE_LANGUAGES to stringResource(R.string.server_tab_more_languages)
    )
    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            tabs.forEachIndexed { index, (tab, label) ->
                val isSelected = tab == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (index == 0 && firstTabFocusRequester != null) {
                                Modifier.focusRequester(firstTabFocusRequester)
                            } else {
                                Modifier
                            }
                        )
                        .focusable()
                        .onKeyEvent { event ->
                            if (onUpKey != null &&
                                event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                event.key == Key.DirectionUp
                            ) {
                                onUpKey()
                                true
                            } else {
                                false
                            }
                        }
                        .clickable { onSelected(tab) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.55f),
                        fontSize = 15.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (isSelected) Color(0xFFE8112D) else Color.Transparent)
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.10f))
        )
    }
}

@Composable
internal fun ServerQualityBadge(
    label: String,
    modifier: Modifier = Modifier,
    dark: Boolean = false
) {
    val is4k = label.equals("4K", ignoreCase = true)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (is4k) Color(0xFFFFC907) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (is4k) {
                    Color.Transparent
                } else if (dark) {
                    Color.Black.copy(alpha = 0.55f)
                } else {
                    Color.White.copy(alpha = 0.45f)
                },
                shape = RoundedCornerShape(7.dp)
            )
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = if (is4k) Color.Black else if (dark) Color.Black else Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
internal fun ClipServerRow(
    number: Int,
    title: String,
    descriptor: String,
    qualityBadge: String?,
    isCurrent: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    onUpKey: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var highlighted by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .focusable()
            .onFocusChanged {
                highlighted = it.isFocused
                onFocusChanged?.invoke(it.isFocused)
            }
            .background(
                color = if (highlighted) Color.White.copy(alpha = 0.10f) else Color.Transparent,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable { onClick() }
            .then(
                if (onUpKey != null) {
                    Modifier.onKeyEvent { event ->
                        if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                            event.key == Key.DirectionUp
                        ) {
                            onUpKey()
                            true
                        } else {
                            false
                        }
                    }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (isCurrent) Color(0xFFE8112D) else Color.White.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number.toString(),
                color = Color.White,
                fontSize = if (number >= 100) 12.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            if (descriptor.isNotEmpty()) {
                Text(
                    text = descriptor,
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 12.5.sp,
                    maxLines = 1
                )
            }
        }
        if (qualityBadge != null) {
            ServerQualityBadge(qualityBadge)
        }
        if (isCurrent) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = Color(0xFFE8112D),
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(20.dp)
            )
        }
    }
}
